package com.inf.farlands.mixin;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LayerLightSectionStorage.class)
public abstract class LayerLightSectionStorageMixin {

    @Shadow
    @Nullable
    protected abstract DataLayer getDataLayer(long sectionPos, boolean cached);

    @Shadow
    @Nullable
    protected abstract DataLayer getDataLayerToWrite(long sectionPos);

    @Overwrite
    protected int getStoredLevel(long levelPos) {
        long i = SectionPos.blockToSection(levelPos);
        DataLayer datalayer = this.getDataLayer(i, true);
        if (datalayer == null) return 0;
        return datalayer.get(
            SectionPos.sectionRelative(BlockPos.getX(levelPos)),
            SectionPos.sectionRelative(BlockPos.getY(levelPos)),
            SectionPos.sectionRelative(BlockPos.getZ(levelPos))
        );
    }

    @Overwrite
    protected void setStoredLevel(long levelPos, int lightLevel) {
        long i = SectionPos.blockToSection(levelPos);
        DataLayer datalayer = this.getDataLayerToWrite(i);
        if (datalayer == null) return;
        datalayer.set(
            SectionPos.sectionRelative(BlockPos.getX(levelPos)),
            SectionPos.sectionRelative(BlockPos.getY(levelPos)),
            SectionPos.sectionRelative(BlockPos.getZ(levelPos)),
            lightLevel
        );
    }
}
