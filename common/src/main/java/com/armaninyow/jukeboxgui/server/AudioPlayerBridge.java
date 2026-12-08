package com.armaninyow.jukeboxgui.server;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import com.armaninyow.jukeboxgui.network.DiscActionPayload;
import com.armaninyow.jukeboxgui.network.DiscResultPayload;
import com.armaninyow.jukeboxgui.network.UploadPollPayload;
import com.armaninyow.jukeboxgui.network.UploadRequestPayload;
import com.armaninyow.jukeboxgui.network.UploadUrlPayload;
import com.armaninyow.jukeboxgui.playlist.Playlist;
import com.armaninyow.jukeboxgui.playlist.PlaylistData;
import com.armaninyow.jukeboxgui.playlist.PlaylistManifest;
import com.armaninyow.jukeboxgui.screen.CustomDiscMenu;
import de.maxhenkel.audioplayer.api.AudioPlayerApi;
import de.maxhenkel.audioplayer.api.data.AudioData;
import de.maxhenkel.audioplayer.api.data.AudioFileMetadata;
import de.maxhenkel.audioplayer.webserver.WebServer;
import de.maxhenkel.audioplayer.webserver.WebServerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class AudioPlayerBridge {

    private static final int APPLY_COST = 2;
    private static final int RENAME_COST = 1;
    private static final long UPLOAD_TIMEOUT_MS = 30L * 60L * 1000L;
    private static final long BATCH_QUIET_MS = 15_000L;
    private static final long FALLBACK_QUIET_MS = 15_000L;
    private static final int MAX_NAME_LENGTH = 48;

    private AudioPlayerBridge() {
    }

    private static final PlayerAudio PLAYER_AUDIO = new PlayerAudio();

    public static void init() {
        PlaylistServer.init();
        ServerPlayNetworking.registerGlobalReceiver(UploadRequestPayload.ID, (payload, context) ->
            requestUpload(context.player(), payload.pos(), payload.name()));

        ServerPlayNetworking.registerGlobalReceiver(UploadPollPayload.ID, (payload, context) ->
            pollUpload(context.player(), payload.pos()));

        ServerPlayNetworking.registerGlobalReceiver(DiscActionPayload.ID, (payload, context) ->
            handleAction(context.player(), payload.pos(), payload.action(), payload.name()));
    }

    private static CustomDiscMenu menuFor(ServerPlayer player, BlockPos pos) {
        if (!(player.containerMenu instanceof CustomDiscMenu menu)) {
            return null;
        }
        if (!menu.getPos().equals(pos)) {
            return null;
        }
        if (!(player.level().getBlockEntity(pos) instanceof JukeboxBlockEntity)) {
            return null;
        }
        if (player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 64.0D) {
            return null;
        }
        return menu;
    }

    private static void requestUpload(ServerPlayer player, BlockPos pos, String name) {
        CustomDiscMenu menu = menuFor(player, pos);
        if (menu == null) {
            result(player, pos, false, "Open a jukebox first.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        ItemStack disc = menu.getInput();
        if (disc.isEmpty() || !disc.has(DataComponents.JUKEBOX_PLAYABLE)) {
            result(player, pos, false, "Put a music disc in the slot.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        if (!menu.getOutput().isEmpty()) {
            result(player, pos, false, "Take the finished disc out first.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        String desiredName = cleanName(name);
        int cost = APPLY_COST + (needsRename(disc, desiredName) ? RENAME_COST : 0);
        if (player.experienceLevel < cost) {
            result(player, pos, false, "Need " + cost + " XP levels.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        WebServer server = WebServerEvents.getWebServer();
        if (server == null) {
            result(player, pos, false, "Upload server is not running.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        UUID token = server.getTokenManager().generateToken(player.getUUID());
        URI uri = WebServer.generateUploadUrl(token);
        if (uri == null) {
            result(player, pos, false, "Upload link is not configured.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        menu.setPending(new CustomDiscMenu.Pending(knownUploads(player), desiredName, System.currentTimeMillis()));
        ServerPlayNetworking.send(player, new UploadUrlPayload(uri.toString()));
    }

    public static boolean hasPending(ServerPlayer player) {
        CustomDiscMenu menu = openMenu(player);
        return menu != null && menu.getPending() != null;
    }

    public static void onUploadBatchStart(ServerPlayer player) {
        CustomDiscMenu menu = openMenu(player);
        if (menu == null || menu.getPending() == null) return;
        menu.getPending().markBatch();
    }

    public static void onUploadBatchDone(ServerPlayer player) {
        onUploadBatchDone(player, -1);
    }

    public static void onUploadBatchDone(ServerPlayer player, int expected) {
        CustomDiscMenu menu = openMenu(player);
        if (menu == null) return;
        CustomDiscMenu.Pending pending = menu.getPending();
        if (pending == null) return;
        pending.markBatchDone(expected);
        pollUpload(player, menu.getPos());
    }

    private static CustomDiscMenu openMenu(ServerPlayer player) {
        return player.containerMenu instanceof CustomDiscMenu menu ? menu : null;
    }

    private static void pollUpload(ServerPlayer player, BlockPos pos) {
        CustomDiscMenu menu = menuFor(player, pos);
        if (menu == null) {
            return;
        }
        CustomDiscMenu.Pending pending = menu.getPending();
        if (pending == null) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - pending.startedAt() > UPLOAD_TIMEOUT_MS) {
            finishPending(player, pos, menu, "Upload timed out — try again.", DiscResultPayload.SOUND_ERROR, false);
            return;
        }
        if (pending.batchDone() && pending.expected() == 0) {
            finishPending(player, pos, menu, "", DiscResultPayload.SOUND_SUCCESS, true);
            return;
        }
        if (pending.batchDone() && pending.expected() > 0 && pending.seen() >= pending.expected()) {
            finishPending(player, pos, menu, "", DiscResultPayload.SOUND_SUCCESS, true);
            return;
        }
        if (pending.batchDone() && now - pending.lastNewAt() > BATCH_QUIET_MS) {
            finishPending(player, pos, menu, "", DiscResultPayload.SOUND_SUCCESS, true);
            return;
        }
        if (!pending.batch() && pending.anyUpload() && now - pending.lastNewAt() > FALLBACK_QUIET_MS) {
            finishPending(player, pos, menu, "", DiscResultPayload.SOUND_SUCCESS, true);
            return;
        }

        ItemStack disc = menu.getInput();
        if (disc.isEmpty() || !disc.has(DataComponents.JUKEBOX_PLAYABLE)) {
            finishPending(player, pos, menu, "Put the disc back in the slot.", DiscResultPayload.SOUND_ERROR, false);
            return;
        }
        if (!menu.getOutput().isEmpty()) {
            finishPending(player, pos, menu, "Take the finished disc out first.", DiscResultPayload.SOUND_ERROR, false);
            return;
        }

        List<AudioFileMetadata> fresh = newUploads(player, pending);
        if (fresh.isEmpty()) {
            return;
        }
        JukeboxGUI.LOGGER.info("Disc upload poll for {}: {} new file(s)",
            player.getName().getString(), fresh.size());
        pending.markUploadSeen();
        pending.addSeen(fresh.size());
        fresh.sort((left, right) -> Long.compare(created(left), created(right)));

        int added = 0;
        boolean outOfXp = false;
        String failure = "";
        for (AudioFileMetadata uploaded : fresh) {
            disc = menu.getInput();
            if (disc.isEmpty()) break;
            int cost = APPLY_COST + (needsRename(disc, pending.name()) ? RENAME_COST : 0);
            if (player.experienceLevel < cost) {
                outOfXp = true;
                break;
            }
            ItemStack updated = applyUpload(player, disc, pending, uploaded);
            if (updated == null) {
                pending.knownUploads().add(uploaded.getAudioId());
                failure = "One uploaded song could not be added.";
                continue;
            }
            pending.knownUploads().add(uploaded.getAudioId());
            menu.setInput(updated);
            player.giveExperienceLevels(-cost);
            added++;
        }

        if (pending.batchDone() && pending.expected() == 0) {
            finishPending(player, pos, menu, "", DiscResultPayload.SOUND_SUCCESS, true);
            return;
        }
        if (pending.batchDone() && pending.expected() > 0 && pending.seen() >= pending.expected()) {
            finishPending(player, pos, menu, "", DiscResultPayload.SOUND_SUCCESS, true);
            return;
        }
        if (pending.batchDone() && pending.expected() > 0 && pending.seen() >= pending.expected()) {
            finishPending(player, pos, menu, "", DiscResultPayload.SOUND_SUCCESS, true);
            return;
        }
        if (pending.batchDone() && now - pending.lastNewAt() > BATCH_QUIET_MS) {
            finishPending(player, pos, menu, "", DiscResultPayload.SOUND_SUCCESS, true);
            return;
        }
        if (outOfXp) {
            pending.setNotice("Not enough XP for every song.");
        } else if (!failure.isBlank()) {
            pending.setNotice(failure);
        }
    }

    private static ItemStack applyUpload(ServerPlayer player, ItemStack disc,
                                         CustomDiscMenu.Pending pending, AudioFileMetadata uploaded) {
        String title = uploadedTitle(uploaded);
        Playlist playlist = PlaylistData.get(disc);
        ItemStack updated;
        if (playlist != null) {
            if (playlist.songs().size() >= Playlist.MAX_SONGS) return null;
            if (playlist.has(uploaded.getAudioId())) return null;
            List<Playlist.Entry> songs = new ArrayList<>(playlist.songs());
            songs.add(new Playlist.Entry(uploaded.getAudioId(), title));
            Playlist next = playlist.withSongs(songs).withName(displayName(disc, pending.name()));
            updated = disc.copyWithCount(1);
            PlaylistData.set(updated, next);
            applyName(updated, disc, pending.name());
            playlist = next;
        } else {
            UUID existingAudio = PLAYER_AUDIO.currentAudioId(disc);
            List<Playlist.Entry> songs = new ArrayList<>();
            String playlistName = displayName(disc, pending.name());
            if (existingAudio != null) {
                songs.add(new Playlist.Entry(existingAudio, PLAYER_AUDIO.title(existingAudio)));
                songs.add(new Playlist.Entry(uploaded.getAudioId(), title));
                playlist = new Playlist(
                    UUID.randomUUID(), player.getUUID(), playlistName, false, false, existingAudio, songs
                );
                updated = disc.copyWithCount(1);
                PlaylistData.set(updated, playlist);
                applyName(updated, disc, pending.name());
            } else {
                songs.add(new Playlist.Entry(uploaded.getAudioId(), title));
                playlist = new Playlist(
                    UUID.randomUUID(), player.getUUID(), playlistName, false, false,
                    uploaded.getAudioId(), songs
                );
                updated = PLAYER_AUDIO.applyTrack(disc, playlist, uploaded.getAudioId());
                if (updated == null) return null;
                applyName(updated, disc, pending.name());
            }
        }
        PlaylistManifest.write(player.level().getServer(), playlist);
        return updated;
    }

    private static void finishPending(ServerPlayer player, BlockPos pos, CustomDiscMenu menu,
                                      String message, int sound, boolean moveToOutput) {
        CustomDiscMenu.Pending pending = menu.getPending();
        boolean hadUpload = pending != null && pending.anyUpload();
        String pendingNotice = pending == null ? "" : pending.notice();
        menu.setPending(null);
        ItemStack disc = menu.getInput();
        int songs = 0;
        if (hadUpload && moveToOutput && !disc.isEmpty() && menu.getOutput().isEmpty()) {
            Playlist playlist = PlaylistData.get(disc);
            songs = playlist == null ? (isCustom(disc) ? 1 : 0) : playlist.songs().size();
            menu.setInput(ItemStack.EMPTY);
            menu.setOutput(disc.copyWithCount(1));
        }
        if (message == null || message.isBlank()) {
            if (songs > 0) {
                message = "Playlist ready — " + songs + " song" + (songs == 1 ? "" : "s") + ".";
                if (!pendingNotice.isBlank()) message += " " + pendingNotice;
            } else {
                message = pendingNotice.isBlank() ? "Upload finished." : pendingNotice;
            }
        }
        result(player, pos, sound != DiscResultPayload.SOUND_ERROR, message, sound);
    }

    private static void handleAction(ServerPlayer player, BlockPos pos, DiscActionPayload.Action action, String name) {
        CustomDiscMenu menu = menuFor(player, pos);
        if (menu == null) {
            result(player, pos, false, "Open a jukebox first.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        if (action == DiscActionPayload.Action.CANCEL) {
            finishPending(player, pos, menu, "Upload cancelled.", DiscResultPayload.SOUND_NONE, true);
            return;
        }
        if (!menu.getOutput().isEmpty()) {
            result(player, pos, false, "Take the finished disc out first.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        ItemStack disc = menu.getInput();
        if (disc.isEmpty() || !disc.has(DataComponents.JUKEBOX_PLAYABLE)) {
            result(player, pos, false, "Put a music disc in the slot.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        switch (action) {
            case RENAME -> rename(player, pos, menu, disc, name);
            case REVERT -> revert(player, pos, menu, disc);
        }
    }

    private static void rename(ServerPlayer player, BlockPos pos, CustomDiscMenu menu, ItemStack disc, String name) {
        if (!isCustom(disc)) {
            result(player, pos, false, "Only custom discs can be renamed.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        String desired = cleanName(name);
        if (desired.isEmpty()) {
            result(player, pos, false, "Enter a name.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        if (desired.equals(disc.getHoverName().getString())) {
            result(player, pos, false, "That is already the name.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        if (player.experienceLevel < RENAME_COST) {
            result(player, pos, false, "Need 1 XP level.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        ItemStack updated = disc.copyWithCount(1);
        updated.set(DataComponents.CUSTOM_NAME,
            Component.literal(desired).withStyle(style -> style.withItalic(false)));
        Playlist playlist = PlaylistData.get(disc);
        if (playlist != null) {
            Playlist renamed = playlist.withName(desired);
            PlaylistData.set(updated, renamed);
            PlaylistManifest.write(player.level().getServer(), renamed);
        }

        disc.shrink(1);
        menu.setInput(disc.isEmpty() ? ItemStack.EMPTY : disc);
        menu.setOutput(updated);
        player.giveExperienceLevels(-RENAME_COST);

        result(player, pos, true, "Disc renamed — 1 XP level.", DiscResultPayload.SOUND_SUCCESS);
    }

    private static void revert(ServerPlayer player, BlockPos pos, CustomDiscMenu menu, ItemStack disc) {
        if (!isCustom(disc)) {
            result(player, pos, false, "This disc has no custom audio.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        MinecraftServer server = player.level().getServer();
        ItemStack updated = disc.copyWithCount(1);
        if (server == null || !AudioData.clear(server, updated)) {
            result(player, pos, false, "Could not restore the disc.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        Playlist playlist = PlaylistData.get(disc);
        if (playlist != null) {
            PlaylistData.clear(updated);
            PlaylistManifest.remove(server, playlist.id());
        }
        updated.remove(DataComponents.CUSTOM_NAME);

        disc.shrink(1);
        menu.setInput(disc.isEmpty() ? ItemStack.EMPTY : disc);
        menu.setOutput(updated);

        result(player, pos, true, "Original disc restored.", DiscResultPayload.SOUND_SUCCESS);
    }

    private static String uploadedTitle(AudioFileMetadata metadata) {
        String name = metadata.getFileName();
        return name == null || name.isBlank() ? metadata.getAudioId().toString() : name;
    }

    private static String displayName(ItemStack disc, String desired) {
        if (desired != null && !desired.isBlank()) return desired;
        String name = disc.getHoverName().getString();
        return name == null || name.isBlank() ? "Playlist" : name;
    }

    private static Set<UUID> knownUploads(ServerPlayer player) {
        Set<UUID> known = new HashSet<>();
        for (AudioFileMetadata metadata : AudioPlayerApi.instance().getAllMetadata()) {
            if (isOwner(metadata, player)) {
                known.add(metadata.getAudioId());
            }
        }
        return known;
    }

    private static List<AudioFileMetadata> newUploads(ServerPlayer player, CustomDiscMenu.Pending pending) {
        List<AudioFileMetadata> found = new ArrayList<>();
        for (AudioFileMetadata metadata : AudioPlayerApi.instance().getAllMetadata()) {
            if (isOwner(metadata, player) && !pending.isKnown(metadata.getAudioId())) {
                found.add(metadata);
            }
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

    private static boolean isCustom(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().contains("audioplayer");
    }

    private static boolean needsRename(ItemStack disc, String desiredName) {
        return !desiredName.isEmpty() && !desiredName.equals(disc.getHoverName().getString());
    }

    private static void applyName(ItemStack stack, ItemStack original, String desiredName) {
        if (!needsRename(original, desiredName)) {
            return;
        }
        stack.set(DataComponents.CUSTOM_NAME,
            Component.literal(desiredName).withStyle(style -> style.withItalic(false)));
    }

    private static String cleanName(String name) {
        if (name == null) {
            return "";
        }
        String cleaned = name.replace("§", "")
            .replace('\n', ' ')
            .replace('\r', ' ')
            .strip();
        if (cleaned.length() > MAX_NAME_LENGTH) {
            cleaned = cleaned.substring(0, MAX_NAME_LENGTH);
        }
        return cleaned;
    }

    private static void result(ServerPlayer player, BlockPos pos, boolean ok, String message, int sound) {
        ServerPlayNetworking.send(player, new DiscResultPayload(pos, ok, message, sound));
    }
}
