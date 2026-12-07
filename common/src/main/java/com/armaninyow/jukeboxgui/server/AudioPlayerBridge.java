package com.armaninyow.jukeboxgui.server;

import com.armaninyow.jukeboxgui.network.DiscActionPayload;
import com.armaninyow.jukeboxgui.network.DiscResultPayload;
import com.armaninyow.jukeboxgui.network.UploadPollPayload;
import com.armaninyow.jukeboxgui.network.UploadRequestPayload;
import com.armaninyow.jukeboxgui.network.UploadUrlPayload;
import com.armaninyow.jukeboxgui.screen.CustomDiscMenu;
import de.maxhenkel.audioplayer.api.AudioPlayerApi;
import de.maxhenkel.audioplayer.api.data.AudioData;
import de.maxhenkel.audioplayer.api.data.AudioFileMetadata;
import de.maxhenkel.audioplayer.webserver.WebServer;
import de.maxhenkel.audioplayer.webserver.WebServerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

import java.net.URI;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class AudioPlayerBridge {

    private static final int APPLY_COST = 10;
    private static final int RENAME_COST = 1;
    private static final long UPLOAD_TIMEOUT_MS = 15L * 60L * 1000L;
    private static final int MAX_NAME_LENGTH = 48;

    private AudioPlayerBridge() {
    }

    public static void init() {
        ServerPlayNetworking.registerGlobalReceiver(UploadRequestPayload.ID, (payload, context) ->
            requestUpload(context.player(), payload.pos(), payload.name()));

        ServerPlayNetworking.registerGlobalReceiver(UploadPollPayload.ID, (payload, context) ->
            pollUpload(context.player(), payload.pos()));

        ServerPlayNetworking.registerGlobalReceiver(DiscActionPayload.ID, (payload, context) ->
            handleAction(context.player(), payload.pos(), payload.action(), payload.name()));
    }

    private static CustomDiscMenu menuFor(ServerPlayer player, BlockPos pos) {
        if (!(player.containerMenu instanceof CustomDiscMenu menu)) {
            return null;
        }
        if (!menu.getPos().equals(pos)) {
            return null;
        }
        if (!(player.level().getBlockEntity(pos) instanceof JukeboxBlockEntity)) {
            return null;
        }
        if (player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 64.0D) {
            return null;
        }
        return menu;
    }

    private static void requestUpload(ServerPlayer player, BlockPos pos, String name) {
        CustomDiscMenu menu = menuFor(player, pos);
        if (menu == null) {
            result(player, pos, false, "Open a jukebox first.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        ItemStack disc = menu.getInput();
        if (disc.isEmpty() || !disc.has(DataComponents.JUKEBOX_PLAYABLE)) {
            result(player, pos, false, "Put a music disc in the slot.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        if (!menu.getOutput().isEmpty()) {
            result(player, pos, false, "Take the finished disc out first.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        String desiredName = cleanName(name);
        int cost = APPLY_COST + (needsRename(disc, desiredName) ? RENAME_COST : 0);
        if (player.experienceLevel < cost) {
            result(player, pos, false, "Need " + cost + " XP levels.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        WebServer server = WebServerEvents.getWebServer();
        if (server == null) {
            result(player, pos, false, "Upload server is not running.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        UUID token = server.getTokenManager().generateToken(player.getUUID());
        URI uri = WebServer.generateUploadUrl(token);
        if (uri == null) {
            result(player, pos, false, "Upload link is not configured.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        menu.setPending(new CustomDiscMenu.Pending(knownUploads(player), desiredName, System.currentTimeMillis()));
        ServerPlayNetworking.send(player, new UploadUrlPayload(uri.toString()));
    }

    private static void pollUpload(ServerPlayer player, BlockPos pos) {
        CustomDiscMenu menu = menuFor(player, pos);
        if (menu == null) {
            return;
        }
        CustomDiscMenu.Pending pending = menu.getPending();
        if (pending == null) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - pending.startedAt() > UPLOAD_TIMEOUT_MS) {
            menu.setPending(null);
            result(player, pos, false, "Upload timed out — try again.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        ItemStack disc = menu.getInput();
        if (disc.isEmpty() || !disc.has(DataComponents.JUKEBOX_PLAYABLE)) {
            menu.setPending(null);
            result(player, pos, false, "Put the disc back in the slot.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        if (!menu.getOutput().isEmpty()) {
            menu.setPending(null);
            result(player, pos, false, "Take the finished disc out first.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        AudioFileMetadata uploaded = newestNewUpload(player, pending);
        if (uploaded == null) {
            return;
        }

        int cost = APPLY_COST + (needsRename(disc, pending.name()) ? RENAME_COST : 0);
        if (player.experienceLevel < cost) {
            menu.setPending(null);
            result(player, pos, false, "Need " + cost + " XP levels.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        ItemStack updated = disc.copyWithCount(1);
        AudioPlayerApi.instance().createAudioData(uploaded).saveToItem(updated);
        applyName(updated, disc, pending.name());

        disc.shrink(1);
        menu.setInput(disc.isEmpty() ? ItemStack.EMPTY : disc);
        menu.setOutput(updated);
        player.giveExperienceLevels(-cost);
        menu.setPending(null);

        result(player, pos, true, "Custom disc ready — " + cost + " XP levels.", DiscResultPayload.SOUND_SUCCESS);
    }

    private static void handleAction(ServerPlayer player, BlockPos pos, DiscActionPayload.Action action, String name) {
        CustomDiscMenu menu = menuFor(player, pos);
        if (menu == null) {
            result(player, pos, false, "Open a jukebox first.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        if (action == DiscActionPayload.Action.CANCEL) {
            menu.setPending(null);
            result(player, pos, true, "Upload cancelled.", DiscResultPayload.SOUND_NONE);
            return;
        }
        if (!menu.getOutput().isEmpty()) {
            result(player, pos, false, "Take the finished disc out first.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        ItemStack disc = menu.getInput();
        if (disc.isEmpty() || !disc.has(DataComponents.JUKEBOX_PLAYABLE)) {
            result(player, pos, false, "Put a music disc in the slot.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        switch (action) {
            case RENAME -> rename(player, pos, menu, disc, name);
            case REVERT -> revert(player, pos, menu, disc);
        }
    }

    private static void rename(ServerPlayer player, BlockPos pos, CustomDiscMenu menu, ItemStack disc, String name) {
        if (!isCustom(disc)) {
            result(player, pos, false, "Only custom discs can be renamed.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        String desired = cleanName(name);
        if (desired.isEmpty()) {
            result(player, pos, false, "Enter a name.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        if (desired.equals(disc.getHoverName().getString())) {
            result(player, pos, false, "That is already the name.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        if (player.experienceLevel < RENAME_COST) {
            result(player, pos, false, "Need 1 XP level.", DiscResultPayload.SOUND_ERROR);
            return;
        }

        ItemStack updated = disc.copyWithCount(1);
        updated.set(DataComponents.CUSTOM_NAME,
            Component.literal(desired).withStyle(style -> style.withItalic(false)));

        disc.shrink(1);
        menu.setInput(disc.isEmpty() ? ItemStack.EMPTY : disc);
        menu.setOutput(updated);
        player.giveExperienceLevels(-RENAME_COST);

        result(player, pos, true, "Disc renamed — 1 XP level.", DiscResultPayload.SOUND_SUCCESS);
    }

    private static void revert(ServerPlayer player, BlockPos pos, CustomDiscMenu menu, ItemStack disc) {
        if (!isCustom(disc)) {
            result(player, pos, false, "This disc has no custom audio.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        MinecraftServer server = player.level().getServer();
        ItemStack updated = disc.copyWithCount(1);
        if (server == null || !AudioData.clear(server, updated)) {
            result(player, pos, false, "Could not restore the disc.", DiscResultPayload.SOUND_ERROR);
            return;
        }
        updated.remove(DataComponents.CUSTOM_NAME);

        disc.shrink(1);
        menu.setInput(disc.isEmpty() ? ItemStack.EMPTY : disc);
        menu.setOutput(updated);

        result(player, pos, true, "Original disc restored.", DiscResultPayload.SOUND_SUCCESS);
    }

    private static Set<UUID> knownUploads(ServerPlayer player) {
        Set<UUID> known = new HashSet<>();
        for (AudioFileMetadata metadata : AudioPlayerApi.instance().getAllMetadata()) {
            if (isOwner(metadata, player)) {
                known.add(metadata.getAudioId());
            }
        }
        return known;
    }

    private static AudioFileMetadata newestNewUpload(ServerPlayer player, CustomDiscMenu.Pending pending) {
        AudioFileMetadata found = null;
        for (AudioFileMetadata metadata : AudioPlayerApi.instance().getAllMetadata()) {
            if (!isOwner(metadata, player) || pending.isKnown(metadata.getAudioId())) {
                continue;
            }
            if (found == null || created(metadata) >= created(found)) {
                found = metadata;
            }
        }
        return found;
    }

    private static boolean isOwner(AudioFileMetadata metadata, ServerPlayer player) {
        return metadata.getOwner() != null && metadata.getOwner().getUUID().equals(player.getUUID());
    }

    private static long created(AudioFileMetadata metadata) {
        Long created = metadata.getCreated();
        return created == null ? 0L : created;
    }

    private static boolean isCustom(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().contains("audioplayer");
    }

    private static boolean needsRename(ItemStack disc, String desiredName) {
        return !desiredName.isEmpty() && !desiredName.equals(disc.getHoverName().getString());
    }

    private static void applyName(ItemStack stack, ItemStack original, String desiredName) {
        if (!needsRename(original, desiredName)) {
            return;
        }
        stack.set(DataComponents.CUSTOM_NAME,
            Component.literal(desiredName).withStyle(style -> style.withItalic(false)));
    }

    private static String cleanName(String name) {
        if (name == null) {
            return "";
        }
        String cleaned = name.replace("§", "")
            .replace('\n', ' ')
            .replace('\r', ' ')
            .strip();
        if (cleaned.length() > MAX_NAME_LENGTH) {
            cleaned = cleaned.substring(0, MAX_NAME_LENGTH);
        }
        return cleaned;
    }

    private static void result(ServerPlayer player, BlockPos pos, boolean ok, String message, int sound) {
        ServerPlayNetworking.send(player, new DiscResultPayload(pos, ok, message, sound));
    }
}
