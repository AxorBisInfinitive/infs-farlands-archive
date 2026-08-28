package com.inf.farlands.terrain.system.skyDimension.noiseBeta1_7_3;

import com.inf.farlands.terrain.system.overworld.noiseBeta1_7_3.BetaContext;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * 天域密度函数：b1.7.3 {@code ChunkProviderSky.func_28073_a} 移植。
 *
 * cell = (8, 4, 8)（XZ 8 格 / Y 4 格——"竖过来"网格，NoiseSystem.noiseSize {2,1}）：
 * - 天域 finalDensity 无 Interpolated 标记 → NoiseChunk 的 wrap 不为其建 NoiseInterpolator，
 *   cell 内插值必须由本函数自己做：8 角缓存 + lerp3（仿 BetaDensityFunction）。
 *   曾用 cell 恒值缓存 → cell 内 256 格同值 → 8×4×8 块状（无平滑），已修复。
 * - 角点密度 = b1.7.3 单点密度（含渐消——b1.7.3 渐消在采样点算、插值在其后，语义一致）
 * - 密度：湿润调制 var25 = 1-(1-hum×temp)⁴ × tempFactor → density = lerp(lower/512, upper/512, blendF) − 8.0
 * - 无高度衰减（b1.7.3 删主世界的 |k−中心| 项）→ 3D 噪声正区域悬浮成岛
 * - 顶部渐消 cy>1 → t=(cy−1)/31 clamp≤1；底部渐消 cy<8 → t=(8−cy)/7 clamp≤1
 *   （b1.7.3 128 高世界 t 天然 ≤1；无限 Y 下不 clamp 会翻转为实心——#81/#98 同款坑）
 * - biome 侧信道：BetaContext（OverworldNoiseFiller.fill 已设置），温度/湿度取现代 biome climate
 */
public final class SkyDimensionDensityFunction implements DensityFunction.SimpleFunction {

    private static final double MAX = 2000.0D;
    private static final double MIN = -2000.0D;

    private final SkyDimensionNoise noise;

    // 8 角缓存：cell 变化时算 8 个角点密度，cell 内每格三线性插值（相邻 cell 共享角点命中）
    private int cachedCx = Integer.MIN_VALUE;
    private int cachedCy = Integer.MIN_VALUE;
    private int cachedCz = Integer.MIN_VALUE;
    private final double[] cachedCorners = new double[8];
    private double cachedTemp;
    private double cachedHum;

    public SkyDimensionDensityFunction(SkyDimensionNoise noise) {
        this.noise = noise;
    }

    @SuppressWarnings("null")
    @Override
    public double compute(FunctionContext context) {
        if (noise == null) {
            return -30.0; // onLevelLoad 前（理论上 fill 先于加载不会发生）：恒空气，防御
        }
        int x = context.blockX();
        int y = context.blockY();
        int z = context.blockZ();
        // 天域 cell：XZ 8 格、Y 4 格（noiseSize {2,1}），与 b1.7.3 采样网格一致
        int cx = Math.floorDiv(x, 8);
        int cy = Math.floorDiv(y, 4);
        int cz = Math.floorDiv(z, 8);
        if (cx != cachedCx || cy != cachedCy || cz != cachedCz) {
            cachedCx = cx;
            cachedCy = cy;
            cachedCz = cz;
            // biome 侧信道（仿 BetaDensityFunction）：湿润调制用现代 biome 的 temp/hum
            Holder<Biome> holder = BetaContext.biomeAt(QuartPos.fromBlock(x), QuartPos.fromBlock(z));
            if (holder != null) {
                Biome.ClimateSettings cs = holder.value().getModifiedClimateSettings();
                double t = cs.temperature();
                double h = cs.downfall();
                if (t != cachedTemp || h != cachedHum) {
                    cachedTemp = t;
                    cachedHum = h;
                }
            }
            // 8 角：XZ ±8、Y ±4（角点缓存共享相邻 cell）
            cachedCorners[0] = cornerDensity(cx, cy, cz);
            cachedCorners[1] = cornerDensity(cx + 1, cy, cz);
            cachedCorners[2] = cornerDensity(cx, cy + 1, cz);
            cachedCorners[3] = cornerDensity(cx + 1, cy + 1, cz);
            cachedCorners[4] = cornerDensity(cx, cy, cz + 1);
            cachedCorners[5] = cornerDensity(cx + 1, cy, cz + 1);
            cachedCorners[6] = cornerDensity(cx, cy + 1, cz + 1);
            cachedCorners[7] = cornerDensity(cx + 1, cy + 1, cz + 1);
        }
        double fx = (double) (x - cx * 8) / 8.0;
        double fy = (double) (y - cy * 4) / 4.0;
        double fz = (double) (z - cz * 8) / 8.0;
        return lerp3(cachedCorners, fx, fy, fz);
    }

