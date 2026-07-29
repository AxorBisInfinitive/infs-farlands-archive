package com.inf.farlands.mixin.axisY;

import com.inf.farlands.Config;
import com.inf.farlands.LHAHelper;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(LevelHeightAccessor.class)
public interface LevelHeightAccessorMixin {

    @Overwrite
    default int getMinSection() {
        if ((Object) this instanceof net.minecraft.world.level.chunk.ImposterProtoChunk ipc) {
            try {
                return LHAHelper.WINDOW_MIN_Y.getInt(ipc.getWrapped());
            } catch (Exception ignored) {
            }
        }
        if ((Object) this instanceof LevelChunk lc) {
            try {
                return LHAHelper.WINDOW_MIN_Y.getInt(lc);
            } catch (Exception ignored) {
            }
        }
        if ((Object) this instanceof ChunkAccess) {
            LevelHeightAccessor self = (LevelHeightAccessor) (Object) this;
            return SectionPos.blockToSectionCoord(self.getMinBuildHeight());
        }
        return -4;
    }

    @Overwrite
    default int getMaxSection() {
        if ((Object) this instanceof ChunkAccess ca) {
            return ca.getMinSection() + ca.getSectionsCount();
        }
        return 20;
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

    @Overwrite
    default boolean isOutsideBuildHeight(int y) {
        if ((Object) this instanceof ChunkAccess) {
            LevelHeightAccessor self = (LevelHeightAccessor) (Object) this;
            return y < self.getMinBuildHeight() || y >= self.getMaxBuildHeight();
        }
        return y < Config.worldGenMinY || y >= Config.worldGenMaxY;
    }

    @Overwrite
    default int getMaxBuildHeight() {
        if ((Object) this instanceof ChunkAccess ca) {
            LevelHeightAccessor self = (LevelHeightAccessor) (Object) this;
            return self.getMinBuildHeight() + self.getHeight();
        }
        if (this.getClass().isAnonymousClass()) {
            LevelHeightAccessor self = (LevelHeightAccessor) (Object) this;
            return self.getMinBuildHeight() + self.getHeight();
        }
        if ((Object) this instanceof net.minecraft.world.level.Level lvl && lvl.isClientSide) {
            return Config.worldGenMaxY;
        }
        LevelHeightAccessor self = (LevelHeightAccessor) (Object) this;
        return self.getMinBuildHeight() + self.getHeight();
    }
}
