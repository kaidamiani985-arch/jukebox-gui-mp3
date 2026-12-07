package com.armaninyow.jukeboxgui.mixin;

import com.mojang.brigadier.context.CommandContext;
import de.maxhenkel.audioplayer.api.data.AudioFileMetadata;
import de.maxhenkel.audioplayer.command.ApplyCommands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ApplyCommands.class)
public class ApplyCommandsMixin {

    @Inject(method = "apply", at = @At("HEAD"), cancellable = true)
    private void jukeboxgui$blockDirectApply(CommandContext<CommandSourceStack> context,
                                              AudioFileMetadata audio,
                                              String customName,
                                              CallbackInfo ci) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return;
        }
        source.sendFailure(Component.literal("Custom discs are applied from the jukebox GUI (10 XP levels)."));
        ci.cancel();
    }
}
