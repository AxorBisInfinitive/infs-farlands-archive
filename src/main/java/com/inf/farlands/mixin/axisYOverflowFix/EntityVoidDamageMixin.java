package com.inf.farlands.mixin.axisYOverflowFix;

import com.inf.farlands.Config;

import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Entity.class)
public class EntityVoidDamageMixin {

    @Redirect(method = "checkBelowWorld",
            at = @At(value = "INVOKE",
                     target = "Lnet/minecraft/world/level/Level;getMinBuildHeight()I"))
    private int fixVoidThreshold(net.minecraft.world.level.Level level) {
        return Math.min(level.getMinBuildHeight(), Config.worldGenMinY);
    }
}
