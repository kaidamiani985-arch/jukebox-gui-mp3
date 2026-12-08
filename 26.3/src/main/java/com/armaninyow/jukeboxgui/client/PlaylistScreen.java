package com.armaninyow.jukeboxgui.client;

import com.armaninyow.jukeboxgui.network.PlaylistActionPayload;
import com.armaninyow.jukeboxgui.network.PlaylistRefreshPayload;
import com.armaninyow.jukeboxgui.network.PlaylistStatePayload;
import com.armaninyow.jukeboxgui.playlist.Playlist;
import com.mojang.blaze3d.Blaze3D;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.JukeboxBlock;

import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Environment(EnvType.CLIENT)
public class PlaylistScreen extends Screen {

    private static final int WIDTH = 284;
    private static final int HEIGHT = 210;
    private static final int ROW_HEIGHT = 14;
    private static final int LIST_TOP = 78;
    private static final int LIST_BOTTOM = 198;
    private static final int REFRESH_TICKS = 10;

    private final BlockPos pos;
    private PlaylistStatePayload state;
    private int scrollOffset;
    private int refreshTicks;
    private long stateAt;
    private int lastSongCount = -1;
    private int lastCurrentIndex = -1;
    private int optimisticIndex = -1;
    private long optimisticAt;
    private String songSignature = "";

    private int left;
    private int top;
    private Button playButton;
    private Button previousButton;
    private Button nextButton;
    private Button shuffleButton;
    private Button loopButton;

    public PlaylistScreen(BlockPos pos) {
        super(Component.literal("Jukebox Playlist"));
        this.pos = pos;
    }

    public BlockPos getPos() {
        return pos;
    }

    private List<Playlist.Entry> songs() {
        return state == null ? List.of() : state.songs();
    }

    private Optional<ItemStack> disc() {
        return state == null ? Optional.empty() : state.disc();
    }

    private String discName() {
        return disc().map(stack -> stack.getHoverName().getString()).orElse("");
    }

    @Override
    protected void init() {
        super.init();
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;

        playButton = button(left + 10, top + 50, 56, 20, "Play",
            button -> send(PlaylistActionPayload.Action.PLAY_PAUSE));
        previousButton = button(left + 70, top + 50, 26, 20, "<", button -> skip(-1));
        nextButton = button(left + 100, top + 50, 26, 20, ">", button -> skip(1));
        shuffleButton = button(left + 130, top + 50, 70, 20, "Shuffle: Off",
            button -> send(PlaylistActionPayload.Action.SHUFFLE));
        loopButton = button(left + 204, top + 50, 70, 20, "Loop: Off",
            button -> send(PlaylistActionPayload.Action.LOOP));

        updateButtons();
        requestRefresh();
    }

    private Button button(int x, int y, int width, int height, String label, Button.OnPress press) {
        Button button = Button.builder(Component.literal(label), press)
            .bounds(x, y, width, height)
            .build();
        addRenderableWidget(button);
        return button;
    }

    private void requestRefresh() {
        ClientPlayNetworking.send(new PlaylistRefreshPayload(pos));
    }

    private void skip(int direction) {
        if (state == null) return;
        List<Playlist.Entry> entries = songs();
        if (entries.isEmpty()) return;
        int current = displayIndex();
        if (current < 0) current = 0;
        int target = current + direction;
        if (target < 0) target = 0;
        if (target >= entries.size()) {
            if (!state.loop()) return;
            target = 0;
        }
        optimisticIndex = target;
        optimisticAt = System.currentTimeMillis();
        ensureIndexVisible(target);
        send(direction < 0 ? PlaylistActionPayload.Action.PREVIOUS : PlaylistActionPayload.Action.NEXT);
    }

    private void send(PlaylistActionPayload.Action action) {
        ClientPlayNetworking.send(new PlaylistActionPayload(pos, action, "", ""));
    }

