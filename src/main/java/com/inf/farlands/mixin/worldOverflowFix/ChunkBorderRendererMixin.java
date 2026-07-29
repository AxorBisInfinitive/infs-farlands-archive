package com.inf.farlands.mixin.worldOverflowFix;

import net.minecraft.client.renderer.debug.ChunkBorderRenderer;
import net.minecraft.world.level.Level;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChunkBorderRenderer.class)
public class ChunkBorderRendererMixin {

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMinBuildHeight()I"))
    private int clampMinY(Level level) {
        return Math.max(level.getMinBuildHeight(), -256);
    }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMaxBuildHeight()I"))
    private int clampMaxY(Level level) {
        return Math.min(level.getMaxBuildHeight(), 512);
    }
}
