package com.armaninyow.jukeboxgui.server;

import com.armaninyow.jukeboxgui.network.AudioApplyPayload;
import com.armaninyow.jukeboxgui.network.AudioEntry;
import com.armaninyow.jukeboxgui.network.AudioListPayload;
import com.armaninyow.jukeboxgui.network.AudioListRequestPayload;
import com.armaninyow.jukeboxgui.network.AudioUploadRequestPayload;
import com.armaninyow.jukeboxgui.network.JukeboxGuiPacket;
import com.armaninyow.jukeboxgui.screen.JukeboxScreenHandler;
import de.maxhenkel.audioplayer.api.AudioPlayerApi;
import de.maxhenkel.audioplayer.api.data.AudioData;
import de.maxhenkel.audioplayer.api.data.AudioFileMetadata;
import de.maxhenkel.audioplayer.webserver.WebServer;
import de.maxhenkel.audioplayer.webserver.WebServerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

import java.net.URI;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class AudioPlayerBridge {

    private static final int COST_LEVELS = 10;
    private static final int MAX_ENTRIES = 40;

    private AudioPlayerBridge() {
    }

    public static void init() {
        ServerPlayNetworking.registerGlobalReceiver(AudioListRequestPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            sendList(player, payload.pos(), "");
        });

        ServerPlayNetworking.registerGlobalReceiver(AudioApplyPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            apply(player, payload.pos(), payload.audioId());
        });

        ServerPlayNetworking.registerGlobalReceiver(AudioUploadRequestPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            sendUploadLink(player, payload.pos());
        });
    }

    private static JukeboxScreenHandler menuFor(ServerPlayer player, BlockPos pos) {
        if (!(player.containerMenu instanceof JukeboxScreenHandler menu)) return null;
        if (!menu.getPos().equals(pos)) return null;
        if (!(player.level().getBlockEntity(pos) instanceof JukeboxBlockEntity)) return null;
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0) return null;
        return menu;
    }

    private static void sendList(ServerPlayer player, BlockPos pos, String message) {
        if (menuFor(player, pos) == null) {
            ServerPlayNetworking.send(player, new AudioListPayload(List.of(), player.experienceLevel, "Open a jukebox first."));
            return;
        }
        AudioPlayerApi api = AudioPlayerApi.instance();
        List<AudioEntry> entries = api.getAllMetadata().stream()
            .filter(meta -> meta.getOwner() != null && meta.getOwner().getUUID().equals(player.getUUID()))
            .sorted(Comparator.comparingLong((AudioFileMetadata meta) ->
                meta.getCreated() == null ? 0L : meta.getCreated()).reversed())
            .limit(MAX_ENTRIES)
            .map(meta -> new AudioEntry(
                meta.getAudioId().toString(),
                meta.getFileName() == null || meta.getFileName().isBlank()
                    ? meta.getAudioId().toString()
                    : meta.getFileName(),
                meta.getOwner() == null ? "" : meta.getOwner().getName(),
                meta.getCreated() == null ? 0L : meta.getCreated()))
            .toList();
        ServerPlayNetworking.send(player, new AudioListPayload(entries, player.experienceLevel, message));
    }

    private static void apply(ServerPlayer player, BlockPos pos, String audioId) {
        JukeboxScreenHandler menu = menuFor(player, pos);
        if (menu == null) {
            sendList(player, pos, "Open a jukebox first.");
            return;
        }
        ItemStack disc = menu.slots.get(0).getItem();
        if (disc.isEmpty() || !disc.has(DataComponents.JUKEBOX_PLAYABLE)) {
            sendList(player, pos, "Put a music disc in the slot first.");
            return;
        }
        UUID id;
        try {
            id = UUID.fromString(audioId);
        } catch (IllegalArgumentException ignored) {
            sendList(player, pos, "Invalid upload.");
            return;
        }
        AudioPlayerApi api = AudioPlayerApi.instance();
        AudioFileMetadata metadata = api.getAudioFileMetadata(id).orElse(null);
        if (metadata == null || metadata.getOwner() == null || !metadata.getOwner().getUUID().equals(player.getUUID())) {
            sendList(player, pos, "You can only apply your own uploads.");
            return;
        }
        if (player.experienceLevel < COST_LEVELS) {
            sendList(player, pos, "Need 10 XP levels.");
            return;
        }

        ItemStack updated = disc.copy();
        String title = metadata.getFileName();
        if (title != null && !title.isBlank()) {
            updated.set(DataComponents.CUSTOM_NAME, Component.literal(title));
        }
        AudioData data = api.createAudioData(metadata);
        data.saveToItem(updated);
        menu.slots.get(0).set(updated);
        menu.slots.get(0).setChanged();
        player.giveExperienceLevels(-COST_LEVELS);
        JukeboxGuiPacket.sendToClient(player, (JukeboxBlockEntity) player.level().getBlockEntity(pos), pos);
        sendList(player, pos, "Applied " + (title == null ? "custom audio" : title) + " — 10 levels");
    }

    private static void sendUploadLink(ServerPlayer player, BlockPos pos) {
        if (menuFor(player, pos) == null) {
            sendList(player, pos, "Open a jukebox first.");
            return;
        }
        WebServer server = WebServerEvents.getWebServer();
        if (server == null) {
            sendList(player, pos, "Upload server is not running.");
            return;
        }
        UUID token = server.getTokenManager().generateToken(player.getUUID());
        URI uri = WebServer.generateUploadUrl(token);
        if (uri == null) {
            sendList(player, pos, "Upload URL is not configured.");
            return;
        }
        player.sendSystemMessage(
            Component.literal("Upload MP3: ")
                .append(Component.literal("Open upload page")
                    .withStyle(style -> style
                        .withColor(ChatFormatting.GREEN)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent.OpenUrl(uri))))
        );
        sendList(player, pos, "Upload link sent in chat.");
    }
}
