package com.armaninyow.jukeboxgui.client;

import com.armaninyow.jukeboxgui.network.DiscActionPayload;
import com.armaninyow.jukeboxgui.network.DiscResultPayload;
import com.armaninyow.jukeboxgui.network.UploadPollPayload;
import com.armaninyow.jukeboxgui.network.UploadRequestPayload;
import com.armaninyow.jukeboxgui.screen.CustomDiscMenu;
import com.mojang.blaze3d.Blaze3D;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.net.URI;

@Environment(EnvType.CLIENT)
public class CustomDiscScreen extends AbstractContainerScreen<CustomDiscMenu> {

    private static final int WIDTH = 176;
    private static final int HEIGHT = 206;
    private static final int APPLY_COST = 2;
    private static final int RENAME_COST = 1;
    private static final int ARROW_X = 77;
    private static final int ARROW_Y = 21;
    private static final int POLL_INTERVAL_TICKS = 20;
    private static final long URL_TIMEOUT_MS = 10_000L;
    private static final long WAIT_TIMEOUT_MS = 16L * 60L * 1000L;

    private static final Identifier ARROW_TEXTURE =
        Identifier.fromNamespaceAndPath("minecraft", "textures/gui/container/crafting_table.png");

    private EditBox nameField;
    private Button uploadButton;
    private Button renameButton;
    private Button revertButton;

    private ItemStack lastDisc = ItemStack.EMPTY;
    private boolean waiting;
    private boolean urlReceived;
    private long waitingSince;
    private int pollTimer;

