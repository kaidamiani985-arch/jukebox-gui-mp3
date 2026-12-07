package com.armaninyow.jukeboxgui.screen;

import com.armaninyow.jukeboxgui.JukeboxGUI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.JukeboxBlock;

import java.util.Set;
import java.util.UUID;

public class CustomDiscMenu extends AbstractContainerMenu {

    public static final int INPUT_SLOT = 0;
    public static final int OUTPUT_SLOT = 1;

    private final SimpleContainer container;
    private final BlockPos pos;
    private Pending pending;

    public CustomDiscMenu(int syncId, Inventory playerInventory, BlockPos pos) {
        super(JukeboxGUI.CUSTOM_DISC_MENU, syncId);
        this.pos = pos;
        this.container = new SimpleContainer(2);

        this.addSlot(new Slot(container, INPUT_SLOT, 54, 20) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.has(DataComponents.JUKEBOX_PLAYABLE);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });

        this.addSlot(new Slot(container, OUTPUT_SLOT, 106, 20) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 128 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, 186));
        }
    }

    public BlockPos getPos() {
        return pos;
    }

    public ItemStack getInput() {
        return container.getItem(INPUT_SLOT);
    }

    public ItemStack getOutput() {
        return container.getItem(OUTPUT_SLOT);
    }

    public void setInput(ItemStack stack) {
        container.setItem(INPUT_SLOT, stack);
    }

    public void setOutput(ItemStack stack) {
        container.setItem(OUTPUT_SLOT, stack);
    }

    public Pending getPending() {
        return pending;
    }

    public void setPending(Pending pending) {
        this.pending = pending;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack result = stack.copy();

        if (index == INPUT_SLOT || index == OUTPUT_SLOT) {
            if (!this.moveItemStackTo(stack, 2, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (stack.has(DataComponents.JUKEBOX_PLAYABLE)) {
            if (!this.moveItemStackTo(stack, INPUT_SLOT, INPUT_SLOT + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return result;
    }

    @Override
    public boolean stillValid(Player player) {
        if (!(player.level().getBlockState(pos).getBlock() instanceof JukeboxBlock)) {
            return false;
        }
        return player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= 64.0D;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        returnItems(player, false);
    }

    public void returnItems(Player player, boolean dropAtPlayer) {
        if (player.level().isClientSide()) {
            return;
        }
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.removeItemNoUpdate(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (dropAtPlayer) {
                if (player instanceof ServerPlayer serverPlayer) {
                    serverPlayer.drop(stack, false, Prediction.PREDICTED);
                }
                continue;
            }
            if (!player.getInventory().add(stack) && player instanceof ServerPlayer serverPlayer) {
                serverPlayer.drop(stack, false, Prediction.PREDICTED);
            }
        }
    }

    public record Pending(Set<UUID> knownUploads, String name, long startedAt) {
        public boolean isKnown(UUID audioId) {
            return knownUploads.contains(audioId);
        }
    }
}
