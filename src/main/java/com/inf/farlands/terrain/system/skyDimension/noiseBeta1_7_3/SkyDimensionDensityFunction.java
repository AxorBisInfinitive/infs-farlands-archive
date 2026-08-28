package com.inf.farlands.terrain.system.skyDimension.noiseBeta1_7_3;

import com.inf.farlands.terrain.system.overworld.noiseBeta1_7_3.BetaContext;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * 天域密度函数：b1.7.3 {@code ChunkProviderSky.func_28073_a} 单点密度移植。
 *
 * cell = (8, 4, 8)（XZ 8 格 / Y 4 格——"竖过来"网格，NoiseSystem.noiseSize {2,1}）：
 * - compute 定位 cell，变化时重算一次密度——cacheAllInCell 每 cell 调 256 次，同 cell 命中缓存
 * - 密度：湿润调制 var25 = 1-(1-hum×temp)⁴ × tempFactor → density = lerp(lower/512, upper/512, blendF) − 8.0
 * - 无高度衰减（b1.7.3 删主世界的 |k−中心| 项）→ 3D 噪声正区域悬浮成岛
 * - 顶部渐消 cy>1 → t=(cy−1)/31 clamp≤1；底部渐消 cy<8 → t=(8−cy)/7 clamp≤1
 *   （b1.7.3 128 高世界 t 天然 ≤1；无限 Y 下不 clamp 会翻转为实心——#81/#98 同款坑）
 * - 湿度噪声死代码清零语义（b1.7.3 L214 var29=0）：不采样 humidityNoise，构造仍占位消费随机流
 * - biome 侧信道：BetaContext（OverworldNoiseFiller.fill 已设置），温度/湿度取现代 biome climate
 */
public final class SkyDimensionDensityFunction implements DensityFunction.SimpleFunction {

    private static final double MAX = 2000.0D;
    private static final double MIN = -2000.0D;

    private final SkyDimensionNoise noise;

    // cell 级缓存：同 cell 内全部 compute 共享（cacheAllInCell 每 cell 256 次调用）
    private int cachedCx = Integer.MIN_VALUE;
    private int cachedCy = Integer.MIN_VALUE;
    private int cachedCz = Integer.MIN_VALUE;
    private double cachedTemp;
    private double cachedHum;
    private double cachedDensity;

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
            cachedDensity = density(cx, cy, cz);
        }
        return cachedDensity;
    }

    /** b1.7.3 func_28073_a 单点密度（cell 坐标）。 */
    private double density(int cx, int cy, int cz) {
        // var25 = 1 − (1 − hum×temp)⁴（b1.7.3 L192-196）；现代温度可负，clamp [0,1] 防御
        double climateProduct = Math.max(0.0, Math.min(1.0, cachedHum * cachedTemp));
        double var25 = 1.0 - climateProduct;
        var25 *= var25;
        var25 *= var25;
        var25 = 1.0 - var25;

        // tempFactor：var27 = clamp((tempNoise+256)/512 × var25, 0, 1) + 0.5（L197-219）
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