    public CustomDiscScreen(CustomDiscMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, WIDTH, HEIGHT);
        this.titleLabelX = -1000;
        this.titleLabelY = -1000;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = 116;
    }

    public BlockPos getPos() {
        return this.menu.getPos();
    }

    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;

        this.nameField = new EditBox(this.font, x + 8, y + 44, 160, 18, Component.literal("Disc name"));
        this.nameField.setMaxLength(48);
        this.nameField.setHint(Component.empty());
        this.nameField.setCentered(true);
        this.nameField.setValue(this.menu.getInput().isEmpty() ? "" : this.menu.getInput().getHoverName().getString());
        this.addRenderableWidget(this.nameField);

        this.uploadButton = Button.builder(Component.literal("Upload MP3"), button -> requestUpload())
            .bounds(x + 8, y + 68, 160, 20)
            .build();
        this.renameButton = Button.builder(Component.literal("Rename — 1"),
                button -> sendAction(DiscActionPayload.Action.RENAME))
            .bounds(x + 8, y + 92, 78, 20)
            .build();
        this.revertButton = Button.builder(Component.literal("Revert — Free"),
                button -> sendAction(DiscActionPayload.Action.REVERT))
            .bounds(x + 90, y + 92, 78, 20)
            .build();

        this.addRenderableWidget(this.uploadButton);
        this.addRenderableWidget(this.renameButton);
        this.addRenderableWidget(this.revertButton);

        this.lastDisc = this.menu.getInput().copy();
        if (!this.menu.getInput().isEmpty()) {
            this.setInitialFocus(this.nameField);
        }
        updateButtons();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.nameField != null && this.nameField.isFocused() && !event.isEscape()) {
            this.nameField.keyPressed(event);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        syncNameField();
        updateButtons();

        if (!waiting) {
            return;
        }

        long now = System.currentTimeMillis();
        if (!urlReceived && now - waitingSince > URL_TIMEOUT_MS) {
            waiting = false;
            showMessage("Upload did not start — try again.", ChatFormatting.RED);
            return;
        }
        if (now - waitingSince > WAIT_TIMEOUT_MS) {
            waiting = false;
            return;
        }

        if (++pollTimer >= POLL_INTERVAL_TICKS) {
            pollTimer = 0;
            ClientPlayNetworking.send(new UploadPollPayload(this.menu.getPos()));
        }
    }

    private void syncNameField() {
        ItemStack disc = this.menu.getInput();
        if (ItemStack.matches(disc, lastDisc)) {
            return;
        }
        lastDisc = disc.copy();
        String name = disc.isEmpty() ? "" : disc.getHoverName().getString();
        this.nameField.setValue(name);
        this.nameField.setCursorPosition(name.length());
    }

    private void updateButtons() {
        ItemStack disc = this.menu.getInput();
        ItemStack output = this.menu.getOutput();
        boolean hasDisc = !disc.isEmpty();
        boolean custom = isCustom(disc);
        boolean outputEmpty = output.isEmpty();
        boolean nameChanged = hasDisc
            && !this.nameField.getValue().strip().isEmpty()
            && !this.nameField.getValue().strip().equals(disc.getHoverName().getString());
        int xpLevel = this.minecraft == null || this.minecraft.player == null
            ? 0
            : this.minecraft.player.experienceLevel;
        int cost = APPLY_COST + (nameChanged ? RENAME_COST : 0);

        if (waiting) {
            this.uploadButton.active = true;
            this.uploadButton.setMessage(Component.literal("Cancel upload"));
        } else {
            this.uploadButton.active = hasDisc && outputEmpty && xpLevel >= cost;
            this.uploadButton.setMessage(Component.literal("Upload MP3 — 2/song"));
        }
        this.renameButton.active = custom && outputEmpty && !waiting && nameChanged && xpLevel >= RENAME_COST;
        this.revertButton.active = custom && outputEmpty && !waiting;
        this.nameField.setEditable(hasDisc && !waiting);
    }

    private static boolean isCustom(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().contains("audioplayer");
    }

    private void requestUpload() {
        if (waiting) {
            waiting = false;
            urlReceived = false;
            ClientPlayNetworking.send(new DiscActionPayload(
                this.menu.getPos(), DiscActionPayload.Action.CANCEL, ""));
            showMessage("Upload cancelled.", ChatFormatting.GRAY);
            return;
        }
        waiting = true;
        urlReceived = false;
        waitingSince = System.currentTimeMillis();
        pollTimer = 0;
        ClientPlayNetworking.send(new UploadRequestPayload(this.menu.getPos(), this.nameField.getValue()));
    }

    private void sendAction(DiscActionPayload.Action action) {
        ClientPlayNetworking.send(new DiscActionPayload(this.menu.getPos(), action, this.nameField.getValue()));
    }

    public void onUploadUrl(String url) {
        if (!waiting) {
            return;
        }
        try {
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                waiting = false;
                showMessage("Upload link is not secure.", ChatFormatting.RED);
                return;
            }
            urlReceived = true;
            Blaze3D.openUri(uri);
        } catch (IllegalArgumentException exception) {
            waiting = false;
            showMessage("Upload link is invalid.", ChatFormatting.RED);
        }
    }

    public void onResult(DiscResultPayload payload) {
        waiting = false;
        urlReceived = false;

        if (this.minecraft != null && this.minecraft.player != null) {
            if (payload.sound() == DiscResultPayload.SOUND_SUCCESS) {
                this.minecraft.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 1.0F, 1.2F);
            } else if (payload.sound() == DiscResultPayload.SOUND_ERROR) {
                this.minecraft.player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 1.0F, 0.8F);
            }
        }
        showMessage(payload.message(), payload.ok() ? ChatFormatting.GREEN : ChatFormatting.RED);
        updateButtons();
    }

    private void showMessage(String message, ChatFormatting color) {
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.sendOverlayMessage(Component.literal(message).withStyle(color));
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        if (this.nameField != null && this.nameField.getValue().isEmpty() && !this.nameField.isFocused()) {
            String hint = "Disc name";
            graphics.centeredText(this.font, hint,
                this.nameField.getX() + this.nameField.getWidth() / 2,
                this.nameField.getY() + (this.nameField.getHeight() - 8) / 2,
                0xFF808080);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);

        int x = this.leftPos;
        int y = this.topPos;

        graphics.fill(x, y, x + WIDTH, y + HEIGHT, 0xFFC6C6C6);
        graphics.fill(x, y, x + WIDTH - 1, y + 1, 0xFFFFFFFF);
        graphics.fill(x, y, x + 1, y + HEIGHT - 1, 0xFFFFFFFF);
        graphics.fill(x + 1, y + HEIGHT - 1, x + WIDTH, y + HEIGHT, 0xFF555555);
        graphics.fill(x + WIDTH - 1, y + 1, x + WIDTH, y + HEIGHT, 0xFF555555);

        for (Slot slot : this.menu.slots) {
            drawSlot(graphics, x + slot.x - 1, y + slot.y - 1);
        }

        graphics.blit(RenderPipelines.GUI_TEXTURED, ARROW_TEXTURE,
            x + ARROW_X, y + ARROW_Y, 90.0F, 35.0F, 22, 15, 256, 256);
    }

    private static void drawSlot(GuiGraphicsExtractor graphics, int x, int y) {
        graphics.fill(x, y, x + 18, y + 18, 0xFF8B8B8B);
        graphics.fill(x, y, x + 18, y + 1, 0xFF373737);
        graphics.fill(x, y, x + 1, y + 18, 0xFF373737);
        graphics.fill(x, y + 17, x + 18, y + 18, 0xFFFFFFFF);
        graphics.fill(x + 17, y, x + 18, y + 18, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
