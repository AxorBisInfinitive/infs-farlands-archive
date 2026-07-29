package com.inf.farlands.mixin.axisY;

import com.inf.farlands.LHAHelper;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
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

    @Overwrite
    default int getSectionYFromSectionIndex(int sectionIndex) {
        if ((Object) this instanceof net.minecraft.world.level.chunk.ImposterProtoChunk ipc) {
            try {
                return LHAHelper.WINDOW_MIN_Y.getInt(ipc.getWrapped()) + sectionIndex;
            } catch (Exception ignored) {
            }
        }
        if ((Object) this instanceof LevelChunk ca) {
            try {
                return LHAHelper.WINDOW_MIN_Y.getInt(ca) + sectionIndex;
            } catch (Exception ignored) {
            }
        }
        LevelHeightAccessor self = (LevelHeightAccessor) (Object) this;
        return sectionIndex + self.getMinSection();
    }

    @Overwrite
    default int getSectionIndexFromSectionY(int sectionY) {
        if ((Object) this instanceof net.minecraft.world.level.chunk.ImposterProtoChunk ipc) {
            try {
                return sectionY - LHAHelper.WINDOW_MIN_Y.getInt(ipc.getWrapped());
            } catch (Exception ignored) {
            }
        }
        if ((Object) this instanceof LevelChunk ca) {
            try {
                return sectionY - LHAHelper.WINDOW_MIN_Y.getInt(ca);
            } catch (Exception ignored) {
            }
        }
        LevelHeightAccessor self = (LevelHeightAccessor) (Object) this;
        return sectionY - self.getMinSection();
    }
}
