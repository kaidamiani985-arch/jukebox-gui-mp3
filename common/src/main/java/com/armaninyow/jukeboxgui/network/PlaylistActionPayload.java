package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record PlaylistActionPayload(BlockPos pos, Action action, String name, String audioId)
    implements CustomPacketPayload {

    public enum Action {
        PLAY_PAUSE,
        PREVIOUS,
        NEXT,
        SHUFFLE,
        LOOP,
        REMOVE,
        RENAME,
        CLEAR,
        TAKE,
        CANCEL_UPLOAD
    }

    public static final Identifier ID_VALUE =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "playlist_action");
    public static final Type<PlaylistActionPayload> ID = new Type<>(ID_VALUE);

    public static final StreamCodec<FriendlyByteBuf, PlaylistActionPayload> CODEC = StreamCodec.of(
        (buf, value) -> {
            buf.writeBlockPos(value.pos);
            buf.writeVarInt(value.action.ordinal());
            buf.writeUtf(value.name, 96);
            buf.writeUtf(value.audioId, 64);
        },
        buf -> {
            BlockPos pos = buf.readBlockPos();
            int index = Math.max(0, Math.min(Action.values().length - 1, buf.readVarInt()));
            return new PlaylistActionPayload(pos, Action.values()[index], buf.readUtf(96), buf.readUtf(64));
        }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
