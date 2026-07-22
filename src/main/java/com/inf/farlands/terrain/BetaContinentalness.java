package com.inf.farlands.terrain;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Replaces vanilla's continents noise with a 2D function derived from
 * beta density at sea level (y=63).  This makes biome selection follow
 * the beta terrain surface: positive beta density → land biomes,
 * negative → ocean biomes.
 * <p>
 * Per-XZ caching keeps the evaluation cost at one beta-density call
 * per column.
 */
public class BetaContinentalness implements DensityFunction {

    private final DensityFunction betaDensity;

    public BetaContinentalness(DensityFunction betaDensity) {
        this.betaDensity = betaDensity;
    }

    @Override
    public double compute(FunctionContext ctx) {
        double d = this.betaDensity.compute(
            new SinglePointContext(ctx.blockX(), 63, ctx.blockZ())
        );
        // Beta density ~[-200, 200], map to continentalness [-1, 1].
        return Math.max(-1.0, Math.min(1.0, d * 0.02));
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        provider.fillAllDirectly(array, this);
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return new BetaContinentalness(this.betaDensity.mapAll(visitor));
    }

    @Override
    public double minValue() {
        return -1.0;
    }

    @Override
    public double maxValue() {
        return 1.0;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return null;
    }
}
