package com.inf.farlands.mixin.axisY;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(LevelHeightAccessor.class)
public interface LevelHeightAccessorMixin {

    @SuppressWarnings("null")
    @Overwrite
    default int getSectionsCount() {
        if ((Object) this instanceof ChunkAccess ca) {
            try {
                java.lang.reflect.Field f = ChunkAccess.class.getDeclaredField("windowSections");
                f.setAccessible(true);
                LevelChunkSection[] w = (LevelChunkSection[]) f.get(ca);
                return w.length;
            } catch (Exception ignored) {
            }
        }
        return ((LevelHeightAccessor) this).getMaxSection() - ((LevelHeightAccessor) this).getMinSection();
    }
}
