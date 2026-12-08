package com.armaninyow.jukeboxgui;

import com.armaninyow.jukeboxgui.network.ClientVersionPayload;
import com.armaninyow.jukeboxgui.network.DiscActionPayload;
import com.armaninyow.jukeboxgui.network.DiscResultPayload;
import com.armaninyow.jukeboxgui.network.JukeboxGuiActionPacket;
import com.armaninyow.jukeboxgui.network.JukeboxGuiPacket;
import com.armaninyow.jukeboxgui.network.JukeboxGuiPausePacket;
import com.armaninyow.jukeboxgui.network.JukeboxGuiRefreshPacket;
import com.armaninyow.jukeboxgui.network.OpenPlaylistPayload;
import com.armaninyow.jukeboxgui.network.PlaylistActionPayload;
import com.armaninyow.jukeboxgui.network.PlaylistRefreshPayload;
import com.armaninyow.jukeboxgui.network.PlaylistStatePayload;
import com.armaninyow.jukeboxgui.network.PlaylistUploadPollPayload;
import com.armaninyow.jukeboxgui.network.PlaylistUploadRequestPayload;
import com.armaninyow.jukeboxgui.network.UploadPollPayload;
import com.armaninyow.jukeboxgui.network.UploadRequestPayload;
import com.armaninyow.jukeboxgui.network.UploadUrlPayload;
import com.armaninyow.jukeboxgui.playlist.PlaylistManager;
import com.armaninyow.jukeboxgui.screen.CustomDiscMenu;
import com.armaninyow.jukeboxgui.screen.JukeboxScreenHandler;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

public class JukeboxGUI implements ModInitializer {
    public static final String MOD_ID = "jukeboxgui";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final int PROTOCOL_VERSION = 3;
    private static final String UPDATE_URL = "https://github.com/kaidamiani985-arch/jukebox-gui-mp3/releases/latest";
    private static final String VOICE_CHAT_URL = "https://modrinth.com/plugin/simple-voice-chat/version/fabric-2.6.27+26.3";
    private static final String FABRIC_API_URL = "https://modrinth.com/mod/fabric-api/version/0.167.0+26.3";
    private static final int COMPATIBILITY_DELAY_TICKS = 40;
    private static final long NOTICE_INTERVAL_MS = 5L * 60L * 1000L;
    private static final Map<UUID, Integer> COMPATIBILITY_CHECKS = new HashMap<>();
    private static final Map<UUID, Integer> CLIENT_VERSIONS = new HashMap<>();
    private static final Map<UUID, Long> NOTICE_TIMERS = new HashMap<>();

