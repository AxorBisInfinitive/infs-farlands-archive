package com.inf.farlands.terrain.noiseSierpinski;

import com.inf.farlands.terrain.NoiseSystem;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;

/** 谢尔宾斯基棱锥：3×2×3 结构树递归（黑曜石结点，1 格实体）。
 * 结构 = 中心黑曜石（y1）+ 四角黑曜石（y0，±1）——3×2×3 格空间内 5 格。
 * 递归：每个结构在 y-2 有 4 个子结构（四角，中心偏移 (±1, -2, ±1)）。
 * 顶点 (0, 2^30-1, 0)，底 y=-2^30 半径覆盖全 XZ；锥体外虚空。
 * 判定：中心层 y=H-2n：|x|,|z| ≤ n 且与 n 同奇偶；四角层 y=H-1-2n：|x|,|z| ≤ n+1 且与 n+1 同奇偶。 */
public final class SierpinskiPyramidNoiseSystem implements NoiseSystem {

    private static final int Y_MIN = -(1 << 30);
    private static final int Y_MAX = (1 << 30) - 1;
    private static final int SPAN = Y_MAX - Y_MIN;   // 2147483647
    private static final double W = 2147483647.0;    // 底半径（覆盖全 XZ）

    @Override
    public BlockState fillBlock(int x, int y, int z) {
        if (y < Y_MIN || y > Y_MAX) {
            return Blocks.AIR.defaultBlockState();
        }
        double w = (double) (y - Y_MIN) / (double) SPAN;
        double r = W * (1.0 - w);
        if (r <= 0.0) {
            // 顶点单点
            return (x == 0 && z == 0) ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }
        if (Math.abs((double) x) > r || Math.abs((double) z) > r) {
            return Blocks.AIR.defaultBlockState();
        }
        return isStructureNode(x, y, z) ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    /** 黑曜石 = 某结构中心（cy=y）或某结构四角（cy=y+1）。 */
    private static boolean isStructureNode(int x, int y, int z) {
        return isCenter(x, y, z) || isCorner(x, y, z);
    }

    /** 中心层 y = H-2n：|x| ≤ n 且 |z| ≤ n 且与 n 同奇偶。 */
    private static boolean isCenter(int x, int y, int z) {
        int dy = Y_MAX - y;
        if ((dy & 1) != 0) {
            return false;
        }
        int n = dy / 2;
        return inRange(x, n) && inRange(z, n);
    }

    /** 四角层 y = H-1-2n：|x| ≤ n+1 且 |z| ≤ n+1 且与 n+1 同奇偶（中心 ±1）。 */
    private static boolean isCorner(int x, int y, int z) {
        int dy = Y_MAX - 1 - y;
        if ((dy & 1) != 0) {
            return false;
        }
        int n = dy / 2;
        return inRange(x, n + 1) && inRange(z, n + 1);
    }

    private static boolean inRange(int v, int bound) {
        int a = Math.abs(v);
        return a <= bound && ((bound - a) & 1) == 0;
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
