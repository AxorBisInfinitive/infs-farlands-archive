package com.inf.farlands;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.world.level.chunk.ChunkAccess;

public final class LHAHelper {
    public static final Field WINDOW_MIN_Y;
    public static final AtomicInteger LOG_COUNT = new AtomicInteger();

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
