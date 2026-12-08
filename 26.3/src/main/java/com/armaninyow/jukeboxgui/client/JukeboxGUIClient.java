package com.armaninyow.jukeboxgui.client;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import com.armaninyow.jukeboxgui.network.ClientVersionPayload;
import com.armaninyow.jukeboxgui.network.DiscResultPayload;
import com.armaninyow.jukeboxgui.network.JukeboxGuiPacket;
import com.armaninyow.jukeboxgui.network.OpenPlaylistPayload;
import com.armaninyow.jukeboxgui.network.PlaylistStatePayload;
import com.armaninyow.jukeboxgui.network.UploadUrlPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

@Environment(EnvType.CLIENT)
public class JukeboxGUIClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        MenuScreens.register(JukeboxGUI.CUSTOM_DISC_MENU, CustomDiscScreen::new);

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            JukeboxManagementScreen.clearPersistentData();
            if (ClientPlayNetworking.canSend(ClientVersionPayload.ID)) {
                ClientPlayNetworking.send(new ClientVersionPayload(JukeboxGUI.PROTOCOL_VERSION));
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(JukeboxGuiPacket.Payload.ID, (payload, context) -> {
            context.client().execute(() -> {
                Minecraft client = context.client();

                BlockPos pos = payload.pos();
                ItemStack incoming = payload.discStack().orElse(ItemStack.EMPTY);
                if (JukeboxManagementScreen.pausedPositions.contains(pos)) {
                    if (incoming.isEmpty()) {
                        JukeboxManagementScreen.pausedPositions.remove(pos);
                        JukeboxManagementScreen.pausedElapsedMap.remove(pos);
                    }
                }
                if (incoming.isEmpty()) {
                    JukeboxManagementScreen.clientPlayedPositions.remove(pos);
                }

                if (client.gui.screen() instanceof JukeboxManagementScreen screen
                    && screen.getPos().equals(pos)) {
                    screen.updateData(payload);
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(UploadUrlPayload.ID, (payload, context) -> {
            context.client().execute(() -> {
                if (context.client().gui.screen() instanceof CustomDiscScreen screen) {
                    screen.onUploadUrl(payload.url());
                } else if (context.client().gui.screen() instanceof PlaylistScreen screen) {
                    screen.onUploadUrl(payload.url());
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(OpenPlaylistPayload.ID, (payload, context) -> {
            context.client().execute(() -> {
                context.client().setScreenAndShow(new PlaylistScreen(payload.pos()));
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(PlaylistStatePayload.ID, (payload, context) -> {
            context.client().execute(() -> {
                if (context.client().gui.screen() instanceof PlaylistScreen screen
                    && screen.getPos().equals(payload.pos())) {
                    screen.updateState(payload);
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(DiscResultPayload.ID, (payload, context) -> {
            context.client().execute(() -> {
                if (context.client().gui.screen() instanceof CustomDiscScreen screen
                    && screen.getPos().equals(payload.pos())) {
                    screen.onResult(payload);
                }
            });
        });
    }
}
