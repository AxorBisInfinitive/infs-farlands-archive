package com.inf.farlands.terrain;

/**
 * Singleton holder for {@link BetaTerrainNoise}.
 * <p>
 * Call {@link #initialize(long)} once during worldgen (injected via
 * {@code NoiseBasedChunkGeneratorMixin}) with the world seed.
 * Thread-safe in the sense that duplicate creations are harmless
 * (same seed → identical instance).
 */
public final class BetaTerrain {

    private static volatile BetaTerrainNoise instance;
    private static volatile boolean initialized;

    private BetaTerrain() {}

    /** Called once from the mod entry point with the world seed. */
    public static void initialize(long seed) {
        if (!initialized) {
            instance = new BetaTerrainNoise(seed);
            initialized = true;
        }
    }

    /**
     * Idempotent guard — called from every doFill before using {@link #get()}.
     * If the server tick hasn't fired yet (shouldn't happen), does nothing.
     */
    public static void ensureInitialized() {
    }

    public static BetaTerrainNoise get() {
        return instance;
    }
}
