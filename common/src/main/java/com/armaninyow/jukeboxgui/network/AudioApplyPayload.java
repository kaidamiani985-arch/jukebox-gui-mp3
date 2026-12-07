package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record AudioApplyPayload(BlockPos pos, String audioId) implements CustomPacketPayload {

    public static final Identifier AUDIO_APPLY_ID =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "audio_apply");
    public static final Type<AudioApplyPayload> ID = new Type<>(AUDIO_APPLY_ID);

    public static final StreamCodec<FriendlyByteBuf, AudioApplyPayload> CODEC = StreamCodec.of(
        (buf, value) -> {
            buf.writeBlockPos(value.pos);
            buf.writeUtf(value.audioId);
        },
        buf -> new AudioApplyPayload(buf.readBlockPos(), buf.readUtf())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
