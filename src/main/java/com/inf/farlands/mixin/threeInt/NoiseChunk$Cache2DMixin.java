package com.inf.farlands.mixin.threeInt;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Cache2D（DensityFunctions.cache2d 标记的 2D 密度缓存，shiftX/shiftZ、
 * initialDensity 等经 mapAll(wrap) 实例化）在 compute 里把 block 坐标直接
 * 打包进 ChunkPos.asLong——vanilla 32-32 布局可无损打包任意 int；本 mod 的
 * asLong @Overwrite 是 28 位截断 + putChunk side-channel 写入，block 坐标
 * 超 ±2^27 时（极端 X tp）：
 *   1) putChunk 把 block 坐标写入 chunk side-channel，与合法 chunk key
 *      碰撞（asLong(2147483628,-8) == asLong(-20,-8)）→ fixConstructor
 *      解码污染 holder.pos → ChunkMap.applyStep 的 StaticCache2D.get 越界
 *      CTD（note.md #13）
 *   2) key 截断 → 缓存 key 碰撞（单条目缓存 + per-NoiseChunk 生命周期，
 *      实际影响可忽略）
 * 修复：@Redirect 该调用点 → vanilla 布局无损打包（x 低 32 位 / z 高 32 位），
 * 不再经过 asLong @Overwrite（不截断、不写 side-channel）。
 * 调用点 javap 验证：invokestatic ChunkPos.asLong:(II)J，compute 内唯一。
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.NoiseChunk$Cache2D")
public abstract class NoiseChunk$Cache2DMixin {

    @Redirect(method = "compute", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/ChunkPos;asLong(II)J"))
    private static long packBlockCoordsLossless(int x, int z) {
        return (long) x & 4294967295L | ((long) z & 4294967295L) << 32;
    }
}
