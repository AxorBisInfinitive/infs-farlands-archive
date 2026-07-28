package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Field;

import net.minecraft.world.level.chunk.ChunkAccess;

/** Companion to LevelHeightAccessorMixin — holds reflected fields not allowed in interface Mixins. */
final class LHAHelper {
    static final Field WINDOW_MIN_Y;

    static {
        Field f = null;
        try {
            for (Field ff : ChunkAccess.class.getDeclaredFields()) {
                if (ff.getName().endsWith("windowMinY")) {
                    f = ff;
                    break;
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        if (f == null)
            throw new RuntimeException("windowMinY field not found");
        f.setAccessible(true);
        WINDOW_MIN_Y = f;
    }

    private LHAHelper() {
    }
}
