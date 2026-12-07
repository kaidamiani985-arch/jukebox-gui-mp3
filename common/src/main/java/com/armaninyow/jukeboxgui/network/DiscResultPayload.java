package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record DiscResultPayload(BlockPos pos, boolean ok, String message, int sound)
    implements CustomPacketPayload {

    public static final int SOUND_NONE = 0;
    public static final int SOUND_SUCCESS = 1;
    public static final int SOUND_ERROR = 2;

    public static final Identifier DISC_RESULT_ID =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "disc_result");
    public static final Type<DiscResultPayload> ID = new Type<>(DISC_RESULT_ID);

    public static final StreamCodec<FriendlyByteBuf, DiscResultPayload> CODEC = StreamCodec.of(
        (buf, value) -> {
            buf.writeBlockPos(value.pos);
            buf.writeBoolean(value.ok);
            buf.writeUtf(value.message);
            buf.writeVarInt(value.sound);
        },
        buf -> new DiscResultPayload(
            buf.readBlockPos(),
            buf.readBoolean(),
            buf.readUtf(),
            buf.readVarInt()
        )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
