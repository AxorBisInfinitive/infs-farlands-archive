package com.inf.farlands.terrain;

import net.minecraft.core.QuartPos;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

public class BetaDensityFunction implements DensityFunction.SimpleFunction {

    private static final double MIN = -2000.0;
    private static final double MAX = 2000.0;

    public Climate.Sampler sampler;

    @Override
    public double compute(FunctionContext context) {
        BetaTerrainNoise noise = BetaTerrain.get();
        if (noise == null) return 0.0;

        int x = context.blockX();
        int y = context.blockY();
        int z = context.blockZ();

        double temp = 0.5, hum = 0.5;
        if (this.sampler != null) {
            Climate.TargetPoint tp = this.sampler.sample(
                QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
            temp = Math.max(0.0, Math.min(1.0, tp.temperature()));
            hum  = Math.max(0.0, Math.min(1.0, tp.humidity()));
        }

        return BetaTerrainFormula.density(x, y, z, noise, temp, hum);
    }

    @Override
    public double minValue() { return MIN; }

    @Override
    public double maxValue() { return MAX; }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return null;
    }
}
