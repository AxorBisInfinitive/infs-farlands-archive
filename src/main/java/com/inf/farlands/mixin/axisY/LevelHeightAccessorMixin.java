package com.inf.farlands.mixin.axisY;

import com.inf.farlands.InfFarlands;
import com.inf.farlands.LHAHelper;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(LevelHeightAccessor.class)
public interface LevelHeightAccessorMixin {

    @Overwrite
    default int getSectionsCount() {
        if ((Object) this instanceof ChunkAccess ca) {
            LevelChunkSection[] w = ca.getSections();
            if (w.length > 0)
                return w.length;
        }
        return 24;
    }

    private static final java.util.concurrent.atomic.AtomicInteger logCount = new java.util.concurrent.atomic.AtomicInteger();

    @Overwrite
    default int getSectionYFromSectionIndex(int sectionIndex) {
        if ((Object) this instanceof net.minecraft.world.level.chunk.LevelChunk ca) {
            try {
                int wy = LHAHelper.WINDOW_MIN_Y.getInt(ca);
                int result = wy + sectionIndex;
                if (logCount.getAndIncrement() < 20) {
                    InfFarlands.LOGGER.info("getSectionYFromSectionIndex LevelChunk sectionIndex={} windowMinY={} result={} pos={}",
                            sectionIndex, wy, result, ca.getPos());
                }
                return result;
            } catch (Exception ignored) {
            }
        }
        LevelHeightAccessor self = (LevelHeightAccessor) (Object) this;
        return sectionIndex + self.getMinSection();
    }
}
