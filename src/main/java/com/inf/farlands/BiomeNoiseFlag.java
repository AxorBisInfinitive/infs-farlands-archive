package com.inf.farlands;

/** ThreadLocal flag set during biome noise queries. */
public final class BiomeNoiseFlag {
    public static final ThreadLocal<Boolean> IN_BIOME_QUERY = ThreadLocal.withInitial(() -> false);
}
