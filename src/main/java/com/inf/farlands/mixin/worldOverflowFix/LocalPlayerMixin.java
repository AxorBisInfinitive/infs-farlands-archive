package com.inf.farlands.mixin.worldOverflowFix;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LocalPlayer.class)
public class LocalPlayerMixin {

    @Redirect(method = "resetPos", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMinBuildHeight()I"))
    private int clampMinResetY(Level level) {
        return Math.max(level.getMinBuildHeight(), -100000);
    }

    @Redirect(method = "resetPos", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMaxBuildHeight()I"))
    private int clampMaxResetY(Level level) {
        return Math.min(level.getMaxBuildHeight(), 100000);
    }
}
