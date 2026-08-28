package com.inf.farlands.terrain.noiseVanilla1_6_4;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

/**
 * 1.6.4 biome 高度场计算（initializeNoiseField L230-301 移植）。
 *
 * 两个机制：
 * 1. parabolicField：5×5 半径 2 抛物衰减核（L230-239），中心 22.36 ≈ 对角 3.49 的 6.4 倍
 * 2. biome 加权（L253-278）：权重 = 核 / (邻居.minHeight+2)，高于中心的邻居减半；
 *    minH/maxH 输出变换：maxH_out = Σ·0.9+0.1，minH_out = (Σ·4−1)/8
 * 3. 湿度 var46（L279-299）：noise6/8000 → 负取正×0.3 → ×3−2 → 分支压缩 [-0.357, 0.125]
 * 4. 去耦合 centerY/grad（block 单位，推导见方案）：
 *    centerY_block = 68 + (minH_out + var46·0.2)·34
 *    grad = 1.5 / maxH_out（原版 dY = (var47−centerY)·12/maxH_out，cell→block ÷8×12 = 1.5）
 *
 * 每 (cellX, cellZ) 算一次，8 角点共享（Y 角同 XZ 同值，原版语义）。
 */
@SuppressWarnings("null")
public final class Noise164HeightField {

    /** 5×5 抛物核：10/√(dx²+dz²+0.2)，索引 (dx+2)+(dz+2)*5。 */
    private static final float[] PARABOLIC = new float[25];

    static {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                PARABOLIC[dx + 2 + (dz + 2) * 5] =
                        (float) (10.0F / Math.sqrt((double) (dx * dx + dz * dz) + 0.2F));
            }
        }
    }

    /** 角点密度结果：centerY（block）+ grad（block⁻¹）。 */
    public record Result(double centerY, double grad) {
    }

    private final Noise164Octaves noise6;

    public Noise164HeightField(Noise164Octaves noise6) {
        this.noise6 = noise6;
    }

    /**
     * 计算 (cellX, cellZ) 的高度场。cellX/cellZ 是 quart 坐标（4 block/格，1.6.4 网格单位）。
     */
    public Result compute(int cellX, int cellZ) {
        // ---- biome 5×5 加权（L253-278）----
        float[] center = heightsAt(cellX, cellZ);
        float centerMin = center[0];
        float sumMax = 0.0F;
        float sumMin = 0.0F;
        float sumW = 0.0F;
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                float[] nb = heightsAt(cellX + dx, cellZ + dy);
                float w = PARABOLIC[dx + 2 + (dy + 2) * 5] / (nb[0] + 2.0F);
                if (nb[0] > centerMin) {
                    w /= 2.0F;
                }
                sumMax += nb[1] * w;
                sumMin += nb[0] * w;
                sumW += w;
            }
        }
        float maxHOut = (sumMax / sumW) * 0.9F + 0.1F;
        float minHOut = (sumMin / sumW * 4.0F - 1.0F) / 8.0F;

        // ---- 湿度 var46（L279-299）----
        double var46 = this.noise6.sample2D(cellX, cellZ, 200.0D, 200.0D) / 8000.0D;
        if (var46 < 0.0D) {
            var46 = -var46 * 0.3D;
        }
        var46 = var46 * 3.0D - 2.0D;
        if (var46 < 0.0D) {
            var46 /= 2.0D;
            if (var46 < -1.0D) {
                var46 = -1.0D;
            }
            var46 /= 1.4D;
            var46 /= 2.0D;
        } else {
            if (var46 > 1.0D) {
                var46 = 1.0D;
            }
            var46 /= 8.0D;
        }

        // ---- 去耦合 centerY/grad（block 单位）----
        double minAdj = (double) minHOut + var46 * 0.2D;
        double centerY = 68.0D + minAdj * 34.0D;
        double grad = 1.5D / (double) maxHOut;
        return new Result(centerY, grad);
    }

    /** (cellX, cellZ) 的 biome minH/maxH；侧信道缺失 → 默认 (0.1, 0.3)。 */
    private static float[] heightsAt(int cellX, int cellZ) {
        Holder<Biome> biome = Noise164Context.biomeAt(cellX, cellZ);
        if (biome == null) {
            return Biome164HeightMap.DEFAULT;
        }
        return Biome164HeightMap.get(biome);
    }
}
