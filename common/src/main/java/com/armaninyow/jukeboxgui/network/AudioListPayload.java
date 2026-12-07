package com.armaninyow.jukeboxgui.network;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

public record AudioListPayload(List<AudioEntry> entries, int xpLevel, String message)
    implements CustomPacketPayload {

    public static final Identifier AUDIO_LIST_ID =
        Identifier.fromNamespaceAndPath(JukeboxGUI.MOD_ID, "audio_list");
    public static final Type<AudioListPayload> ID = new Type<>(AUDIO_LIST_ID);

    public static final StreamCodec<FriendlyByteBuf, AudioListPayload> CODEC = StreamCodec.of(
        (buf, value) -> {
            buf.writeVarInt(value.entries.size());
            for (AudioEntry entry : value.entries) {
                buf.writeUtf(entry.id());
                buf.writeUtf(entry.title());
                buf.writeUtf(entry.owner());
                buf.writeLong(entry.created());
            }
            buf.writeVarInt(value.xpLevel);
            buf.writeUtf(value.message());
        },
        buf -> {
            int count = Math.min(buf.readVarInt(), 64);
            List<AudioEntry> entries = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                entries.add(new AudioEntry(buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readLong()));
            }
            return new AudioListPayload(entries, buf.readVarInt(), buf.readUtf());
        }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
