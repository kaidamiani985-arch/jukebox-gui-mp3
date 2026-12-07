package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record UploadRequestPayload(BlockPos pos, String name) implements CustomPacketPayload {

    public static final Identifier UPLOAD_REQUEST_ID =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "upload_request");
    public static final Type<UploadRequestPayload> ID = new Type<>(UPLOAD_REQUEST_ID);

    public static final StreamCodec<FriendlyByteBuf, UploadRequestPayload> CODEC = StreamCodec.of(
        (buf, value) -> {
            buf.writeBlockPos(value.pos);
            buf.writeUtf(value.name, 64);
        },
        buf -> new UploadRequestPayload(buf.readBlockPos(), buf.readUtf(64))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
