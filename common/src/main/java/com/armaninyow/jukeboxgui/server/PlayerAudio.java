package com.armaninyow.jukeboxgui.server;

import com.armaninyow.jukeboxgui.playlist.Playlist;
import com.armaninyow.jukeboxgui.playlist.PlaylistAudio;
import com.armaninyow.jukeboxgui.playlist.PlaylistData;
import de.maxhenkel.audioplayer.api.AudioPlayerApi;
import de.maxhenkel.audioplayer.api.data.AudioData;
import de.maxhenkel.audioplayer.api.data.AudioFileMetadata;
import de.maxhenkel.audioplayer.audioloader.AudioStorageManager;
import de.maxhenkel.audioplayer.audioloader.cache.CachedAudio;
import de.maxhenkel.audioplayer.interfaces.CustomJukeboxSongPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSongPlayer;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class PlayerAudio implements PlaylistAudio {

    private final Map<UUID, Float> durations = new HashMap<>();

    @Override
    public UUID currentAudioId(ItemStack stack) {
        var data = AudioPlayerApi.instance().getAudioData(stack);
        if (data.isPresent() && data.get() instanceof de.maxhenkel.audioplayer.audioloader.AudioData internal) {
            return internal.getSoundId();
        }
        return null;
    }

    @Override
    public String title(UUID audioId) {
        if (audioId == null) return "";
        return AudioPlayerApi.instance().getAudioFileMetadata(audioId)
            .map(metadata -> {
                String name = metadata.getFileName();
                return name == null || name.isBlank() ? audioId.toString() : name;
            })
            .orElse(audioId.toString());
    }

    @Override
    public ItemStack applyTrack(ItemStack base, Playlist playlist, UUID audioId) {
        AudioFileMetadata metadata = AudioPlayerApi.instance().getAudioFileMetadata(audioId).orElse(null);
        if (metadata == null) return null;
        ItemStack copy = base.copyWithCount(1);
        AudioPlayerApi.instance().createAudioData(metadata).saveToItem(copy);
        PlaylistData.set(copy, playlist.withCurrent(audioId));
        return copy;
    }

    @Override
    public boolean clearAudio(MinecraftServer server, ItemStack stack) {
        return AudioData.clear(server, stack);
    }

    @Override
    public boolean stopCustom(JukeboxBlockEntity jukebox) {
        if (jukebox == null) return false;
        JukeboxSongPlayer player = jukebox.getSongPlayer();
        if (player instanceof CustomJukeboxSongPlayer custom) {
            return custom.audioplayer$customStop();
        }
        return false;
    }

    @Override
    public float durationSeconds(UUID audioId) {
        if (audioId == null) return 0f;
        Float known = durations.get(audioId);
        if (known != null) return known;
        try {
            CachedAudio cached = AudioStorageManager.audioCache().getAudio(audioId);
            if (cached != null) {
                float duration = cached.getDurationSeconds();
                if (duration > 0f) durations.put(audioId, duration);
                return duration;
            }
        } catch (Exception ignored) {
        }
        return 0f;
    }
}
