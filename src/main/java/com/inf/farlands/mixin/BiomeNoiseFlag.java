package com.inf.farlands.mixin;

/** ThreadLocal flag set during biome noise queries. */
final class BiomeNoiseFlag {
    static final ThreadLocal<Boolean> IN_BIOME_QUERY = ThreadLocal.withInitial(() -> false);
}
