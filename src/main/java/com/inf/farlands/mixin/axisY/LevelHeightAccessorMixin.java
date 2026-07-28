package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Field;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(LevelHeightAccessor.class)
public interface LevelHeightAccessorMixin {

    static final Field F_WINDOW_MIN_Y = findWindowMinY();

    private static Field findWindowMinY() {
        try {
            for (Field f : ChunkAccess.class.getDeclaredFields()) {
                if (f.getName().endsWith("windowMinY")) {
                    f.setAccessible(true);
                    return f;
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        throw new RuntimeException("windowMinY field not found");
    }

    @Overwrite
    default int getSectionsCount() {
        if ((Object) this instanceof ChunkAccess ca) {
            LevelChunkSection[] w = ca.getSections();
            if (w.length > 0)
                return w.length;
        }
        return 24;
    }

    @Overwrite
    default int getSectionYFromSectionIndex(int sectionIndex) {
        if ((Object) this instanceof ChunkAccess ca) {
            try {
                return F_WINDOW_MIN_Y.getInt(ca) + sectionIndex;
            } catch (Exception ignored) {
            }
        }
        LevelHeightAccessor self = (LevelHeightAccessor) (Object) this;
        return sectionIndex + self.getMinSection();
    }

    @Overwrite
    default int getSectionIndexFromSectionY(int sectionY) {
        if ((Object) this instanceof ChunkAccess ca) {
            try {
                return sectionY - F_WINDOW_MIN_Y.getInt(ca);
            } catch (Exception ignored) {
            }
        }
        LevelHeightAccessor self = (LevelHeightAccessor) (Object) this;
        return sectionY - self.getMinSection();
    }
}
