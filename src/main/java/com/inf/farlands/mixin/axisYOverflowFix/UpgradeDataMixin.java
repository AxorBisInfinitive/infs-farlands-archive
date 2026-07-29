package com.inf.farlands.mixin.axisYOverflowFix;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.UpgradeData;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(UpgradeData.class)
public class UpgradeDataMixin {

    @Redirect(method = "upgradeInside", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelHeightAccessor;getMaxBuildHeight()I"))
    private int capMaxBuildHeight(LevelHeightAccessor level) {
        int maxBuild = level.getMaxBuildHeight();
        return Math.min(maxBuild, level.getMinBuildHeight() + 512);
    }
}
