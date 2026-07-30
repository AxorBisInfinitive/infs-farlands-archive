package com.inf.farlands.mixin.threeInt;

import net.minecraft.world.level.lighting.SkyLightEngine;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(SkyLightEngine.class)
public class SkyLightEngineAddSourcesMixin {

    @ModifyVariable(method = "addSourcesAbove", at = @At("HEAD"), ordinal = 2, argsOnly = true)
    private int capMaxY(int maxY) {
        // At extreme Y, maxY can be 2.14B, causing the upward search loop
        // to iterate millions of times. Clamp to a sane limit.
        return Math.min(maxY, 512);
    }
}
