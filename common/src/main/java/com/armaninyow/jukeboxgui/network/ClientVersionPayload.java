package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record ClientVersionPayload(int version) implements CustomPacketPayload {

    public static final Identifier ID_VALUE =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "client_version");
    public static final Type<ClientVersionPayload> ID = new Type<>(ID_VALUE);

    public static final StreamCodec<FriendlyByteBuf, ClientVersionPayload> CODEC = StreamCodec.of(
        (buf, payload) -> buf.writeVarInt(payload.version),
        buf -> new ClientVersionPayload(buf.readVarInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
