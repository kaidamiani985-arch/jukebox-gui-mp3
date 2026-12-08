package com.armaninyow.jukeboxgui.playlist;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

public final class PlaylistManifest {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private PlaylistManifest() {
    }

    private static Path path(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("audio_player_data").resolve("playlists.json");
    }

    public static synchronized void write(MinecraftServer server, Playlist playlist) {
        if (server == null || playlist == null) return;
        Path file = path(server);
        try {
            JsonObject root = read(file);
            JsonObject playlists = root.has("playlists") && root.get("playlists").isJsonObject()
                ? root.getAsJsonObject("playlists")
                : new JsonObject();
            JsonObject entry = new JsonObject();
            entry.addProperty("name", playlist.name());
            entry.addProperty("owner", playlist.owner() == null ? "" : playlist.owner().toString());
            entry.addProperty("shuffle", playlist.shuffle());
            entry.addProperty("loop", playlist.loop());
            JsonArray songs = new JsonArray();
            for (Playlist.Entry song : playlist.songs()) {
                JsonObject item = new JsonObject();
                item.addProperty("id", song.audioId().toString());
                item.addProperty("title", song.title());
                songs.add(item);
            }
            entry.add("songs", songs);
            playlists.add(playlist.id().toString(), entry);
            root.add("playlists", playlists);
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException exception) {
            JukeboxGUI.LOGGER.warn("Could not write playlist manifest", exception);
        } catch (RuntimeException exception) {
            JukeboxGUI.LOGGER.warn("Could not parse playlist manifest", exception);
        }
    }

    public static synchronized void remove(MinecraftServer server, UUID playlistId) {
        if (server == null || playlistId == null) return;
        Path file = path(server);
        try {
            JsonObject root = read(file);
            if (!root.has("playlists") || !root.get("playlists").isJsonObject()) return;
            JsonObject playlists = root.getAsJsonObject("playlists");
            if (!playlists.has(playlistId.toString())) return;
            playlists.remove(playlistId.toString());
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException exception) {
            JukeboxGUI.LOGGER.warn("Could not update playlist manifest", exception);
        } catch (RuntimeException exception) {
            JukeboxGUI.LOGGER.warn("Could not parse playlist manifest", exception);
        }
    }

    private static JsonObject read(Path file) throws IOException {
        if (!Files.isRegularFile(file)) return new JsonObject();
        String text = Files.readString(file, StandardCharsets.UTF_8);
        if (text.isBlank()) return new JsonObject();
        JsonElement parsed = JsonParser.parseString(text);
        return parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
    }
}
