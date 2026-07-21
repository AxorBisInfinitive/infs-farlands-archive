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

        // Compute density at 8 surrounding cell corners and trilinear interpolate.
        // This matches beta's 5×17×5 cell grid → trilinear → 16×128×16 block pipeline.
        int cx0 = Math.floorDiv(x, 4);
        int cy0 = Math.floorDiv(y, 8);
        int cz0 = Math.floorDiv(z, 4);
        int x0 = cx0 * 4;
        int y0 = cy0 * 8;
        int z0 = cz0 * 4;

        double fx = (double)(x - x0) / 4.0;
        double fy = (double)(y - y0) / 8.0;
        double fz = (double)(z - z0) / 4.0;

        double d000 = BetaTerrainFormula.density(x0,      y0,      z0,      noise, temp, hum);
        double d100 = BetaTerrainFormula.density(x0 + 4,  y0,      z0,      noise, temp, hum);
        double d010 = BetaTerrainFormula.density(x0,      y0 + 8,  z0,      noise, temp, hum);
        double d110 = BetaTerrainFormula.density(x0 + 4,  y0 + 8,  z0,      noise, temp, hum);
        double d001 = BetaTerrainFormula.density(x0,      y0,      z0 + 4,  noise, temp, hum);
        double d101 = BetaTerrainFormula.density(x0 + 4,  y0,      z0 + 4,  noise, temp, hum);
        double d011 = BetaTerrainFormula.density(x0,      y0 + 8,  z0 + 4,  noise, temp, hum);
        double d111 = BetaTerrainFormula.density(x0 + 4,  y0 + 8,  z0 + 4,  noise, temp, hum);

        return lerp3(d000, d100, d010, d110, d001, d101, d011, d111, fx, fy, fz);
    }

    private static double lerp3(double c000, double c100, double c010, double c110,
                                 double c001, double c101, double c011, double c111,
                                 double fx, double fy, double fz) {
        double c00 = c000 + fx * (c100 - c000);
        double c10 = c010 + fx * (c110 - c010);
        double c01 = c001 + fx * (c101 - c001);
        double c11 = c011 + fx * (c111 - c011);
        double c0 = c00 + fy * (c10 - c00);
        double c1 = c01 + fy * (c11 - c01);
        return c0 + fz * (c1 - c0);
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
