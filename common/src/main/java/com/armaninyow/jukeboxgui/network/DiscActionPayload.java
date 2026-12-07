package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record DiscActionPayload(BlockPos pos, Action action, String name) implements CustomPacketPayload {

    public enum Action {
        RENAME,
        REVERT,
        CANCEL
    }

    public static final Identifier DISC_ACTION_ID =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "disc_action");
    public static final Type<DiscActionPayload> ID = new Type<>(DISC_ACTION_ID);

    public static final StreamCodec<FriendlyByteBuf, DiscActionPayload> CODEC = StreamCodec.of(
        (buf, value) -> {
            buf.writeBlockPos(value.pos);
            buf.writeVarInt(value.action.ordinal());
            buf.writeUtf(value.name, 64);
        },
        buf -> {
            BlockPos pos = buf.readBlockPos();
            int index = Math.max(0, Math.min(Action.values().length - 1, buf.readVarInt()));
            return new DiscActionPayload(pos, Action.values()[index], buf.readUtf(64));
        }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
