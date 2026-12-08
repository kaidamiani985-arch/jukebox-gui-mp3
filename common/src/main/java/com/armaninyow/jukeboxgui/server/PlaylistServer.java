package com.armaninyow.jukeboxgui.server;

import com.armaninyow.jukeboxgui.IJukeboxSongPlayer;
import com.armaninyow.jukeboxgui.JukeboxGUI;
import com.armaninyow.jukeboxgui.network.PlaylistActionPayload;
import com.armaninyow.jukeboxgui.network.PlaylistRefreshPayload;
import com.armaninyow.jukeboxgui.network.PlaylistStatePayload;
import com.armaninyow.jukeboxgui.network.PlaylistUploadPollPayload;
import com.armaninyow.jukeboxgui.network.PlaylistUploadRequestPayload;
import com.armaninyow.jukeboxgui.network.UploadUrlPayload;
import com.armaninyow.jukeboxgui.playlist.Playlist;
import com.armaninyow.jukeboxgui.playlist.PlaylistData;
import com.armaninyow.jukeboxgui.playlist.PlaylistManager;
import de.maxhenkel.audioplayer.api.AudioPlayerApi;
import de.maxhenkel.audioplayer.api.data.AudioFileMetadata;
import de.maxhenkel.audioplayer.webserver.WebServer;
import de.maxhenkel.audioplayer.webserver.WebServerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.JukeboxSongPlayer;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

