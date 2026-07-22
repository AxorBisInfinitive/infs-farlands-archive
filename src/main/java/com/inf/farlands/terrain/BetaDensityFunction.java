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

    private int cachedCx = Integer.MIN_VALUE;
    private int cachedCy;
    private int cachedCz;
    private final double[] cachedCorners = new double[8];

    @Override
    public double compute(FunctionContext context) {
        BetaTerrainNoise noise = BetaTerrain.get();
        if (noise == null) return 0.0;

        int x = context.blockX();
        int y = context.blockY();
        int z = context.blockZ();

        int cx0 = Math.floorDiv(x, 4);
        int cy0 = Math.floorDiv(y, 8);
        int cz0 = Math.floorDiv(z, 4);

        if (cx0 != cachedCx || cy0 != cachedCy || cz0 != cachedCz) {
            cachedCx = cx0;
            cachedCy = cy0;
            cachedCz = cz0;

            int x0 = cx0 * 4;
            int y0 = cy0 * 8;
            int z0 = cz0 * 4;

            // Sample biomes at the 4 XZ corners of this cell so each density
            // corner uses the temperature/humidity of the biome at its own
            // position.  The trilinear interpolation then blends climate
            // smoothly across chunk boundaries instead of snapping abruptly.
            ChunkAccess chunk = BetaTerrain.getCurrentChunk();
            // Beta biomes are 2D (XZ only), but modern MC biomes are 3D.
            // Always query at sea level so oceans aren't replaced by cave
            // biomes (dripstone_caves, lush_caves, etc.) at depth.
            int qx = cx0;  // QuartPos.fromBlock(x0) = x0>>2 = cx0
            int qy = QuartPos.fromBlock(63);
            int qz = cz0;

            double t00, h00, t10, h10, t01, h01, t11, h11;
            if (chunk != null) {
                t00 = getTemperature(chunk, qx,     qy, qz    ); h00 = getDownfall(chunk, qx,     qy, qz    );
                t10 = getTemperature(chunk, qx + 1, qy, qz    ); h10 = getDownfall(chunk, qx + 1, qy, qz    );
                t01 = getTemperature(chunk, qx,     qy, qz + 1); h01 = getDownfall(chunk, qx,     qy, qz + 1);
                t11 = getTemperature(chunk, qx + 1, qy, qz + 1); h11 = getDownfall(chunk, qx + 1, qy, qz + 1);
            } else {
                t00 = t10 = t01 = t11 = 0.5;
                h00 = h10 = h01 = h11 = 0.5;
            }

            // Corners {0,2} at (x0,z0), {1,3} at (x0+4,z0),
            // {4,6} at (x0,z0+4), {5,7} at (x0+4,z0+4).
            cachedCorners[0] = BetaTerrainFormula.density(x0,     y0,     z0,     noise, t00, h00);
            cachedCorners[1] = BetaTerrainFormula.density(x0 + 4, y0,     z0,     noise, t10, h10);
            cachedCorners[2] = BetaTerrainFormula.density(x0,     y0 + 8, z0,     noise, t00, h00);
            cachedCorners[3] = BetaTerrainFormula.density(x0 + 4, y0 + 8, z0,     noise, t10, h10);
            cachedCorners[4] = BetaTerrainFormula.density(x0,     y0,     z0 + 4, noise, t01, h01);
            cachedCorners[5] = BetaTerrainFormula.density(x0 + 4, y0,     z0 + 4, noise, t11, h11);
            cachedCorners[6] = BetaTerrainFormula.density(x0,     y0 + 8, z0 + 4, noise, t01, h01);
            cachedCorners[7] = BetaTerrainFormula.density(x0 + 4, y0 + 8, z0 + 4, noise, t11, h11);
        }

        double fx = (double)(x - cx0 * 4) / 4.0;
        double fy = (double)(y - cy0 * 8) / 8.0;
        double fz = (double)(z - cz0 * 4) / 4.0;

        return lerp3(cachedCorners[0], cachedCorners[1], cachedCorners[2], cachedCorners[3],
                     cachedCorners[4], cachedCorners[5], cachedCorners[6], cachedCorners[7],
                     fx, fy, fz);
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

    private static double getTemperature(ChunkAccess chunk, int qx, int qy, int qz) {
        Holder<Biome> h = chunk.getNoiseBiome(qx, qy, qz);
        return h != null ? h.value().getModifiedClimateSettings().temperature() : 0.5;
    }

    private static double getDownfall(ChunkAccess chunk, int qx, int qy, int qz) {
        Holder<Biome> h = chunk.getNoiseBiome(qx, qy, qz);
        return h != null ? h.value().getModifiedClimateSettings().downfall() : 0.5;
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