    public static boolean hasJukeboxUi(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, UploadUrlPayload.ID);
    }

    public static boolean canUsePlaylistUi(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, PlaylistStatePayload.ID);
    }

    private static boolean isOutdatedClient(ServerPlayer player) {
        Integer version = CLIENT_VERSIONS.get(player.getUUID());
        if (version != null) {
            return version < PROTOCOL_VERSION;
        }
        // Legacy Jukebox GUI clients do not send the version handshake.
        return hasJukeboxUi(player);
    }

    private static Component downloadLink(String label, String url) {
        return Component.literal(label).withStyle(style -> style
            .withColor(ChatFormatting.GREEN)
            .withUnderlined(true)
            .withClickEvent(new ClickEvent.OpenUrl(URI.create(url))));
    }

    private static boolean needsClientInstall(ServerPlayer player) {
        return !CLIENT_VERSIONS.containsKey(player.getUUID()) && !hasJukeboxUi(player);
    }

    private static void disconnectMissingClient(ServerPlayer player) {
        Component message = Component.literal("Jukebox GUI MP3 is required to join this server.\n\nDownload it here: ")
            .append(downloadLink("GitHub Releases", UPDATE_URL))
            .append(Component.literal("\n" + UPDATE_URL))
            .append(Component.literal("\n\nRequired client dependencies:"))
            .append(Component.literal("\n"))
            .append(downloadLink("Simple Voice Chat 2.6.27+26.3", VOICE_CHAT_URL))
            .append(Component.literal("\n"))
            .append(downloadLink("Fabric API 0.167.0+26.3", FABRIC_API_URL))
            .append(Component.literal("\n\nAudioPlayer is installed on the server; you do not need it on your client."));
        player.connection.disconnect(message);
    }

    private static void sendOutdatedClientNotice(ServerPlayer player) {
        URI uri = URI.create(UPDATE_URL);
        Component link = Component.literal("Download update").withStyle(style -> style
            .withColor(ChatFormatting.GREEN)
            .withUnderlined(true)
            .withClickEvent(new ClickEvent.OpenUrl(uri)));
        Component message = Component.literal("Your Jukebox GUI MP3 is outdated. Update here: ")
            .append(link)
            .append(Component.literal(" — " + UPDATE_URL))
            .append(Component.literal("\nRequired client mods: "))
            .append(downloadLink("Simple Voice Chat", VOICE_CHAT_URL))
            .append(Component.literal(" · "))
            .append(downloadLink("Fabric API", FABRIC_API_URL));
        player.sendSystemMessage(message);
    }

    public static ExtendedMenuType<JukeboxScreenHandler, BlockPos> JUKEBOX_SCREEN_HANDLER;
    public static ExtendedMenuType<CustomDiscMenu, BlockPos> CUSTOM_DISC_MENU;

    @Override
    public void onInitialize() {
        JUKEBOX_SCREEN_HANDLER = Registry.register(
            BuiltInRegistries.MENU,
            Identifier.fromNamespaceAndPath(MOD_ID, "jukebox"),
            new ExtendedMenuType<>(
                (syncId, playerInv, pos) -> new JukeboxScreenHandler(syncId, playerInv, pos),
                BlockPos.STREAM_CODEC
            )
        );

        CUSTOM_DISC_MENU = Registry.register(
            BuiltInRegistries.MENU,
            Identifier.fromNamespaceAndPath(MOD_ID, "custom_disc"),
            new ExtendedMenuType<>(
                (syncId, playerInv, pos) -> new CustomDiscMenu(syncId, playerInv, pos),
                BlockPos.STREAM_CODEC
            )
        );

        JukeboxGuiPacket.registerServerPackets();

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (player != null) {
                COMPATIBILITY_CHECKS.put(player.getUUID(), COMPATIBILITY_DELAY_TICKS);
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (COMPATIBILITY_CHECKS.isEmpty()) return;
            Iterator<Map.Entry<UUID, Integer>> iterator = COMPATIBILITY_CHECKS.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<UUID, Integer> entry = iterator.next();
                int remaining = entry.getValue() - 1;
                if (remaining > 0) {
                    entry.setValue(remaining);
                    continue;
                }
                iterator.remove();
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player == null) continue;
                boolean jukeboxUi = hasJukeboxUi(player);
                boolean playlistUi = canUsePlaylistUi(player);
                Integer protocol = CLIENT_VERSIONS.get(player.getUUID());
                LOGGER.info("Client compatibility for {}: jukeboxUi={}, playlistUi={}, protocol={}",
                    player.getName().getString(), jukeboxUi, playlistUi, protocol);
                if (isOutdatedClient(player)) {
                    sendOutdatedClientNotice(player);
                    NOTICE_TIMERS.put(player.getUUID(), System.currentTimeMillis() + NOTICE_INTERVAL_MS);
                } else if (needsClientInstall(player)) {
                    disconnectMissingClient(player);
                } else {
                    NOTICE_TIMERS.remove(player.getUUID());
                }
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (NOTICE_TIMERS.isEmpty()) return;
            long now = System.currentTimeMillis();
            Iterator<Map.Entry<UUID, Long>> iterator = NOTICE_TIMERS.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<UUID, Long> entry = iterator.next();
                if (now < entry.getValue()) continue;
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player == null) {
                    iterator.remove();
                    continue;
                }
                if (isOutdatedClient(player)) {
                    sendOutdatedClientNotice(player);
                    entry.setValue(now + NOTICE_INTERVAL_MS);
                } else if (needsClientInstall(player)) {
                    disconnectMissingClient(player);
                    iterator.remove();
                } else {
                    iterator.remove();
                }
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (player != null) {
                COMPATIBILITY_CHECKS.remove(player.getUUID());
                CLIENT_VERSIONS.remove(player.getUUID());
                NOTICE_TIMERS.remove(player.getUUID());
                if (player.containerMenu instanceof CustomDiscMenu menu) {
                    menu.returnItems(player, true);
                }
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player.containerMenu instanceof CustomDiscMenu menu) {
                    menu.returnItems(player, false);
                }
            }
        });

        PayloadTypeRegistry.serverboundPlay().register(JukeboxGuiRefreshPacket.ID, JukeboxGuiRefreshPacket.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(JukeboxGuiActionPacket.ID, JukeboxGuiActionPacket.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(JukeboxGuiPausePacket.ID, JukeboxGuiPausePacket.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(UploadRequestPayload.ID, UploadRequestPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(UploadPollPayload.ID, UploadPollPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(DiscActionPayload.ID, DiscActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PlaylistActionPayload.ID, PlaylistActionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PlaylistRefreshPayload.ID, PlaylistRefreshPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PlaylistUploadRequestPayload.ID, PlaylistUploadRequestPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PlaylistUploadPollPayload.ID, PlaylistUploadPollPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ClientVersionPayload.ID, ClientVersionPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(UploadUrlPayload.ID, UploadUrlPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DiscResultPayload.ID, DiscResultPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenPlaylistPayload.ID, OpenPlaylistPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PlaylistStatePayload.ID, PlaylistStatePayload.CODEC);

        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER
            && FabricLoader.getInstance().isModLoaded("audioplayer")) {
            try {
                Class.forName("com.armaninyow.jukeboxgui.server.AudioPlayerBridge")
                    .getMethod("init")
                    .invoke(null);
            } catch (ReflectiveOperationException exc) {
                LOGGER.error("Could not initialize the AudioPlayer bridge", exc);
            }
        }

        ServerPlayNetworking.registerGlobalReceiver(ClientVersionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            CLIENT_VERSIONS.put(player.getUUID(), payload.version());
            COMPATIBILITY_CHECKS.put(player.getUUID(), 1);
        });

        ServerPlayNetworking.registerGlobalReceiver(JukeboxGuiPausePacket.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            BlockPos pos = payload.pos();
            ServerLevel world = (ServerLevel) player.level();
            if (!(world.getBlockEntity(pos) instanceof JukeboxBlockEntity jukebox)) return;

            com.armaninyow.jukeboxgui.IJukeboxSongPlayer mixinPlayer =
                (com.armaninyow.jukeboxgui.IJukeboxSongPlayer) jukebox.getSongPlayer();

            if (payload.pausing()) {
                mixinPlayer.jukeboxgui$setPaused(true);
            } else {
                mixinPlayer.jukeboxgui$setPaused(false);
            }
            JukeboxGuiPacket.sendToClient(player, jukebox, pos);
        });

        ServerPlayNetworking.registerGlobalReceiver(JukeboxGuiRefreshPacket.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            BlockPos pos = payload.pos();
            ServerLevel world = (ServerLevel) player.level();
            if (!(world.getBlockEntity(pos) instanceof JukeboxBlockEntity jukebox)) return;
            JukeboxGuiPacket.sendToClient(player, jukebox, pos);
        });

        ServerPlayNetworking.registerGlobalReceiver(JukeboxGuiActionPacket.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            BlockPos pos = payload.pos();
            ServerLevel world = (ServerLevel) player.level();
            if (!(world.getBlockState(pos).getBlock() instanceof JukeboxBlock)) return;
            if (!(world.getBlockEntity(pos) instanceof JukeboxBlockEntity jukebox)) return;

            switch (payload.action()) {
                case RESTART_DISC -> {
                    ItemStack disc = jukebox.getTheItem();
                    if (!disc.isEmpty()) {
                        ((com.armaninyow.jukeboxgui.IJukeboxSongPlayer) jukebox.getSongPlayer()).jukeboxgui$setPaused(false);
                        PlaylistManager.stopAudio(jukebox);
                        jukebox.getSongPlayer().stop(world, world.getBlockState(pos));
                        jukebox.setTheItem(disc);
                        JukeboxGuiPacket.sendToClient(player, jukebox, pos);
                    }
                }
                case TOGGLE_PLAY -> {
                    if (!jukebox.getTheItem().isEmpty()) {
                        if (jukebox.getSongPlayer().isPlaying()) {
                            ((com.armaninyow.jukeboxgui.IJukeboxSongPlayer) jukebox.getSongPlayer()).jukeboxgui$setPaused(false);
                            PlaylistManager.stopAudio(jukebox);
                            PlaylistManager.clearSession(pos);
                            jukebox.getSongPlayer().stop(world, world.getBlockState(pos));
                        } else {
                            ItemStack disc = jukebox.getTheItem();
                            jukebox.setTheItem(disc);
                        }
                        JukeboxGuiPacket.sendToClient(player, jukebox, pos);
                    }
                }
                case EJECT_DISC -> {
                    ItemStack disc = jukebox.getTheItem().copy();
                    if (!disc.isEmpty()) {
                        ((com.armaninyow.jukeboxgui.IJukeboxSongPlayer) jukebox.getSongPlayer()).jukeboxgui$setPaused(false);
                        jukebox.setTheItem(ItemStack.EMPTY);
                        if (!player.getInventory().add(disc)) {
                            player.drop(disc, false, Prediction.PREDICTED);
                        }
                        JukeboxGuiPacket.sendToClient(player, jukebox, pos);
                    }
                }
                case INSERT_DISC -> {
                    ItemStack cursorItem = player.containerMenu.getCarried();
                    if (!cursorItem.isEmpty()
                        && cursorItem.has(DataComponents.JUKEBOX_PLAYABLE)
                        && jukebox.getTheItem().isEmpty()) {
                        ItemStack toInsert = cursorItem.copyWithCount(1);
                        cursorItem.shrink(1);
                        jukebox.setTheItem(toInsert);
                        JukeboxGuiPacket.sendToClient(player, jukebox, pos);
                    }
                }
            }
        });

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (!player.isShiftKeyDown()) return InteractionResult.PASS;

            BlockPos pos = hitResult.getBlockPos();
            if (!(world.getBlockState(pos).getBlock() instanceof JukeboxBlock)) return InteractionResult.PASS;

            if (world.isClientSide()) return InteractionResult.SUCCESS;
            if (!(world.getBlockEntity(pos) instanceof JukeboxBlockEntity)) return InteractionResult.PASS;

            if (player instanceof ServerPlayer serverPlayer) {
                JukeboxBlockEntity jukebox = (JukeboxBlockEntity) world.getBlockEntity(pos);
                boolean hasDisc = jukebox != null && !jukebox.getTheItem().isEmpty();
                if (hasDisc) {
                    if (!canUsePlaylistUi(serverPlayer)) {
                        return InteractionResult.PASS;
                    }
                    ServerPlayNetworking.send(serverPlayer, new OpenPlaylistPayload(pos));
                    return InteractionResult.SUCCESS;
                }
                if (!hasJukeboxUi(serverPlayer)) {
                    return InteractionResult.PASS;
                }

                serverPlayer.openMenu(new ExtendedMenuProvider<BlockPos>() {
                    @Override
                    public AbstractContainerMenu createMenu(int syncId, Inventory playerInv, Player p) {
                        return new CustomDiscMenu(syncId, playerInv, pos);
                    }
                    @Override
                    public Component getDisplayName() {
                        return Component.translatable("container.jukebox");
                    }
                    @Override
                    public BlockPos getScreenOpeningData(ServerPlayer p) {
                        return pos;
                    }
                });
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
    }
}