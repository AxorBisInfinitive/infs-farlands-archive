package com.inf.farlands.mixin.worldOverflowFix;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LocalPlayer.class)
public class LocalPlayerMixin {

    @Redirect(method = "resetPos",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getMinBuildHeight()I"))
    private int clampMinResetY(ClientLevel level) {
        return Math.max(level.getMinBuildHeight(), -100000);
    }

    @Redirect(method = "resetPos",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getMaxBuildHeight()I"))
    private int clampMaxResetY(ClientLevel level) {
        return Math.min(level.getMaxBuildHeight(), 100000);
    }
}