import java.net.URI;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class PlaylistServer {

    private static final int COST = 2;
    private static final long UPLOAD_TIMEOUT_MS = 30L * 60L * 1000L;
    private static final long BATCH_QUIET_MS = 15_000L;
    private static final long FALLBACK_QUIET_MS = 15_000L;
    private static final Map<UUID, UploadSession> UPLOADS = new HashMap<>();

    private PlaylistServer() {
    }

    public static void init() {
        PlaylistManager.setAudio(new PlayerAudio());

        ServerPlayNetworking.registerGlobalReceiver(PlaylistRefreshPayload.ID, (payload, context) ->
            sendState(context.player(), payload.pos(), ""));

        ServerPlayNetworking.registerGlobalReceiver(PlaylistActionPayload.ID, (payload, context) ->
            handleAction(context.player(), payload.pos(), payload.action(), payload.name(), payload.audioId()));

        ServerPlayNetworking.registerGlobalReceiver(PlaylistUploadRequestPayload.ID, (payload, context) ->
            requestUpload(context.player(), payload.pos()));

        ServerPlayNetworking.registerGlobalReceiver(PlaylistUploadPollPayload.ID, (payload, context) ->
            pollUpload(context.player(), payload.pos()));
    }

    public static void sendState(ServerPlayer player, BlockPos pos, String message) {
        if (!ServerPlayNetworking.canSend(player, PlaylistStatePayload.ID)) {
            return;
        }
        ServerLevel level = player.level() instanceof ServerLevel serverLevel ? serverLevel : null;
        JukeboxBlockEntity jukebox = level == null ? null
            : level.getBlockEntity(pos) instanceof JukeboxBlockEntity entity ? entity : null;
        ItemStack disc = jukebox == null ? ItemStack.EMPTY : jukebox.getTheItem();
        Playlist playlist = PlaylistData.get(disc);
        if (playlist == null && jukebox != null && level != null) {
            playlist = PlaylistManager.ensurePlaylist(level, jukebox);
        }
        List<Playlist.Entry> songs = playlist == null ? List.of() : playlist.songs();
        PlayerAudio audio = PlaylistManager.audio() instanceof PlayerAudio playerAudio ? playerAudio : null;

        UUID current = null;
        if (audio != null && !disc.isEmpty()) {
            current = audio.currentAudioId(disc);
        }
        if (current == null && playlist != null) {
            current = playlist.effectiveCurrent();
        }
        int currentIndex = current == null ? -1 : indexOf(songs, current);

        String currentTitle = "";
        long ticks = 0L;
        float totalSeconds = 0f;
        boolean playing = false;
        boolean paused = false;
        boolean shuffle = playlist != null && playlist.shuffle();
        boolean loop = playlist != null && playlist.loop();
        boolean pending = false;

        if (jukebox != null) {
            JukeboxSongPlayer songPlayer = jukebox.getSongPlayer();
            IJukeboxSongPlayer access = (IJukeboxSongPlayer) songPlayer;
            JukeboxSong song = songPlayer.getSong();
            playing = songPlayer.isPlaying();
            paused = access.jukeboxgui$isPaused();
            if (song != null) {
                ticks = songPlayer.getTicksSinceSongStarted();
                totalSeconds = song.lengthInSeconds();
                currentTitle = song.description().getString();
            } else if (audio != null && current != null) {
                ticks = songPlayer.getTicksSinceSongStarted();
                totalSeconds = audio.durationSeconds(current);
            }
            if (playlist != null && current != null) {
                Playlist.Entry entry = playlist.entry(current);
                if (entry != null && !entry.title().isBlank()) currentTitle = entry.title();
            }
            if (currentTitle.isBlank() && !disc.isEmpty()) {
                currentTitle = disc.getHoverName().getString();
            }
        }

        UploadSession session = UPLOADS.get(player.getUUID());
        pending = session != null && session.pos.equals(pos);

        ServerPlayNetworking.send(player, new PlaylistStatePayload(
            pos,
            disc.isEmpty() ? Optional.empty() : Optional.of(disc.copy()),
            songs,
            currentIndex,
            currentTitle,
            playing,
            paused,
            ticks,
            totalSeconds,
            shuffle,
            loop,
            pending,
            COST,
            player.experienceLevel,
            message
        ));
    }

    private static void handleAction(ServerPlayer player, BlockPos pos, PlaylistActionPayload.Action action,
                                     String name, String audioId) {
        ServerLevel level = player.level() instanceof ServerLevel serverLevel ? serverLevel : null;
        JukeboxBlockEntity jukebox = level == null ? null
            : level.getBlockEntity(pos) instanceof JukeboxBlockEntity entity ? entity : null;
        if (level == null || jukebox == null
            || player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 64.0D) {
            sendState(player, pos, "Jukebox is not available.");
            return;
        }

        switch (action) {
            case PLAY_PAUSE -> PlaylistManager.togglePlay(level, pos);
            case PREVIOUS -> PlaylistManager.skip(level, pos, -1);
            case NEXT -> PlaylistManager.skip(level, pos, 1);
            case SHUFFLE -> PlaylistManager.toggleShuffle(level, pos);
            case LOOP -> PlaylistManager.toggleLoop(level, pos);
            case REMOVE -> {
                UUID id = parse(audioId);
                if (id == null || !PlaylistManager.removeSong(level, pos, id)) {
                    sendState(player, pos, "Could not remove that song.");
                    return;
                }
            }
            case RENAME -> {
                if (player.experienceLevel < 1) {
                    sendState(player, pos, "Need 1 XP level.");
                    return;
                }
                if (!PlaylistManager.rename(level, pos, name)) {
                    sendState(player, pos, "Enter a different name.");
                    return;
                }
                player.giveExperienceLevels(-1);
            }
            case CLEAR -> {
                if (!PlaylistManager.clear(level, pos)) {
                    sendState(player, pos, "This disc is not a playlist.");
                    return;
                }
            }
            case TAKE -> {
                ItemStack disc = PlaylistManager.take(level, pos);
                if (disc.isEmpty()) {
                    sendState(player, pos, "The jukebox is empty.");
                    return;
                }
                if (!player.getInventory().add(disc)) {
                    player.drop(disc, false, Prediction.PREDICTED);
                }
                sendState(player, pos, "Disc taken.");
                return;
            }
            case CANCEL_UPLOAD -> {
                UPLOADS.remove(player.getUUID());
                sendState(player, pos, "Upload cancelled.");
                return;
            }
        }
        sendState(player, pos, "");
    }

    private static void requestUpload(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.level() instanceof ServerLevel serverLevel ? serverLevel : null;
        JukeboxBlockEntity jukebox = level == null ? null
            : level.getBlockEntity(pos) instanceof JukeboxBlockEntity entity ? entity : null;
        if (level == null || jukebox == null || jukebox.getTheItem().isEmpty()) {
            sendState(player, pos, "Put a disc in the jukebox first.");
            return;
        }
        if (player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 64.0D) {
            sendState(player, pos, "Move closer to the jukebox.");
            return;
        }
        Playlist playlist = PlaylistData.get(jukebox.getTheItem());
        if (playlist != null && playlist.songs().size() >= Playlist.MAX_SONGS) {
            sendState(player, pos, "This playlist is full.");
            return;
        }
        if (player.experienceLevel < COST) {
            sendState(player, pos, "Need 2 XP levels.");
            return;
        }
        WebServer webServer = WebServerEvents.getWebServer();
        if (webServer == null) {
            sendState(player, pos, "Upload server is not running.");
            return;
        }
        UUID token = webServer.getTokenManager().generateToken(player.getUUID());
        URI uri = WebServer.generateUploadUrl(token);
        if (uri == null) {
            sendState(player, pos, "Upload link is not configured.");
            return;
        }
        UPLOADS.put(player.getUUID(), new UploadSession(pos, knownUploads(player), System.currentTimeMillis()));
        ServerPlayNetworking.send(player, new UploadUrlPayload(uri.toString()));
        sendState(player, pos, "Upload link opened.");
    }

    public static boolean hasUpload(ServerPlayer player) {
        return UPLOADS.containsKey(player.getUUID());
    }

    public static void onUploadBatchStart(ServerPlayer player) {
        UploadSession session = UPLOADS.get(player.getUUID());
        if (session == null) return;
        session.batch = true;
        session.lastNewAt = System.currentTimeMillis();
    }

    public static void onUploadBatchDone(ServerPlayer player) {
        onUploadBatchDone(player, -1);
    }

    public static void onUploadBatchDone(ServerPlayer player, int expected) {
        UploadSession session = UPLOADS.get(player.getUUID());
        if (session == null) return;
        session.batch = true;
        session.batchDone = true;
        session.expected = expected;
        session.lastNewAt = System.currentTimeMillis();
        pollUpload(player, session.pos);
    }

    private static void pollUpload(ServerPlayer player, BlockPos pos) {
        UploadSession session = UPLOADS.get(player.getUUID());
        if (session == null || !session.pos.equals(pos)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - session.startedAt > UPLOAD_TIMEOUT_MS) {
            UPLOADS.remove(player.getUUID());
            sendState(player, pos, "Upload timed out.");
            return;
        }
        ServerLevel level = player.level() instanceof ServerLevel serverLevel ? serverLevel : null;
        JukeboxBlockEntity jukebox = level == null ? null
            : level.getBlockEntity(pos) instanceof JukeboxBlockEntity entity ? entity : null;
        if (level == null || jukebox == null || jukebox.getTheItem().isEmpty()) {
            UPLOADS.remove(player.getUUID());
            sendState(player, pos, "Put the disc back in the jukebox.");
            return;
        }
        if (session.batchDone && session.expected == 0) {
            finishUpload(player, pos);
            return;
        }
        if (session.batchDone && session.expected > 0 && session.seen >= session.expected) {
            finishUpload(player, pos);
            return;
        }
        if (session.batchDone && now - session.lastNewAt > BATCH_QUIET_MS) {
            finishUpload(player, pos);
            return;
        }
        if (!session.batch && session.anyUpload && now - session.lastNewAt > FALLBACK_QUIET_MS) {
            UPLOADS.remove(player.getUUID());
            sendState(player, pos, "Upload finished.");
            return;
        }

        List<AudioFileMetadata> fresh = newUploads(player, session.known);
        if (fresh.isEmpty()) {
            return;
        }
        JukeboxGUI.LOGGER.info("Playlist upload poll for {}: {} new file(s)",
            player.getName().getString(), fresh.size());
        session.anyUpload = true;
        session.lastNewAt = now;
        session.seen += fresh.size();
        fresh.sort((left, right) -> Long.compare(created(left), created(right)));

        int added = 0;
        boolean outOfXp = false;
        String failure = "";
        for (AudioFileMetadata uploaded : fresh) {
            if (player.experienceLevel < COST) {
                outOfXp = true;
                break;
            }
            String title = uploaded.getFileName();
            if (title == null || title.isBlank()) title = uploaded.getAudioId().toString();
            session.known.add(uploaded.getAudioId());
            if (!PlaylistManager.addSong(level, pos, player, uploaded.getAudioId(), title)) {
                failure = "Could not add one of the songs.";
                continue;
            }
            player.giveExperienceLevels(-COST);
            added++;
        }
        if (added > 0) {
            session.lastNewAt = now;
        }
        String message;
        if (added > 0) {
            message = added == 1 ? "Song added — 2 XP levels."
                : "Added " + added + " songs — 2 XP levels each.";
        } else if (outOfXp) {
            message = "Need 2 XP levels per song.";
        } else if (!failure.isBlank()) {
            message = failure;
        } else {
            return;
        }
        sendState(player, pos, message);
        if (session.batchDone && session.expected > 0 && session.seen >= session.expected) {
            finishUpload(player, pos);
        } else if (session.batchDone && now - session.lastNewAt > BATCH_QUIET_MS) {
            finishUpload(player, pos);
        }
    }

    private static void finishUpload(ServerPlayer player, BlockPos pos) {
        UPLOADS.remove(player.getUUID());
        sendState(player, pos, "Upload finished.");
    }

    private static Set<UUID> knownUploads(ServerPlayer player) {
        Set<UUID> known = new HashSet<>();
        for (AudioFileMetadata metadata : AudioPlayerApi.instance().getAllMetadata()) {
            if (isOwner(metadata, player)) known.add(metadata.getAudioId());
        }
        return known;
    }

    private static List<AudioFileMetadata> newUploads(ServerPlayer player, Set<UUID> known) {
        List<AudioFileMetadata> found = new java.util.ArrayList<>();
        for (AudioFileMetadata metadata : AudioPlayerApi.instance().getAllMetadata()) {
            if (!isOwner(metadata, player) || known.contains(metadata.getAudioId())) continue;
            found.add(metadata);
        }
        return found;
    }

    private static boolean isOwner(AudioFileMetadata metadata, ServerPlayer player) {
        return metadata.getOwner() != null && metadata.getOwner().getUUID().equals(player.getUUID());
    }

    private static long created(AudioFileMetadata metadata) {
        Long created = metadata.getCreated();
        return created == null ? 0L : created;
    }

    private static int indexOf(List<Playlist.Entry> songs, UUID audioId) {
        for (int i = 0; i < songs.size(); i++) {
            if (songs.get(i).audioId().equals(audioId)) return i;
        }
        return -1;
    }

    private static UUID parse(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static final class UploadSession {
        private final BlockPos pos;
        private final Set<UUID> known;
        private final long startedAt;
        private boolean batch;
        private boolean batchDone;
        private boolean anyUpload;
        private int expected = -1;
        private int seen;
        private long lastNewAt;

        private UploadSession(BlockPos pos, Set<UUID> known, long startedAt) {
            this.pos = pos;
            this.known = known;
            this.startedAt = startedAt;
            this.lastNewAt = startedAt;
        }
    }
}
