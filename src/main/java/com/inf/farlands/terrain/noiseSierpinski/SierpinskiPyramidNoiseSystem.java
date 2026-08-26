package com.inf.farlands.terrain.noiseSierpinski;

import com.inf.farlands.terrain.NoiseSystem;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;

/** 谢尔宾斯基棱锥（四棱锥点集）噪声系统：黑曜石结点。
 * 顶点 (0, 2^30-1, 0)，向下展开；n = 2^30-1 - y 为层数。
 * 判定（用户定义）：n=0 → 仅原点；否则 |x|,|z| ≤ n 且非零且与 n 同奇偶。
 * 底 y=-2^30 → n=2^31-1 → 范围覆盖全 XZ。 */
public final class SierpinskiPyramidNoiseSystem implements NoiseSystem {

    private static final int Y_MAX = (1 << 30) - 1;   // 顶点 y = 1073741823

    @Override
    public BlockState fillBlock(int x, int y, int z) {
        return isInSet(x, y, z) ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    /** 顶点 (0, Y_MAX, 0)；层数 n = Y_MAX - y（long 防极端负 Y 溢出）。 */
    private static boolean isInSet(int x, int y, int z) {
        long n = (long) Y_MAX - y;
        if (n < 0) {
            return false; // 顶点上方
        }
        if (n == 0) {
            return x == 0 && z == 0; // 顶点单点
        }
        if (x == 0 || z == 0) {
            return false; // 排轴
        }
        long ax = Math.abs((long) x);
        long az = Math.abs((long) z);
        if (ax > n || az > n) {
            return false; // 棱锥截面外
        }
        return (ax & 1) == (n & 1) && (az & 1) == (n & 1); // 同奇偶（棋盘格）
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
