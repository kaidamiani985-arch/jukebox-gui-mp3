package com.armaninyow.jukeboxgui.playlist;

import com.armaninyow.jukeboxgui.IJukeboxSongPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.JukeboxSongPlayer;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class PlaylistManager {

    private static final Map<BlockPos, Session> SESSIONS = new HashMap<>();
    private static PlaylistAudio audio;

    private PlaylistManager() {
    }

    public static void setAudio(PlaylistAudio implementation) {
        audio = implementation;
    }

    public static PlaylistAudio audio() {
        return audio;
    }

    public static Session getSession(BlockPos pos) {
        return SESSIONS.get(pos);
    }

    public static void clearSession(BlockPos pos) {
        SESSIONS.remove(pos);
    }

    public static boolean onPlay(LevelAccessor level, BlockPos pos, JukeboxSongPlayer player) {
        if (!(level instanceof ServerLevel serverLevel) || audio == null) return false;
        JukeboxBlockEntity jukebox = jukebox(serverLevel, pos);
        if (jukebox == null) {
            SESSIONS.remove(pos);
            return false;
        }
        ItemStack disc = jukebox.getTheItem();
        Playlist playlist = PlaylistData.get(disc);
        if (playlist == null) playlist = ensurePlaylist(serverLevel, jukebox);
        if (playlist == null || playlist.songs().isEmpty()) {
            SESSIONS.remove(pos);
            return false;
        }

        Session session = SESSIONS.get(pos);
        if (session != null && session.level != serverLevel) {
            SESSIONS.remove(pos);
            session = null;
        }
        if (session != null && session.settingItem) {
            return false;
        }

        if (session != null && !playlist.id().equals(session.playlistId)) {
            SESSIONS.remove(pos);
            session = null;
        }
        UUID itemAudio = audio.currentAudioId(disc);
        if (session != null && itemAudio != null && itemAudio.equals(session.currentId())) {
            return false;
        }
        if (session != null) {
            SESSIONS.remove(pos);
        }

        List<UUID> order = ordered(playlist, serverLevel);
        if (order.isEmpty()) return false;
        Session started = new Session(serverLevel, pos, order, 0, playlist.id());
        started.active = true;
        SESSIONS.put(pos, started);

        UUID first = order.get(0);
        if (itemAudio == null || !itemAudio.equals(first)) {
            ItemStack copy = audio.applyTrack(disc, playlist, first);
            if (copy == null) {
                SESSIONS.remove(pos);
                return false;
            }
            stopCustom(jukebox);
            started.settingItem = true;
            jukebox.setTheItem(copy);
            started.settingItem = false;
            return true;
        }

        if (!first.equals(playlist.current())) {
            Playlist updated = playlist.withCurrent(first);
            PlaylistData.set(disc, updated);
            PlaylistManifest.write(serverLevel.getServer(), updated);
        }
        return false;
    }

    public static boolean onTick(LevelAccessor level, BlockPos pos, JukeboxSongPlayer player) {
        if (!(level instanceof ServerLevel serverLevel) || audio == null) return false;
        JukeboxBlockEntity jukebox = jukebox(serverLevel, pos);
        if (jukebox == null) {
            SESSIONS.remove(pos);
            return false;
        }
        Playlist playlist = PlaylistData.get(jukebox.getTheItem());
        if (playlist == null || playlist.songs().isEmpty()) {
            SESSIONS.remove(pos);
            return false;
        }

        Session session = SESSIONS.get(pos);
        if (session == null) {
            ensureSession(serverLevel, jukebox, playlist);
            return false;
        }
        if (session.settingItem) {
            return false;
        }

        JukeboxSong song = player.getSong();
        if (song != null) {
            if (!song.hasFinished(player.getTicksSinceSongStarted())) {
                return false;
            }
            return advance(serverLevel, jukebox, session);
        }

        // AudioPlayer custom discs do not expose a JukeboxSong. The AudioPlayer
        // channel is cleared when the file finishes, so watch isPlaying().
        if (!session.active) {
            session.silentTicks = 0;
            return false;
        }
        if (player.isPlaying()) {
            session.active = true;
            session.silentTicks = 0;
            return false;
        }
        if (++session.silentTicks < 3) {
            return false;
        }
        return advance(serverLevel, jukebox, session);
    }

    public static void onSetItem(ServerLevel level, BlockPos pos, ItemStack stack) {
        Session session = SESSIONS.get(pos);
        if (session == null || session.settingItem) return;
        JukeboxBlockEntity jukebox = jukebox(level, pos);
        Playlist playlist = stack == null || stack.isEmpty() ? null : PlaylistData.get(stack);
        if (playlist == null || !playlist.id().equals(session.playlistId)) {
            stopCustom(jukebox);
            SESSIONS.remove(pos);
            return;
        }
        UUID audioId = audio == null ? null : audio.currentAudioId(stack);
        if (audioId == null || !audioId.equals(session.currentId())) {
            stopCustom(jukebox);
            SESSIONS.remove(pos);
        }
    }

    public static void onRemoved(JukeboxBlockEntity jukebox) {
        if (jukebox != null) {
            stopCustom(jukebox);
            SESSIONS.remove(jukebox.getBlockPos());
        }
    }

    public static void stopAudio(JukeboxBlockEntity jukebox) {
        stopCustom(jukebox);
    }

    private static boolean advance(ServerLevel level, JukeboxBlockEntity jukebox, Session session) {
        Playlist playlist = PlaylistData.get(jukebox.getTheItem());
        if (playlist == null) {
            SESSIONS.remove(session.pos);
            return false;
        }
        int nextIndex = session.index + 1;
        if (nextIndex >= session.order.size()) {
            if (!playlist.loop()) {
                SESSIONS.remove(session.pos);
                return false;
            }
            if (playlist.shuffle()) {
                List<UUID> reshuffled = ordered(playlist, level);
                if (reshuffled.isEmpty()) {
                    SESSIONS.remove(session.pos);
                    return false;
                }
                session.order.clear();
                session.order.addAll(reshuffled);
            }
            nextIndex = 0;
        }
        UUID audioId = session.order.get(nextIndex);
        if (!playTrack(level, jukebox, playlist, session, audioId)) {
            SESSIONS.remove(session.pos);
            return false;
        }
        return true;
    }

    private static void ensureSession(ServerLevel level, JukeboxBlockEntity jukebox, Playlist playlist) {
        if (audio == null) return;
        List<UUID> order = ordered(playlist, level);
        if (order.isEmpty()) return;
        ItemStack disc = jukebox.getTheItem();
        UUID current = audio.currentAudioId(disc);
        if (current == null || !order.contains(current)) {
            current = playlist.effectiveCurrent();
        }
        int index = current == null ? 0 : Math.max(0, order.indexOf(current));
        Session session = new Session(level, jukebox.getBlockPos(), order, index, playlist.id());
        session.active = jukebox.getSongPlayer().isPlaying();
        SESSIONS.put(jukebox.getBlockPos(), session);
    }

    public static Playlist ensurePlaylist(ServerLevel level, JukeboxBlockEntity jukebox) {
        if (audio == null || jukebox == null) return null;
        ItemStack disc = jukebox.getTheItem();
        Playlist existing = PlaylistData.get(disc);
        if (existing != null) return existing;
        UUID current = audio.currentAudioId(disc);
        if (current == null) return null;
        Playlist created = new Playlist(
            UUID.randomUUID(), null, discName(disc), false, false, current,
            List.of(new Playlist.Entry(current, audio.title(current)))
        );
        PlaylistData.set(disc, created);
        PlaylistManifest.write(level.getServer(), created);
        jukebox.setChanged();
        return created;
    }

    public static void togglePlay(ServerLevel level, BlockPos pos) {
        JukeboxBlockEntity jukebox = jukebox(level, pos);
        if (jukebox == null) return;
        ItemStack disc = jukebox.getTheItem();
        Playlist playlist = PlaylistData.get(disc);
        if (playlist == null) playlist = ensurePlaylist(level, jukebox);
        if (playlist == null || playlist.songs().isEmpty()) return;
        JukeboxSongPlayer player = jukebox.getSongPlayer();
        IJukeboxSongPlayer access = (IJukeboxSongPlayer) player;
        Session session = SESSIONS.get(pos);

        if (access.jukeboxgui$isPaused()) {
            access.jukeboxgui$setPaused(false);
            if (session == null) {
                ensureSession(level, jukebox, playlist);
                session = SESSIONS.get(pos);
            }
            UUID current = session == null ? playlist.effectiveCurrent() : session.currentId();
            if (current == null || !playTrack(level, jukebox, playlist, session, current)) {
                startPlaylist(level, jukebox, playlist);
            }
            return;
        }

        if (player.isPlaying()) {
            access.jukeboxgui$setPaused(true);
            stopCustom(jukebox);
            if (session != null) session.active = false;
            return;
        }

        access.jukeboxgui$setPaused(false);
        startPlaylist(level, jukebox, playlist);
    }

    public static void skip(ServerLevel level, BlockPos pos, int direction) {
        JukeboxBlockEntity jukebox = jukebox(level, pos);
        if (jukebox == null) return;
        ItemStack disc = jukebox.getTheItem();
        Playlist playlist = PlaylistData.get(disc);
        if (playlist == null) playlist = ensurePlaylist(level, jukebox);
        if (playlist == null || playlist.songs().isEmpty()) return;
        JukeboxSongPlayer player = jukebox.getSongPlayer();
        IJukeboxSongPlayer access = (IJukeboxSongPlayer) player;

        Session session = SESSIONS.get(pos);
        if (session == null) {
            ensureSession(level, jukebox, playlist);
            session = SESSIONS.get(pos);
        }
        if (session == null) {
            startPlaylist(level, jukebox, playlist);
            return;
        }

        int target = session.index + direction;
        if (target < 0) target = 0;
        if (target >= session.order.size()) {
            if (playlist.loop()) {
                target = 0;
            } else {
                access.jukeboxgui$setPaused(false);
                stopCustom(jukebox);
                player.stop(level, level.getBlockState(pos));
                SESSIONS.remove(pos);
                return;
            }
        }
        UUID audioId = session.order.get(target);
        access.jukeboxgui$setPaused(false);
        playTrack(level, jukebox, playlist, session, audioId);
    }

    private static void startPlaylist(ServerLevel level, JukeboxBlockEntity jukebox, Playlist playlist) {
        if (audio == null) return;
        List<UUID> order = ordered(playlist, level);
        if (order.isEmpty()) return;
        SESSIONS.remove(jukebox.getBlockPos());
        Session started = new Session(level, jukebox.getBlockPos(), order, 0, playlist.id());
        started.active = true;
        SESSIONS.put(jukebox.getBlockPos(), started);
        if (!playTrack(level, jukebox, playlist, started, order.get(0))) {
            SESSIONS.remove(jukebox.getBlockPos());
        }
    }

    private static boolean playTrack(ServerLevel level, JukeboxBlockEntity jukebox,
                                     Playlist playlist, Session session, UUID audioId) {
        if (audio == null || audioId == null) return false;
        ItemStack copy = audio.applyTrack(jukebox.getTheItem(), playlist, audioId);
        if (copy == null) return false;
        stopCustom(jukebox);
        if (session != null) session.settingItem = true;
        jukebox.setTheItem(copy);
        if (session != null) {
            session.settingItem = false;
            int index = session.order.indexOf(audioId);
            if (index >= 0) session.index = index;
            session.active = true;
            session.silentTicks = 0;
        }
        return true;
    }

    private static void stopCustom(JukeboxBlockEntity jukebox) {
        if (audio != null) audio.stopCustom(jukebox);
    }

    public static void toggleShuffle(ServerLevel level, BlockPos pos) {
        JukeboxBlockEntity jukebox = jukebox(level, pos);
        if (jukebox == null) return;
        ItemStack disc = jukebox.getTheItem();
        Playlist playlist = PlaylistData.get(disc);
        if (playlist == null) return;
        Playlist updated = playlist.withShuffle(!playlist.shuffle());
        PlaylistData.set(disc, updated);
        PlaylistManifest.write(level.getServer(), updated);
        jukebox.setChanged();

        Session session = SESSIONS.get(pos);
        if (session == null || session.order.isEmpty()) return;
        int prefixEnd = Math.min(session.index + 1, session.order.size());
        List<UUID> prefix = new ArrayList<>(session.order.subList(0, prefixEnd));
        List<UUID> remaining;
        if (updated.shuffle()) {
            remaining = new ArrayList<>(session.order.subList(prefixEnd, session.order.size()));
            shuffle(remaining, level);
        } else {
            Set<UUID> used = new HashSet<>(prefix);
            remaining = new ArrayList<>();
            for (Playlist.Entry entry : updated.songs()) {
                if (!used.contains(entry.audioId())) remaining.add(entry.audioId());
            }
        }
        session.order.clear();
        session.order.addAll(prefix);
        session.order.addAll(remaining);
    }

    public static void toggleLoop(ServerLevel level, BlockPos pos) {
        JukeboxBlockEntity jukebox = jukebox(level, pos);
        if (jukebox == null) return;
        ItemStack disc = jukebox.getTheItem();
        Playlist playlist = PlaylistData.get(disc);
        if (playlist == null) return;
        Playlist updated = playlist.withLoop(!playlist.loop());
        PlaylistData.set(disc, updated);
        PlaylistManifest.write(level.getServer(), updated);
        jukebox.setChanged();
    }

    public static boolean addSong(ServerLevel level, BlockPos pos, ServerPlayer player, UUID audioId, String title) {
        if (audio == null) return false;
        JukeboxBlockEntity jukebox = jukebox(level, pos);
        if (jukebox == null) return false;
        ItemStack disc = jukebox.getTheItem();
        Playlist existing = PlaylistData.get(disc);

        if (existing == null) {
            UUID current = audio.currentAudioId(disc);
            List<Playlist.Entry> songs = new ArrayList<>();
            if (current != null) {
                songs.add(new Playlist.Entry(current, audio.title(current)));
            }
            if (songs.size() >= Playlist.MAX_SONGS) return false;
            songs.add(new Playlist.Entry(audioId, title));
            UUID playlistCurrent = current == null ? audioId : current;
            Playlist playlist = new Playlist(
                UUID.randomUUID(),
                player.getUUID(),
                discName(disc),
                false,
                false,
                playlistCurrent,
                songs
            );
            if (current == null) {
                ItemStack copy = audio.applyTrack(disc, playlist, audioId);
                if (copy == null) return false;
                PlaylistData.set(copy, playlist);
                PlaylistManifest.write(level.getServer(), playlist);
                jukebox.setTheItem(copy);
            } else {
                PlaylistData.set(disc, playlist);
                PlaylistManifest.write(level.getServer(), playlist);
                jukebox.setChanged();
                ensureSession(level, jukebox, playlist);
            }
            return true;
        }

        if (existing.songs().size() >= Playlist.MAX_SONGS) return false;
        if (existing.has(audioId)) return false;
        List<Playlist.Entry> songs = new ArrayList<>(existing.songs());
        songs.add(new Playlist.Entry(audioId, title));
        Playlist updated = existing.withSongs(songs);
        PlaylistData.set(disc, updated);
        PlaylistManifest.write(level.getServer(), updated);
        jukebox.setChanged();

        Session session = SESSIONS.get(pos);
        if (session != null) {
            session.order.add(audioId);
        } else {
            ensureSession(level, jukebox, updated);
        }
        return true;
    }

    public static boolean removeSong(ServerLevel level, BlockPos pos, UUID audioId) {
        JukeboxBlockEntity jukebox = jukebox(level, pos);
        if (jukebox == null) return false;
        ItemStack disc = jukebox.getTheItem();
        Playlist playlist = PlaylistData.get(disc);
        if (playlist == null) return false;
        List<Playlist.Entry> songs = new ArrayList<>(playlist.songs());
        if (!songs.removeIf(entry -> entry.audioId().equals(audioId))) return false;
        if (songs.isEmpty()) {
            return clear(level, pos);
        }

        Session session = SESSIONS.get(pos);
        boolean current = audioId.equals(playlist.effectiveCurrent())
            || (session != null && audioId.equals(session.currentId()));

        if (!current) {
            Playlist updated = playlist.withSongs(songs);
            PlaylistData.set(disc, updated);
            PlaylistManifest.write(level.getServer(), updated);
            jukebox.setChanged();
            if (session != null) {
                int index = session.order.indexOf(audioId);
                if (index >= 0) {
                    session.order.remove(index);
                    if (index < session.index) session.index--;
                }
            }
            return true;
        }

        UUID next = songs.get(0).audioId();
        if (session != null) {
            int index = session.order.indexOf(audioId);
            if (index >= 0 && index + 1 < session.order.size()) {
                next = session.order.get(index + 1);
            }
        }
        Playlist updated = playlist.withSongs(songs).withCurrent(next);
        PlaylistData.set(disc, updated);
        PlaylistManifest.write(level.getServer(), updated);
        JukeboxSongPlayer player = jukebox.getSongPlayer();
        IJukeboxSongPlayer access = (IJukeboxSongPlayer) player;
        boolean wasPlaying = player.isPlaying() && !access.jukeboxgui$isPaused();
        SESSIONS.remove(pos);
        stopCustom(jukebox);
        access.jukeboxgui$setPaused(false);
        ItemStack copy = audio.applyTrack(disc, updated, next);
        if (copy == null) return false;
        if (wasPlaying) {
            jukebox.setTheItem(copy);
        } else {
            jukebox.setSongItemWithoutPlaying(copy);
        }
        return true;
    }

    public static boolean rename(ServerLevel level, BlockPos pos, String name) {
        JukeboxBlockEntity jukebox = jukebox(level, pos);
        if (jukebox == null) return false;
        ItemStack disc = jukebox.getTheItem();
        Playlist playlist = PlaylistData.get(disc);
        if (playlist == null) return false;
        String cleaned = clean(name);
        if (cleaned.isEmpty() || cleaned.equals(playlist.name())) return false;
        Playlist updated = playlist.withName(cleaned);
        PlaylistData.set(disc, updated);
        disc.set(DataComponents.CUSTOM_NAME,
            Component.literal(cleaned).withStyle(style -> style.withItalic(false)));
        PlaylistManifest.write(level.getServer(), updated);
        jukebox.setChanged();
        return true;
    }

    public static boolean clear(ServerLevel level, BlockPos pos) {
        JukeboxBlockEntity jukebox = jukebox(level, pos);
        if (jukebox == null) return false;
        ItemStack disc = jukebox.getTheItem();
        Playlist playlist = PlaylistData.get(disc);
        if (playlist == null) return false;

        SESSIONS.remove(pos);
        stopCustom(jukebox);
        JukeboxSongPlayer player = jukebox.getSongPlayer();
        ((IJukeboxSongPlayer) player).jukeboxgui$setPaused(false);
        player.stop(level, level.getBlockState(pos));

        ItemStack restored = disc.copy();
        if (audio != null) {
            audio.clearAudio(level.getServer(), restored);
        }
        restored.remove(DataComponents.CUSTOM_NAME);
        PlaylistData.clear(restored);
        jukebox.setSongItemWithoutPlaying(restored);
        PlaylistManifest.remove(level.getServer(), playlist.id());
        return true;
    }

    public static ItemStack take(ServerLevel level, BlockPos pos) {
        JukeboxBlockEntity jukebox = jukebox(level, pos);
        if (jukebox == null) return ItemStack.EMPTY;
        ItemStack disc = jukebox.getTheItem().copy();
        SESSIONS.remove(pos);
        stopCustom(jukebox);
        JukeboxSongPlayer player = jukebox.getSongPlayer();
        ((IJukeboxSongPlayer) player).jukeboxgui$setPaused(false);
        jukebox.setTheItem(ItemStack.EMPTY);
        return disc;
    }

    private static List<UUID> ordered(Playlist playlist, ServerLevel level) {
        List<UUID> order = new ArrayList<>();
        for (Playlist.Entry entry : playlist.songs()) {
            order.add(entry.audioId());
        }
        if (playlist.shuffle()) {
            shuffle(order, level);
        }
        return order;
    }

    private static void shuffle(List<UUID> values, ServerLevel level) {
        for (int i = values.size() - 1; i > 0; i--) {
            int j = level.getRandom().nextInt(i + 1);
            Collections.swap(values, i, j);
        }
    }

    private static JukeboxBlockEntity jukebox(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof JukeboxBlockEntity jukebox ? jukebox : null;
    }

    private static String discName(ItemStack disc) {
        String name = disc.getHoverName().getString();
        return name == null || name.isBlank() ? "Playlist" : name;
    }

    private static String clean(String name) {
        if (name == null) return "";
        String cleaned = name.replace("§", "").replace('\n', ' ').replace('\r', ' ').strip();
        return cleaned.length() > 48 ? cleaned.substring(0, 48) : cleaned;
    }

    public static final class Session {
        public final ServerLevel level;
        public final BlockPos pos;
        public final List<UUID> order;
        public final UUID playlistId;
        public int index;
        public boolean settingItem;
        public boolean active;
        public int silentTicks;

        public Session(ServerLevel level, BlockPos pos, List<UUID> order, int index, UUID playlistId) {
            this.level = level;
            this.pos = pos;
            this.order = new ArrayList<>(order);
            this.playlistId = playlistId;
            this.index = Math.max(0, Math.min(index, Math.max(0, this.order.size() - 1)));
        }

        public UUID currentId() {
            return order.isEmpty() ? null : order.get(Math.max(0, Math.min(index, order.size() - 1)));
        }
    }
}
