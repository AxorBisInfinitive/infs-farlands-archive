package com.inf.farlands.mixin.axisYOverflowFix;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.chunk.UpgradeData;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(UpgradeData.class)
public class UpgradeDataMixin {

    @Redirect(method = "upgradeInside", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelAccessor;getMaxBuildHeight()I"))
    private int capMaxBuildHeight(LevelAccessor level) {
        int maxBuild = level.getMaxBuildHeight();
        return Math.min(maxBuild, level.getMinBuildHeight() + 512);
    }
}
