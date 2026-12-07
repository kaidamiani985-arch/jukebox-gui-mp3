package com.armaninyow.jukeboxgui.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.network.chat.contents.TranslatableContents;

@Environment(EnvType.CLIENT)
public class ChatFilterClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            if (overlay) {
                return true;
            }
            if (message.getContents() instanceof TranslatableContents contents
                && "audioplayer.import_successful".equals(contents.getKey())) {
                return false;
            }
            return !message.getString().startsWith("Successfully imported audio");
        });
    }
}
