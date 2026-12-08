package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import com.armaninyow.jukeboxgui.playlist.Playlist;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record PlaylistStatePayload(
    BlockPos pos,
    Optional<ItemStack> disc,
    List<Playlist.Entry> songs,
    int currentIndex,
    String currentTitle,
    boolean playing,
    boolean paused,
    long ticks,
    float totalSeconds,
    boolean shuffle,
    boolean loop,
    boolean pending,
    int cost,
    int xpLevel,
    String message
) implements CustomPacketPayload {

    public static final Identifier ID_VALUE =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "playlist_state_v2");
    public static final Type<PlaylistStatePayload> ID = new Type<>(ID_VALUE);

    public static final StreamCodec<RegistryFriendlyByteBuf, PlaylistStatePayload> CODEC = StreamCodec.of(
        (buf, value) -> {
            buf.writeBlockPos(value.pos);
            buf.writeBoolean(value.disc.isPresent());
            value.disc.ifPresent(stack -> ItemStack.STREAM_CODEC.encode(buf, stack));
            buf.writeVarInt(value.songs.size());
            for (Playlist.Entry song : value.songs) {
                buf.writeUtf(song.audioId().toString(), 64);
                buf.writeUtf(song.title(), 96);
            }
            buf.writeVarInt(value.currentIndex);
            buf.writeUtf(value.currentTitle, 96);
            buf.writeBoolean(value.playing);
            buf.writeBoolean(value.paused);
            buf.writeLong(value.ticks);
            buf.writeFloat(value.totalSeconds);
            buf.writeBoolean(value.shuffle);
            buf.writeBoolean(value.loop);
            buf.writeBoolean(value.pending);
            buf.writeVarInt(value.cost);
            buf.writeVarInt(value.xpLevel);
            buf.writeUtf(value.message, 128);
        },
        buf -> {
            BlockPos pos = buf.readBlockPos();
            Optional<ItemStack> disc = buf.readBoolean()
                ? Optional.of(ItemStack.STREAM_CODEC.decode(buf))
                : Optional.empty();
            int count = Math.min(buf.readVarInt(), Playlist.MAX_SONGS);
            List<Playlist.Entry> songs = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                UUID audioId = UUID.fromString(buf.readUtf(64));
                songs.add(new Playlist.Entry(audioId, buf.readUtf(96)));
            }
            int currentIndex = buf.readVarInt();
            String currentTitle = buf.readUtf(96);
            boolean playing = buf.readBoolean();
            boolean paused = buf.readBoolean();
            long ticks = buf.readLong();
            float totalSeconds = buf.readFloat();
            boolean shuffle = buf.readBoolean();
            boolean loop = buf.readBoolean();
            boolean pending = buf.readBoolean();
            int cost = buf.readVarInt();
            int xpLevel = buf.readVarInt();
            String message = buf.readUtf(128);
            return new PlaylistStatePayload(
                pos, disc, songs, currentIndex, currentTitle, playing, paused, ticks,
                totalSeconds, shuffle, loop, pending, cost, xpLevel, message
            );
        }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
