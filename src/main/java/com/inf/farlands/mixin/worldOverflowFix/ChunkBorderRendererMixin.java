package com.inf.farlands.mixin.worldOverflowFix;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.debug.ChunkBorderRenderer;
import net.minecraft.world.level.Level;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChunkBorderRenderer.class)
public class ChunkBorderRendererMixin {

    @Redirect(method = "render",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getMinBuildHeight()I"))
    private int clampMinY(ClientLevel level) {
        return Math.max(level.getMinBuildHeight(), -256);
    }

    @Redirect(method = "render",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getMaxBuildHeight()I"))
    private int clampMaxY(ClientLevel level) {
        return Math.min(level.getMaxBuildHeight(), 512);
    }
}
