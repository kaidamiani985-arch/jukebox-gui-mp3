package com.armaninyow.jukeboxgui.client;

import com.armaninyow.jukeboxgui.network.AudioApplyPayload;
import com.armaninyow.jukeboxgui.network.AudioEntry;
import com.armaninyow.jukeboxgui.network.AudioListPayload;
import com.armaninyow.jukeboxgui.network.AudioListRequestPayload;
import com.armaninyow.jukeboxgui.network.AudioUploadRequestPayload;
import com.armaninyow.jukeboxgui.screen.JukeboxScreenHandler;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

@Environment(EnvType.CLIENT)
public class AudioBrowserScreen extends Screen {

    private static final int PER_PAGE = 7;
    private static final int COST = 10;
    private static final int PANEL_WIDTH = 260;
    private static final int PANEL_HEIGHT = 300;

    private final JukeboxManagementScreen parent;
    private final JukeboxScreenHandler handler;
    private final BlockPos pos;
    private List<AudioEntry> entries = new ArrayList<>();
    private int xpLevel;
    private String message = "";
    private String selected;
    private int page;
    private boolean requested;

    public AudioBrowserScreen(JukeboxManagementScreen parent, JukeboxScreenHandler handler, BlockPos pos) {
        super(Component.literal("Custom Disc"));
        this.parent = parent;
        this.handler = handler;
        this.pos = pos;
    }

    @Override
    public void added() {
        super.added();
        if (!requested) {
            requested = true;
            requestList();
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - PANEL_WIDTH) / 2;
        int top = Math.max(10, (height - PANEL_HEIGHT) / 2);
        int innerLeft = left + 14;
        int innerWidth = PANEL_WIDTH - 28;

        addRenderableWidget(Button.builder(Component.literal("Upload MP3"), b -> sendUpload())
            .bounds(innerLeft, top + 54, innerWidth, 20).build());

        int start = page * PER_PAGE;
        int end = Math.min(entries.size(), start + PER_PAGE);
        for (int index = start; index < end; index++) {
            AudioEntry entry = entries.get(index);
            String label = (entry.id().equals(selected) ? "▶ " : "") + truncate(entry.title(), 32);
            int y = top + 80 + (index - start) * 20;
            Button button = Button.builder(Component.literal(label), b -> {
                    selected = entry.id();
                    rebuildWidgets();
                })
                .bounds(innerLeft, y, innerWidth, 18)
                .build();
            addRenderableWidget(button);
        }

        int maxPage = Math.max(0, (entries.size() - 1) / PER_PAGE);
        Button refresh = Button.builder(Component.literal("Refresh"), b -> requestList())
            .bounds(innerLeft, top + 226, 74, 20).build();
        Button prev = Button.builder(Component.literal("‹"), b -> {
                page = Math.max(0, page - 1);
                rebuildWidgets();
            })
            .bounds(innerLeft + 80, top + 226, 28, 20).build();
        prev.active = page > 0;
        Button next = Button.builder(Component.literal("›"), b -> {
                page = Math.min(maxPage, page + 1);
                rebuildWidgets();
            })
            .bounds(innerLeft + 112, top + 226, 28, 20).build();
        next.active = page < maxPage;
        Button close = Button.builder(Component.literal("Close"), b -> onClose())
            .bounds(innerLeft + innerWidth - 64, top + 226, 64, 20).build();
        addRenderableWidget(refresh);
        addRenderableWidget(prev);
        addRenderableWidget(next);
        addRenderableWidget(close);

        Button apply = Button.builder(
                Component.literal(selected == null ? "Apply" : "Apply — 10 levels"),
                b -> sendApply())
            .bounds(innerLeft, top + 250, innerWidth, 20)
            .build();
        apply.active = selected != null && xpLevel >= COST && !handler.slots.get(0).getItem().isEmpty();
        addRenderableWidget(apply);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xC0101114);
        int left = (width - PANEL_WIDTH) / 2;
        int top = Math.max(10, (height - PANEL_HEIGHT) / 2);
        graphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, 0xF014181B);
        graphics.outline(left, top, PANEL_WIDTH, PANEL_HEIGHT, 0xFF3C4A4E);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        int left = (width - PANEL_WIDTH) / 2;
        int top = Math.max(10, (height - PANEL_HEIGHT) / 2);
        int textLeft = left + 14;
        graphics.text(font, "Custom Disc", textLeft, top + 10, 0xFFE8EEF0);
        graphics.text(font, "XP " + xpLevel + "  ·  Cost " + COST, textLeft, top + 24, 0xFF8FA3A0);
        ItemStack disc = handler.slots.get(0).getItem();
        String discName = disc.isEmpty() ? "No disc" : truncate(disc.getHoverName().getString(), 34);
        graphics.text(font, discName, textLeft, top + 38, 0xFFB8C8C4);
        if (!message.isBlank()) {
            graphics.text(font, truncate(message, 42), textLeft, top + 276, 0xFFE2B45F);
        }
    }

    public void update(AudioListPayload payload) {
        entries = payload.entries();
        xpLevel = payload.xpLevel();
        message = payload.message();
        if (entries.isEmpty()) {
            selected = null;
            page = 0;
        } else {
            boolean found = selected != null && entries.stream().anyMatch(entry -> entry.id().equals(selected));
            if (!found) selected = entries.get(0).id();
            int maxPage = Math.max(0, (entries.size() - 1) / PER_PAGE);
            page = Math.min(page, maxPage);
        }
        rebuildWidgets();
    }

    private void requestList() {
        ClientPlayNetworking.send(new AudioListRequestPayload(pos));
    }

    private void sendApply() {
        if (selected != null) {
            ClientPlayNetworking.send(new AudioApplyPayload(pos, selected));
        }
    }

    private void sendUpload() {
        ClientPlayNetworking.send(new AudioUploadRequestPayload(pos));
    }

    private static String truncate(String value, int length) {
        if (value == null) return "";
        return value.length() <= length ? value : value.substring(0, Math.max(0, length - 1)) + "…";
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreenAndShow(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
