package com.inf.farlands.terrain;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

public class BetaDensityFunction implements DensityFunction.SimpleFunction {

    private static final double MIN = -2000.0;
    private static final double MAX = 2000.0;

    @Override
    public double compute(FunctionContext context) {
        BetaTerrainNoise noise = BetaTerrain.get();
        if (noise == null) return 0.0;
        return BetaTerrainFormula.density(context.blockX(), context.blockY(), context.blockZ(), noise);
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
