package com.inf.farlands.mixin.axisY;

import com.inf.farlands.Config;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.SurfaceSystem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SurfaceSystem.class)
public class SurfaceSystemMixin {

    @Redirect(method = "buildSurface",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelHeightAccessor;getMinBuildHeight()I"))
    private int surfaceMinY(LevelHeightAccessor lha) {
        return Config.worldGenMinY;
    }

    @Redirect(method = "buildSurface",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelHeightAccessor;getMaxBuildHeight()I"))
    private int surfaceMaxY(LevelHeightAccessor lha) {
        return Config.worldGenMaxY;
    }
}
