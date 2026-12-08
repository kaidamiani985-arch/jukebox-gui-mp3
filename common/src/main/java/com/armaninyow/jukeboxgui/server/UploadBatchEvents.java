package com.armaninyow.jukeboxgui.server;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.server.level.ServerPlayer;

/**
 * Bridge for the upload page's batch start/done signals.
 *
 * Only one of the two upload flows can own a player's session at a time, so
 * both are notified and each safely ignores the event when it has no session.
 */
public final class UploadBatchEvents {

    private UploadBatchEvents() {
    }

    public static void start(ServerPlayer player) {
        boolean menuUpload = AudioPlayerBridge.hasPending(player);
        JukeboxGUI.LOGGER.info("Upload batch start for {} (menu={})",
            player.getName().getString(), menuUpload);
        if (menuUpload) {
            AudioPlayerBridge.onUploadBatchStart(player);
        } else {
            PlaylistServer.onUploadBatchStart(player);
        }
    }

    public static void done(ServerPlayer player) {
        done(player, -1);
    }

    public static void done(ServerPlayer player, int expected) {
        boolean menuUpload = AudioPlayerBridge.hasPending(player);
        JukeboxGUI.LOGGER.info("Upload batch done for {} (menu={}, expected={})",
            player.getName().getString(), menuUpload, expected);
        if (menuUpload) {
            AudioPlayerBridge.onUploadBatchDone(player, expected);
        } else {
            PlaylistServer.onUploadBatchDone(player, expected);
        }
    }
}
