package com.inf.farlands.terrain.noiseSierpinski;

import com.inf.farlands.terrain.NoiseSystem;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;

/** 谢尔宾斯基棱锥（结构树）噪声系统：黑曜石结点。
 * 顶点 (0, 2^30-1, 0) 1 块；硬性要求：y-1 层必有 4 个黑曜石（四角 ±1）。
 * 结构 = 中心（y1）+ 四角（y0，±1）；每个结构在 y-2 有 4 个子结构（四角偏移 ±1）。
 * 判定：中心层 y = H-2n：|x|,|z| ≤ n 且与 n 同奇偶；四角层 y = H-1-2n：|x|,|z| ≤ n+1 且与 n+1 同奇偶。 */
public final class SierpinskiPyramidNoiseSystem implements NoiseSystem {

    private static final int Y_MIN = -(1 << 30);
    private static final int Y_MAX = (1 << 30) - 1;

    @Override
    public BlockState fillBlock(int x, int y, int z) {
        if (y < Y_MIN || y > Y_MAX) {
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
