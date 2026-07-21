package com.inf.farlands.terrain;

/**
 * Singleton holder for {@link BetaTerrainNoise}.
 * <p>
 * Call {@link #initialize(long)} once during server startup
 * with the world seed.
 */
public final class BetaTerrain {

    private static volatile BetaTerrainNoise instance;

    private BetaTerrain() {}

    public static void initialize(long seed) {
        if (instance == null) {
            instance = new BetaTerrainNoise(seed);
        }
    }

    public static BetaTerrainNoise get() {
        return instance;
    }
}
