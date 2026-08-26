package com.inf.farlands.terrain.noiseSierpinski;

import com.inf.farlands.terrain.NoiseSystem;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;

/** 谢尔宾斯基棱锥（Sierpinski Pyramid）噪声系统：巨型黑曜石镂空棱锥分形。
 * 底面 y=-2^30（半径 2147483647 覆盖全 XZ）→ 顶点 y=2^30-1，居中。
 * 3×2×3 单元递归：y0 层四角实（iu,iv∈{0,2}）+ y1 层中心实（1,1）；锥体外/空隙 = 虚空。 */
public final class SierpinskiPyramidNoiseSystem implements NoiseSystem {

    private static final int Y_MIN = -(1 << 30);
    private static final int Y_MAX = (1 << 30) - 1;
    private static final int SPAN = Y_MAX - Y_MIN;   // 2147483647
    private static final double W = 2147483647.0;    // 底半径（覆盖全 XZ）
    private static final int MAX_ITER = 64;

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
        double u = x / (2.0 * r) + 0.5;
        double v = z / (2.0 * r) + 0.5;
        return sierpinski(u, v, w) ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    /** 3×2×3 单元递归：实心位置继续缩放（u,v ×3、w ×2），空隙/出界 → 空，64 层仍实 → 实（极限点）。 */
    private static boolean sierpinski(double u, double v, double w) {
        for (int i = 0; i < MAX_ITER; i++) {
            int iu = (int) (u * 3.0);
            int iv = (int) (v * 3.0);
            int iw = (int) (w * 2.0);
            if (iu < 0 || iu > 2 || iv < 0 || iv > 2 || iw < 0 || iw > 1) {
                return false;
            }
            boolean solid = iw == 0 ? ((iu == 0 || iu == 2) && (iv == 0 || iv == 2))
                                    : (iu == 1 && iv == 1);
            if (!solid) {
                return false;
            }
            u = u * 3.0 - iu;
            v = v * 3.0 - iv;
            w = w * 2.0 - iw;
        }
        return true;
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
