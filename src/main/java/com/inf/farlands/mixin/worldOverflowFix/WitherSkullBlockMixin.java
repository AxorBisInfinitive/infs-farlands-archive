package com.inf.farlands.mixin.worldOverflowFix;

import com.inf.farlands.Config;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.WitherSkullBlock;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 凋灵召唤的 -64 高度拦截（checkSpawn L59 / canSpawnMob L90）——负极端 Y
 * 无法召唤（"维度高度边界 Config 化"系列）。javap 验证：两方法内
 * Level.getMinBuildHeight:()I 各 1 处。
 */
@Mixin(WitherSkullBlock.class)
public abstract class WitherSkullBlockMixin {

    @Redirect(method = { "checkSpawn", "canSpawnMob" },
              at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMinBuildHeight()I"))
    private static int configWorldGenMinY(Level level) {
        return Config.worldGenMinY;
    }
}
