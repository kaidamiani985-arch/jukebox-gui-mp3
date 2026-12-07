package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record AudioListRequestPayload(BlockPos pos) implements CustomPacketPayload {

    public static final Identifier AUDIO_LIST_REQUEST_ID =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "audio_list_request");
    public static final Type<AudioListRequestPayload> ID = new Type<>(AUDIO_LIST_REQUEST_ID);

    public static final StreamCodec<FriendlyByteBuf, AudioListRequestPayload> CODEC = StreamCodec.of(
        (buf, value) -> buf.writeBlockPos(value.pos),
        buf -> new AudioListRequestPayload(buf.readBlockPos())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