    /** b1.7.3 func_28073_a 单点密度（cell 角点坐标），含渐消。 */
    private double cornerDensity(int cx, int cy, int cz) {
        // var25 = 1 − (1 − hum×temp)⁴（L192-196）；现代温度可负，clamp [0,1] 防御
        double climateProduct = Math.max(0.0, Math.min(1.0, cachedHum * cachedTemp));
        double var25 = 1.0 - climateProduct;
        var25 *= var25;
        var25 *= var25;
        var25 = 1.0 - var25;

        // tempFactor：var27 = clamp((tempNoise+256)/512 × var25, 0, 1) + 0.5（L197-219；与 b1.7.3 同为死代码）
        double tempFactor = (noise.sample(3, cx, 10.0, cz) + 256.0) / 512.0 * var25;
        tempFactor = tempFactor < 0.0 ? 0.0 : (tempFactor > 1.0 ? 1.0 : tempFactor);
        tempFactor += 0.5;

        // blendFactor（L233-240）
        double blendF = (noise.sample(2, cx, cy, cz) / 10.0 + 1.0) / 2.0;
        blendF = blendF < 0.0 ? 0.0 : (blendF > 1.0 ? 1.0 : blendF);

        // density = lerp(lower/512, upper/512, blendF) − 8.0（L242）
        double lower = noise.sample(0, cx, cy, cz) / 512.0;
        double upper = noise.sample(1, cx, cy, cz) / 512.0;
        double d = lower + (upper - lower) * blendF - 8.0;

        // 顶部渐消（L245-248）：cy > 1 → t=(cy−1)/31，clamp ≤1（无限 Y 防翻转）
        if (cy > 1) {
            double t = (cy - 1) / 31.0;
            if (t > 1.0) {
                t = 1.0;
            }
            d = d * (1.0 - t) + (-30.0) * t;
        }
        // 底部渐消（L250-254）：cy < 8 → t=(8−cy)/7，clamp ≤1
        if (cy < 8) {
            double t = (8 - cy) / 7.0;
            if (t > 1.0) {
                t = 1.0;
            }
            d = d * (1.0 - t) + (-30.0) * t;
        }
        return d;
    }

    /** 三线性插值，8 角顺序 = [000, 100, 010, 110, 001, 101, 011, 111]。 */
    private static double lerp3(double[] c, double fx, double fy, double fz) {
        double c00 = c[0] + fx * (c[1] - c[0]);
        double c10 = c[2] + fx * (c[3] - c[2]);
        double c01 = c[4] + fx * (c[5] - c[4]);
        double c11 = c[6] + fx * (c[7] - c[6]);
        double c0 = c00 + fy * (c10 - c00);
        double c1 = c01 + fy * (c11 - c01);
        return c0 + fz * (c1 - c0);
    }

    @Override
    public double minValue() {
        return MIN;
    }

    @Override
    public double maxValue() {
        return MAX;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return null; // 与 BetaDensityFunction 同：运行时构造，不序列化
    }
}
