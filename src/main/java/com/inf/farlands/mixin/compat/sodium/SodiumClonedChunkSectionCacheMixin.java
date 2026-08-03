package com.inf.farlands.mixin.compat.sodium;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Sodium 0.8.13-beta.1 版本绑定（升级即碎）。
 *
 * 冲突 A1+B（ClonedChunkSectionCache.clone）：
 * - B：level.isOutsideBuildHeight 被本 mod 覆盖为 Config 语义（±2.14B）
 *   → 维度外 section（y=-5）不再拦截 → 取 windowSections[-1] → CTD。
 *   改为窗口范围检查：窗口外 = 空气（镜像 vanilla 维度外语义，
 *   ClonedChunkSection 的 null section 走 unpackBlockData 的 EMPTY 路径）。
 * - A1：level.getSectionIndexFromSectionY（vanilla 索引 y+4）取窗口数组
 *   （34 section）→ 系统性错位。改用 chunk.getSectionIndexFromSectionY
 *   （本 mod LevelChunk 分支 = 窗口索引）。
 *
 * clone(int x, int y, int z) 参数槽：this=0, x=1, y=2, z=3。
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.cloned.ClonedChunkSectionCache")
public abstract class SodiumClonedChunkSectionCacheMixin {

    @WrapOperation(method = "clone",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;isOutsideBuildHeight(I)Z"))
    private boolean wrapIsOutsideBuildHeight(Level instance, int y, Operation<Boolean> original,
            @Local(argsOnly = true, index = 1) int x,
            @Local(argsOnly = true, index = 3) int z) {
        LevelChunk chunk = instance.getChunk(x, z);
        if (chunk == null) {
            return original.call(instance, y);
        }
        int idx = chunk.getSectionIndexFromSectionY(y);
        return idx < 0 || idx >= chunk.getSections().length;
    }

    @WrapOperation(method = "clone",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getSectionIndexFromSectionY(I)I"))
    private int wrapGetSectionIndex(Level instance, int y, Operation<Integer> original,
            @Local(argsOnly = true, index = 1) int x,
            @Local(argsOnly = true, index = 3) int z) {
        LevelChunk chunk = instance.getChunk(x, z);
        return chunk == null ? original.call(instance, y) : chunk.getSectionIndexFromSectionY(y);
    }
}
