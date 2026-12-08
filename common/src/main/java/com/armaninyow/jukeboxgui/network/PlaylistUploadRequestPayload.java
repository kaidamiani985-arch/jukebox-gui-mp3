package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record PlaylistUploadRequestPayload(BlockPos pos) implements CustomPacketPayload {

    public static final Identifier ID_VALUE =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "playlist_upload_request");
    public static final Type<PlaylistUploadRequestPayload> ID = new Type<>(ID_VALUE);

    public static final StreamCodec<FriendlyByteBuf, PlaylistUploadRequestPayload> CODEC = StreamCodec.of(
        (buf, value) -> buf.writeBlockPos(value.pos),
        buf -> new PlaylistUploadRequestPayload(buf.readBlockPos())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
