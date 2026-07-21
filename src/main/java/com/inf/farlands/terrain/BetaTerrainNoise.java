package com.inf.farlands.terrain;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;

/**
 * Replicates beta 1.7.3's three-channel octave noise used in
 * {@code ChunkProviderGenerate.func_4061_a}.
 *
 * <pre>{@code
 *   Channel 0 — field_4184_e  lower terrain limit  (16 octaves)
 *   Channel 1 — field_4183_f  upper terrain limit  (16 octaves)
 *   Channel 2 — field_4185_d  blend weight         ( 8 octaves)
 * }</pre>
 *
 * <p>Each octave sums {@code ImprovedNoise.noise(x * fX, y * fY, z * fZ)}
 * weighted by its frequency scale.  Channel 2 uses half the Y-axis
 * frequency so the blend surface "leans" forward.</p>
 */
public final class BetaTerrainNoise {

    /** Beta's base X/Z noise frequency. */
    private static final double FREQ_XZ = 684.412;

    /** Octave counts per channel. */
    private static final int O_LIMIT = 16;
    private static final int O_BLEND = 8;

    private final ImprovedNoise[][] octaves;

    public BetaTerrainNoise(long seed) {
        RandomSource random = RandomSource.create(seed);
        this.octaves = new ImprovedNoise[][] {
            createOctaves(random, O_LIMIT),
            createOctaves(random, O_LIMIT),
            createOctaves(random, O_BLEND),
        };
    }

    private static ImprovedNoise[] createOctaves(RandomSource random, int count) {
        ImprovedNoise[] arr = new ImprovedNoise[count];
        for (int i = 0; i < count; i++) {
            arr[i] = new ImprovedNoise(random);
        }
        return arr;
    }

    /**
     * @param channel 0 = lower limit, 1 = upper limit, 2 = blend weight
     * @param x       absolute world X (block coordinate, double)
     * @param y       absolute world Y
     * @param z       absolute world Z
     */
    public double sample(int channel, double x, double y, double z) {
        double fx, fy, fz;
        if (channel == 2) {
            fy = FREQ_XZ / 160.0;
            fx = FREQ_XZ / 80.0;
            fz = FREQ_XZ / 80.0;
        } else {
            fy = FREQ_XZ;
            fx = FREQ_XZ;
            fz = FREQ_XZ;
        }

        double sum = 0.0;
        double freq = 1.0;
        for (ImprovedNoise noise : this.octaves[channel]) {
            sum += noise.noise(x * fx * freq, y * fy * freq, z * fz * freq) * freq;
            freq /= 2.0;
        }
        return sum;
    }
}