    public void updateState(PlaylistStatePayload payload) {
        boolean rebuild = state == null
            || state.songs().size() != payload.songs().size()
            || !signature(payload.songs()).equals(songSignature);
        this.state = payload;
        this.stateAt = System.currentTimeMillis();
        this.songSignature = signature(payload.songs());
        if (optimisticIndex >= 0 && (payload.currentIndex() == optimisticIndex
            || System.currentTimeMillis() - optimisticAt > 2000L)) {
            optimisticIndex = -1;
        }
        clampScroll();
        if (payload.currentIndex() != lastCurrentIndex) {
            lastCurrentIndex = payload.currentIndex();
            ensureCurrentVisible();
        }

        if (lastSongCount >= 0 && payload.songs().size() > lastSongCount) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null) {
                minecraft.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 1.0F, 1.2F);
            }
        }
        lastSongCount = payload.songs().size();

        if (!payload.message().isBlank()) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null) {
                minecraft.player.sendOverlayMessage(
                    Component.literal(payload.message()).withStyle(ChatFormatting.YELLOW));
            }
        }

        if (rebuild) {
            rebuildWidgets();
        } else {
            updateButtons();
        }
    }

    public void onUploadUrl(String url) {
        try {
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                return;
            }
            Blaze3D.openUri(uri);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void updateButtons() {
        if (state == null || playButton == null) return;
        boolean hasSongs = !songs().isEmpty();
        boolean playing = state.playing();
        boolean paused = state.paused();

        playButton.active = hasSongs;
        playButton.setMessage(Component.literal(playing && !paused ? "Pause" : "Play"));
        previousButton.active = hasSongs;
        nextButton.active = hasSongs;
        shuffleButton.active = hasSongs;
        shuffleButton.setMessage(Component.literal(state.shuffle() ? "Shuffle: On" : "Shuffle: Off"));
        loopButton.active = hasSongs;
        loopButton.setMessage(Component.literal(state.loop() ? "Loop: On" : "Loop: Off"));

    }

    @Override
    public void tick() {
        super.tick();
        if (refreshTicks++ >= REFRESH_TICKS) {
            refreshTicks = 0;
            requestRefresh();
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            onClose();
            return;
        }
        if (minecraft.player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 64.0D
            || !(minecraft.level.getBlockState(pos).getBlock() instanceof JukeboxBlock)) {
            onClose();
            return;
        }
        updateButtons();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(0, 0, width, height, 0x55000000);
        graphics.fill(left - 1, top - 1, left + WIDTH + 1, top + HEIGHT + 1, 0xFF000000);
        graphics.fill(left, top, left + WIDTH, top + HEIGHT, 0xFFC6C6C6);
        graphics.fill(left, top, left + WIDTH - 1, top + 1, 0xFFFFFFFF);
        graphics.fill(left, top, left + 1, top + HEIGHT - 1, 0xFFFFFFFF);
        graphics.fill(left + 1, top + HEIGHT - 1, left + WIDTH, top + HEIGHT, 0xFF555555);
        graphics.fill(left + WIDTH - 1, top + 1, left + WIDTH, top + HEIGHT, 0xFF555555);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int x = left;
        int y = top;
        List<Playlist.Entry> entries = songs();
        ItemStack disc = disc().orElse(new ItemStack(Items.MUSIC_DISC_CAT));

        graphics.item(disc, x + 8, y + 7);
        graphics.itemDecorations(font, disc, x + 8, y + 7, null);
        String name = discName().isBlank() ? "Jukebox Playlist" : discName();
        graphics.text(font, truncate(name, 210), x + (WIDTH - font.width(truncate(name, 210))) / 2,
            y + 9, 0xFF3F3F3F, false);
        String current = state == null ? "" : displayTitle();
        graphics.text(font, truncate(current, 210), x + (WIDTH - font.width(truncate(current, 210))) / 2,
            y + 21, 0xFF555555, false);

        double elapsed = elapsedSeconds();
        float total = state == null ? 0f : state.totalSeconds();
        int barX = x + 10;
        int barY = y + 34;
        int barW = WIDTH - 20;
        graphics.fill(barX, barY, barX + barW, barY + 4, 0xFF373737);
        float ratio = total <= 0f ? 0f : (float) Math.max(0.0, Math.min(1.0, elapsed / total));
        int fill = Math.round(barW * ratio);
        if (fill > 0) {
            graphics.fill(barX, barY, barX + fill, barY + 4, 0xFF5FBF5F);
        }
        String times = formatTime(elapsed) + " / " + formatTime(total);
        graphics.text(font, times, x + WIDTH - 8 - font.width(times), y + 40, 0xFF555555, false);
        graphics.fill(x + 10, y + 72, x + WIDTH - 10, y + 73, 0xFF8B8B8B);

        int listTop = y + LIST_TOP;
        int listBottom = y + LIST_BOTTOM;
        int viewport = listBottom - listTop;
        int contentHeight = entries.size() * ROW_HEIGHT;
        if (entries.isEmpty()) {
            String empty = "No songs on this disc yet.";
            graphics.text(font, empty, x + (WIDTH - font.width(empty)) / 2, listTop + 40, 0xFF6A6A6A, false);
        } else {
            graphics.enableScissor(x + 10, listTop, x + WIDTH - 10, listBottom);
            for (int index = 0; index < entries.size(); index++) {
                int rowY = listTop + index * ROW_HEIGHT - scrollOffset;
                if (rowY + ROW_HEIGHT < listTop || rowY > listBottom) continue;
                Playlist.Entry entry = entries.get(index);
                boolean isCurrent = state != null && entry.audioId().equals(currentAudio());
                boolean hovered = mouseX >= x + 10 && mouseX <= x + WIDTH - 12
                    && mouseY >= rowY && mouseY < rowY + ROW_HEIGHT - 1;
                graphics.fill(x + 10, rowY, x + WIDTH - 12, rowY + ROW_HEIGHT - 1,
                    isCurrent ? 0x4460A050 : hovered ? 0x22FFFFFF
                        : (index % 2 == 0 ? 0x14FFFFFF : 0x08FFFFFF));
                if (isCurrent) {
                    graphics.fill(x + 10, rowY, x + 12, rowY + ROW_HEIGHT - 1, 0xFF4F8F3F);
                }
                graphics.pose().pushMatrix();
                graphics.pose().translate(x + 15, rowY + 4);
                graphics.pose().scale(0.75F, 0.75F);
                graphics.text(font, truncate(entry.title(), 300), 0, 0,
                    isCurrent ? 0xFF2F5E23 : 0xFF3F3F3F, false);
                graphics.pose().popMatrix();
            }
            graphics.disableScissor();

            int maxScroll = Math.max(0, contentHeight - viewport);
            if (maxScroll > 0) {
                int trackX = x + WIDTH - 10;
                graphics.fill(trackX, listTop, trackX + 3, listBottom, 0x55373737);
                int thumbHeight = Math.max(12, viewport * viewport / contentHeight);
                int thumbY = listTop + (int) ((long) scrollOffset * (viewport - thumbHeight) / maxScroll);
                graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbHeight, 0xFF6A6A6A);
            }
        }

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int listTop = top + LIST_TOP;
        int listBottom = top + LIST_BOTTOM;
        if (mouseX >= left + 10 && mouseX <= left + WIDTH - 10
            && mouseY >= listTop && mouseY <= listBottom) {
            int max = maxScroll();
            if (max > 0) {
                scrollOffset = Math.max(0, Math.min(max,
                    scrollOffset - (int) Math.round(scrollY * ROW_HEIGHT)));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private int maxScroll() {
        int viewport = LIST_BOTTOM - LIST_TOP;
        return Math.max(0, songs().size() * ROW_HEIGHT - viewport);
    }

    private void clampScroll() {
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll()));
    }

    private void ensureCurrentVisible() {
        if (state == null) return;
        ensureIndexVisible(state.currentIndex());
    }

    private void ensureIndexVisible(int index) {
        if (index < 0) return;
        int viewport = LIST_BOTTOM - LIST_TOP;
        int rowTop = index * ROW_HEIGHT;
        int rowBottom = rowTop + ROW_HEIGHT;
        if (rowTop < scrollOffset) {
            scrollOffset = rowTop;
        } else if (rowBottom > scrollOffset + viewport) {
            scrollOffset = rowBottom - viewport;
        }
        clampScroll();
    }

    private int displayIndex() {
        if (optimisticIndex >= 0) return optimisticIndex;
        return state == null ? -1 : state.currentIndex();
    }

    private String displayTitle() {
        if (optimisticIndex >= 0 && state != null && optimisticIndex < state.songs().size()) {
            return state.songs().get(optimisticIndex).title();
        }
        return state == null ? "" : state.currentTitle();
    }

    private UUID currentAudio() {
        if (state == null) return null;
        int index = displayIndex();
        if (index < 0 || index >= state.songs().size()) return null;
        return state.songs().get(index).audioId();
    }

    private double elapsedSeconds() {
        if (state == null) return 0.0;
        double elapsed = state.ticks() / 20.0;
        if (state.playing() && !state.paused()) {
            elapsed += (System.currentTimeMillis() - stateAt) / 1000.0;
        }
        return Math.max(0.0, Math.min(elapsed, Math.max(0.0, state.totalSeconds())));
    }

    private static String signature(List<Playlist.Entry> entries) {
        StringBuilder builder = new StringBuilder();
        for (Playlist.Entry entry : entries) {
            builder.append(entry.audioId()).append(':').append(entry.title()).append(';');
        }
        return builder.toString();
    }

    private String truncate(String value, int width) {
        if (value == null) return "";
        if (font.width(value) <= width) return value;
        String out = value;
        while (out.length() > 1 && font.width(out + "...") > width) {
            out = out.substring(0, out.length() - 1);
        }
        return out + "...";
    }

    private static String formatTime(double seconds) {
        int total = (int) Math.max(0, seconds);
        int minutes = total / 60;
        int remaining = total % 60;
        return String.format("%d:%02d", minutes, remaining);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
