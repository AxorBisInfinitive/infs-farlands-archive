package com.inf.farlands.terrain;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Wraps beta density to correct water biome placement.
 * <p>
 * When density is slightly positive (0 to 2.0) in a water biome below
 * sea level, the aquifer's pressure calculation might still be able to
 * flip it — but isn't guaranteed.  This wrapper pre-flips such marginal
 * densities to -0.1, telling the aquifer "place water here".
 * Densities above 2.0 are genuine stone and pass through unchanged.
 */
public class WaterBiomeCorrection implements DensityFunction {

    private final DensityFunction inner;
    private static final double SEA_LEVEL = 63.0;
    private static final double MARGIN = 2.0;

    public WaterBiomeCorrection(DensityFunction inner) {
        this.inner = inner;
    }

    @Override
    public double compute(FunctionContext ctx) {
        double d = this.inner.compute(ctx);
        if (d > 0.0 && d <= MARGIN && ctx.blockY() < SEA_LEVEL) {
            ChunkAccess chunk = BetaTerrain.getCurrentChunk();
            if (chunk != null) {
                Holder<Biome> holder = chunk.getNoiseBiome(
                    QuartPos.fromBlock(ctx.blockX()),
                    QuartPos.fromBlock((int)SEA_LEVEL),
                    QuartPos.fromBlock(ctx.blockZ())
                );
                if (holder != null && holder.value().hasPrecipitation()) {
                    return -0.1;
                }
            }
        }
        return d;
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        this.inner.fillArray(array, provider);
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return new WaterBiomeCorrection(this.inner.mapAll(visitor));
    }

    @Override
    public double minValue() {
        return this.inner.minValue();
    }

    @Override
    public double maxValue() {
        return this.inner.maxValue();
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return null;
    }
}
