package com.armaninyow.jukeboxgui.playlist;

import java.util.List;
import java.util.UUID;

public record Playlist(UUID id, UUID owner, String name, boolean shuffle, boolean loop, UUID current, List<Entry> songs) {

    public record Entry(UUID audioId, String title) {
    }

    public static final int MAX_SONGS = 32;

    public Playlist {
        songs = List.copyOf(songs);
        name = name == null ? "" : name;
    }

    public Playlist withCurrent(UUID audioId) {
        return new Playlist(id, owner, name, shuffle, loop, audioId, songs);
    }

    public Playlist withShuffle(boolean value) {
        return new Playlist(id, owner, name, value, loop, current, songs);
    }

    public Playlist withLoop(boolean value) {
        return new Playlist(id, owner, name, shuffle, value, current, songs);
    }

    public Playlist withName(String value) {
        return new Playlist(id, owner, value, shuffle, loop, current, songs);
    }

    public Playlist withSongs(List<Entry> value) {
        return new Playlist(id, owner, name, shuffle, loop, current, value);
    }

    public boolean has(UUID audioId) {
        return songs.stream().anyMatch(entry -> entry.audioId().equals(audioId));
    }

    public Entry entry(UUID audioId) {
        return songs.stream().filter(entry -> entry.audioId().equals(audioId)).findFirst().orElse(null);
    }

    public UUID first() {
        return songs.isEmpty() ? null : songs.get(0).audioId();
    }

    public UUID effectiveCurrent() {
        if (current != null && has(current)) return current;
        return first();
    }
}
