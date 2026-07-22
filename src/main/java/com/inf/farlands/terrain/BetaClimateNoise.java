package com.inf.farlands.terrain;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Samples a single beta noise channel (same as BetaTerrainNoise)
 * and maps the output to [-1, 1] for use as a Climate.Sampler parameter.
 */
public class BetaClimateNoise implements DensityFunction {

    private final int channel;
    private final double divisor;
    private static final int SEA_Y = 63;

    public BetaClimateNoise(int channel, double divisor) {
        this.channel = channel;
        this.divisor = divisor;
    }

    @Override
    public double compute(FunctionContext ctx) {
        BetaTerrainNoise noise = BetaTerrain.get();
        if (noise == null) return 0.0;
        double cx = ctx.blockX() / 4.0;
        double cz = ctx.blockZ() / 4.0;
        double val = noise.sample(this.channel, cx, 0.0, cz);
        return Math.max(-1.0, Math.min(1.0, val / this.divisor));
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        provider.fillAllDirectly(array, this);
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return this; // stateless
    }

    @Override
    public double minValue() { return -1.0; }

    @Override
    public double maxValue() { return 1.0; }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() { return null; }
}
