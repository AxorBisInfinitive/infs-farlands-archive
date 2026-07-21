package com.inf.farlands.terrain;

/**
 * Translates beta 1.7.3 {@code ChunkProviderGenerate.func_4061_a}
 * into a per-cell density function.
 * <p>
 * Positive density → stone, negative → air.
 */
public final class BetaTerrainFormula {

    private static final double CELL_H = 4.0;
    private static final double CELL_V = 8.0;
    private static final double MID_Y = 64.0;
    private static final double MID_Y_CELL = MID_Y / CELL_V;
    /** Beta world height, used to scale the formula to other heights. */
    private static final double BETA_HEIGHT = 128.0;

    private BetaTerrainFormula() {}

    /**
     * @param worldHeight the world's total vertical block count (e.g. 384 for 1.21.1)
     */
    public static double density(int blockX, int blockY, int blockZ,
                                  BetaTerrainNoise noise,
                                  double temperature, double humidity,
                                  double worldHeight) {
        double cx = blockX / CELL_H;
        double cy = blockY / CELL_V;
        double cz = blockZ / CELL_H;

        double lower  = noise.sample(0, cx, cy, cz);
        double upper  = noise.sample(1, cx, cy, cz);
        double blend  = noise.sample(2, cx, cy, cz) / 10.0 + 1.0;
        blend = clamp(blend / 2.0, 0.0, 1.0);

        double height = lerp(lower, upper, blend) / 512.0 * (worldHeight / BETA_HEIGHT);

        double tFactor = 1.0 - humidity * temperature;
        tFactor = tFactor * tFactor;
        tFactor = tFactor * tFactor;
        tFactor = 1.0 - tFactor;
        tFactor = clamp(tFactor, 0.0, 1.0);

        double hSea = humidity;
        hSea = adjustHumiditySeaLevel(hSea);
        double yMidCell = MID_Y_CELL + hSea * 4.0 / CELL_V;

        double bias = (cy - yMidCell) * 12.0;
        if (tFactor < 1.0E-7) tFactor = 1.0E-7;
        bias /= tFactor;
        if (cy < yMidCell) bias *= 4.0;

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
