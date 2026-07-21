package com.inf.farlands.terrain;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/**
 * Translates beta 1.7.3 {@code ChunkProviderGenerate.func_4061_a}
 * into a per-cell density function.
 * <p>
 * Positive density → stone, negative → air.
 * Coordinates are converted from block space to beta cell space
 * (4 blocks/cell horizontally, 8 blocks/cell vertically).
 * <p>
 * Temperature and humidity come from the {@link Climate.Sampler},
 * matching beta's biome-based climate system.
 */
public final class BetaTerrainFormula {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static int diagCount;

    private static final double CELL_H = 4.0;
    private static final double CELL_V = 8.0;
    private static final double MID_Y = 64.0;
    private static final double MID_Y_CELL = MID_Y / CELL_V;

    private BetaTerrainFormula() {}

    public static double density(int blockX, int blockY, int blockZ,
                                  BetaTerrainNoise noise,
                                  double temperature, double humidity) {
        double cx = blockX / CELL_H;
        double cy = blockY / CELL_V;
        double cz = blockZ / CELL_H;

        double lower = noise.sample(0, cx, cy, cz);
        double upper = noise.sample(1, cx, cy, cz);
        double blend = noise.sample(2, cx, cy, cz) / 10.0 + 1.0;
        blend = clamp(blend / 2.0, 0.0, 1.0);
        double height = lerp(lower, upper, blend) / 512.0;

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

        if (++diagCount % 2000 == 1) {
            LOGGER.info("[FarLands] density #{} x={} y={} z={} temp={} hum={} tFactor={} lower={} upper={} blend={} height={} bias={} density={}",
                diagCount, blockX, blockY, blockZ,
                String.format("%.4f", temperature), String.format("%.4f", humidity),
                String.format("%.4f", tFactor),
                String.format("%.4f", lower), String.format("%.4f", upper),
                String.format("%.4f", blend), String.format("%.6f", height),
                String.format("%.4f", bias), String.format("%.4f", height - bias));
        }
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
