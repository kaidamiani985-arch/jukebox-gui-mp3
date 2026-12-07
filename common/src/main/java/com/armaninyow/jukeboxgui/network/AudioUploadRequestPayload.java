package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record AudioUploadRequestPayload(BlockPos pos) implements CustomPacketPayload {

    public static final Identifier AUDIO_UPLOAD_REQUEST_ID =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "audio_upload_request");
    public static final Type<AudioUploadRequestPayload> ID = new Type<>(AUDIO_UPLOAD_REQUEST_ID);

    public static final StreamCodec<FriendlyByteBuf, AudioUploadRequestPayload> CODEC = StreamCodec.of(
        (buf, value) -> buf.writeBlockPos(value.pos),
        buf -> new AudioUploadRequestPayload(buf.readBlockPos())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
