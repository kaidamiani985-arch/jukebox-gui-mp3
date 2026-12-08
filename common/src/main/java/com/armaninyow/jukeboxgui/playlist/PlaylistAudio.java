package com.armaninyow.jukeboxgui.playlist;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

import java.util.UUID;

public interface PlaylistAudio {

    UUID currentAudioId(ItemStack stack);

    String title(UUID audioId);

    ItemStack applyTrack(ItemStack base, Playlist playlist, UUID audioId);

    boolean clearAudio(MinecraftServer server, ItemStack stack);

    boolean stopCustom(JukeboxBlockEntity jukebox);

    float durationSeconds(UUID audioId);
}
