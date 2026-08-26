package com.inf.farlands.terrain.noiseSierpinski;

import com.inf.farlands.terrain.NoiseSystem;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;

/** 谢尔宾斯基骨架塔（Sierpinski Pyramid）噪声系统：镂空黑曜石塔。
 * 顶点 (0, 2^30-1, 0)，底 y=-2^30 半径覆盖全 XZ。归一化到标准棱锥
 * （底 [0,1]²，顶点 (0.5,0.5,1)）后递归：w>0.5（帽子）→ 归一化 w=2w-1
 * 继续递归（塔尖也有骨架）；w≤0.5 → 4 个子棱锥（四角，缩放 ½）在哪个 →
 * 变换缩放回标准 → 递归；不在任何子棱锥（中间八面体空隙）→ 空。
 * 64 层仍实 → 实（极限点 = 1 格厚壳）。 */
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
            // 顶点：截面半径 0，只有原点在锥内
            return (x == 0 && z == 0) ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }
        if (Math.abs((double) x) > r || Math.abs((double) z) > r) {
            return Blocks.AIR.defaultBlockState(); // 锥体外
        }
        double u = x / (2.0 * r) + 0.5;
        double v = z / (2.0 * r) + 0.5;
        return sierpinski(u, v, w) ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    /** 递归：帽子（w>0.5）一次性归一化 w'=1-2ᵐ(1-w)∈(0,0.5]；4 角子棱锥命中 → 变换缩放 2 → 递归；空隙 → 空。 */
    private static boolean sierpinski(double u, double v, double w) {
        for (int i = 0; i < 64; i++) {
            if (w > 0.5) {
                // 帽子归一化：w' = 1 - scale·(1-w)，scale=2ᵐ 递增到 w' ≤ 0.5。
                // 一次性乘法（非 2w-1 循环）——避免 w≈1 时浮点误差累积导致 4 分路径错位。
                double inv = 1.0 - w;
                double scale = 1.0;
                while (scale < 1e15) {
                    scale *= 2.0;
                    if (1.0 - scale * inv <= 0.5) {
                        break;
                    }
                }
                w = 1.0 - scale * inv;
                if (w < 0.0) {
                    w = 0.0;
                }
                continue;
            }
            boolean found = false;
            for (int j = 0; j < 2 && !found; j++) {
                for (int k = 0; k < 2 && !found; k++) {
                    double cu = j * 0.5 + 0.25; // 子棱锥底面中心
                    double cv = k * 0.5 + 0.25;
                    if (u >= j * 0.5 && u <= j * 0.5 + 0.5
                            && v >= k * 0.5 && v <= k * 0.5 + 0.5
                            && w <= 0.5 - 2.0 * Math.max(Math.abs(u - cu), Math.abs(v - cv))) {
                        u = 2.0 * u - j;
                        v = 2.0 * v - k;
                        w = 2.0 * w;
                        if (w < 0.0) {
                            w = 0.0;
                        }
                        found = true;
                    }
                }
            }
            if (!found) {
                return false; // 中间八面体空隙
            }
            if (u < 0 || u > 1 || v < 0 || v > 1) {
                return false; // 数值误差出界
            }
        }
        return true; // 64 层仍实 = 极限点（壳）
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
