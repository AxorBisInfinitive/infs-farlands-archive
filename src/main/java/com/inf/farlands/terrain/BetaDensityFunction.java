package com.inf.farlands.terrain;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.DensityFunction;

public class BetaDensityFunction implements DensityFunction.SimpleFunction {

    private static final double MIN = -2000.0;
    private static final double MAX = 2000.0;

    public static double worldHeight = 384.0;

    @Override
    public double compute(FunctionContext context) {
        BetaTerrainNoise noise = BetaTerrain.get();
        if (noise == null) return 0.0;

        int x = context.blockX();
        int y = context.blockY();
        int z = context.blockZ();

        double temp = 0.5, hum = 0.5;
        ChunkAccess chunk = BetaTerrain.getCurrentChunk();
        if (chunk != null) {
            Holder<Biome> holder = chunk.getNoiseBiome(
                QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
            if (holder != null) {
                Biome biome = holder.value();
                Biome.ClimateSettings cs = biome.getModifiedClimateSettings();
                temp = cs.temperature();
                hum = cs.downfall();
            }
        }

        return BetaTerrainFormula.density(x, y, z, noise, temp, hum, worldHeight);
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
