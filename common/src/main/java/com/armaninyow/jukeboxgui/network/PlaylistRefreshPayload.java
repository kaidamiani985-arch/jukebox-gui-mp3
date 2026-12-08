package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record PlaylistRefreshPayload(BlockPos pos) implements CustomPacketPayload {

    public static final Identifier ID_VALUE =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "playlist_refresh");
    public static final Type<PlaylistRefreshPayload> ID = new Type<>(ID_VALUE);

    public static final StreamCodec<FriendlyByteBuf, PlaylistRefreshPayload> CODEC = StreamCodec.of(
        (buf, value) -> buf.writeBlockPos(value.pos),
        buf -> new PlaylistRefreshPayload(buf.readBlockPos())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
