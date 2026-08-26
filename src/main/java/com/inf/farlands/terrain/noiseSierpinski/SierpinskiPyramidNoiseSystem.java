package com.inf.farlands.terrain.noiseSierpinski;

import com.inf.farlands.terrain.NoiseSystem;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;

/** 谢尔宾斯基棱锥（四棱锥点集）噪声系统：黑曜石结点，O1 位运算判定（用户算法）。
 * 顶点 (0, 2^30-1, 0)，层数 d = 2^30-1 - y（顶点原点平移，long 防溢出）。
 * 判定：d=0 → 仅原点；否则 diff=d-x、d-z 必须偶且 diff>>1 的位 ⊆ d（(diff>>1) & ~d == 0）。 */
public final class SierpinskiPyramidNoiseSystem implements NoiseSystem {

    private static final int Y_MAX = (1 << 30) - 1;   // 顶点 y = 1073741823

    @Override
    public BlockState fillBlock(int x, int y, int z) {
        return isInSet(x, y, z) ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    /** 用户 O1 位运算：diff = d - coord 偶且 diff>>1 的位 ⊆ d。 */
    private static boolean isInSet(int x, int y, int z) {
        long d = (long) Y_MAX - y; // 层数（= 用户 -y；long 防极端负 Y 溢出）
        if (d < 0) {
            return false; // 顶点上方
        }
        if (d == 0) {
            return x == 0 && z == 0; // 顶点单点
        }
        long dx = d - x;
        if ((dx & 1) != 0) {
            return false;
        }
        if (((dx >> 1) & ~d) != 0) {
            return false;
        }
        long dz = d - z;
        if ((dz & 1) != 0) {
            return false;
        }
        return ((dz >> 1) & ~d) == 0;
    }

    @Override
    public DensityFunction createFinalDensity(NoiseRouter router) {
        // fillBlock 短路密度链，不计算；返回 vanilla 链（保守，不参与计算）
        return router.finalDensity();
    }

    @Override
    public void onLevelLoad(long seed) {
    }

    @Override
    public void onChunkFillStart(ChunkAccess chunk) {
    }
}
