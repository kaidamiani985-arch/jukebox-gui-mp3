package com.armaninyow.jukeboxgui.playlist;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class PlaylistData {

    public static final String KEY = "jukeboxgui";
    private static final String ID = "id";
    private static final String OWNER = "owner";
    private static final String NAME = "name";
    private static final String SHUFFLE = "shuffle";
    private static final String LOOP = "loop";
    private static final String CURRENT = "current";
    private static final String SONGS = "songs";
    private static final String SONG_ID = "id";
    private static final String SONG_TITLE = "title";

    private PlaylistData() {
    }

    public static boolean has(ItemStack stack) {
        return get(stack) != null;
    }

    public static Playlist get(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        CompoundTag tag = data.copyTag();
        if (!tag.contains(KEY)) return null;
        CompoundTag root = tag.getCompoundOrEmpty(KEY);
        UUID id = parse(root.getStringOr(ID, ""));
        if (id == null) return null;
        UUID owner = parse(root.getStringOr(OWNER, ""));
        String name = root.getStringOr(NAME, "");
        boolean shuffle = root.getBooleanOr(SHUFFLE, false);
        boolean loop = root.getBooleanOr(LOOP, false);
        ListTag list = root.getListOrEmpty(SONGS);
        List<Playlist.Entry> songs = new ArrayList<>();
        for (int i = 0; i < list.size() && songs.size() < Playlist.MAX_SONGS; i++) {
            CompoundTag entry = list.getCompoundOrEmpty(i);
            UUID audioId = parse(entry.getStringOr(SONG_ID, ""));
            if (audioId == null) continue;
            String title = entry.getStringOr(SONG_TITLE, "");
            if (title.length() > 96) title = title.substring(0, 96);
            songs.add(new Playlist.Entry(audioId, title));
        }
        if (songs.isEmpty()) return null;
        UUID current = parse(root.getStringOr(CURRENT, ""));
        Playlist playlist = new Playlist(id, owner, name, shuffle, loop, current, songs);
        return playlist.withCurrent(playlist.effectiveCurrent());
    }

    public static void set(ItemStack stack, Playlist playlist) {
        if (stack == null || stack.isEmpty() || playlist == null) {
            clear(stack);
            return;
        }
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            CompoundTag root = new CompoundTag();
            root.putString(ID, playlist.id().toString());
            root.putString(OWNER, playlist.owner() == null ? "" : playlist.owner().toString());
            root.putString(NAME, trim(playlist.name()));
            root.putBoolean(SHUFFLE, playlist.shuffle());
            root.putBoolean(LOOP, playlist.loop());
            root.putString(CURRENT, playlist.effectiveCurrent() == null ? "" : playlist.effectiveCurrent().toString());
            ListTag songs = new ListTag();
            for (Playlist.Entry entry : playlist.songs()) {
                CompoundTag song = new CompoundTag();
                song.putString(SONG_ID, entry.audioId().toString());
                song.putString(SONG_TITLE, trim(entry.title()));
                songs.add(song);
            }
            root.put(SONGS, songs);
            tag.put(KEY, root);
        });
    }

    public static void clear(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(KEY));
    }

    private static String trim(String value) {
        if (value == null) return "";
        String out = value.strip();
        if (out.length() > 96) out = out.substring(0, 96);
        return out;
    }

    private static UUID parse(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
