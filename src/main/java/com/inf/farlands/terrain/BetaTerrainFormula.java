package com.inf.farlands.terrain;

/**
 * Translates beta 1.7.3 {@code ChunkProviderGenerate.func_4061_a}
 * into a per-block density function.
 * <p>
 * Positive density → stone, negative → air.
 * Y &lt; 0 is reserved for vanilla cave generation.
 */
public final class BetaTerrainFormula {

    private static final double MID_Y = 64.0;

    private BetaTerrainFormula() {}

    /**
     * @return positive = solid, negative = air
     */
    public static double density(int x, int y, int z, BetaTerrainNoise noise) {
        double lower = noise.sample(0, x, y, z);
        double upper = noise.sample(1, x, y, z);
        double blend = noise.sample(2, x, y, z) / 10.0 + 1.0;
        blend = clamp(blend / 2.0, 0.0, 1.0);

        double height = lerp(lower, upper, blend) / 512.0;

        double temp = noise.sample(3, x, 0.0, z);
        double hum  = noise.sample(4, x, 0.0, z);

        double tFactor = clamp((temp + 256.0) / 512.0, 0.0, 1.0);
        double hSea = hum / 8000.0;
        hSea = adjustHumiditySeaLevel(hSea);
        double yMid = MID_Y + hSea * 4.0;

        double bias = (y - yMid) * 12.0;
        if (tFactor < 1.0E-7) tFactor = 1.0E-7;
        bias /= tFactor;
        if (y < yMid) bias *= 4.0;

        return height - bias;
    }

    private static double adjustHumiditySeaLevel(double h) {
        if (h < 0.0) {
            h = -h * 0.3;
            h /= 2.0;
            if (h < -1.0) h = -1.0;
            h /= 1.4;
            h /= 2.0;
        } else {
            if (h > 1.0) h = 1.0;
            h /= 8.0;
        }
        return h;
    }

    private static double lerp(double a, double b, double t) {
        return a + t * (b - a);
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
