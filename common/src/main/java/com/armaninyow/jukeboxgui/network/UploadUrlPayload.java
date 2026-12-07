package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record UploadUrlPayload(String url) implements CustomPacketPayload {

    public static final Identifier UPLOAD_URL_ID =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "upload_url");
    public static final Type<UploadUrlPayload> ID = new Type<>(UPLOAD_URL_ID);

    public static final StreamCodec<FriendlyByteBuf, UploadUrlPayload> CODEC = StreamCodec.of(
        (buf, value) -> buf.writeUtf(value.url),
        buf -> new UploadUrlPayload(buf.readUtf())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
