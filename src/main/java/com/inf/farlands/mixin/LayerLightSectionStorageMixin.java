package com.inf.farlands.mixin;

import com.inf.farlands.HashUtil;
import com.inf.farlands.IntBlockPos;
import com.inf.farlands.IntSectionPos;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LayerLightSectionStorage.class)
public abstract class LayerLightSectionStorageMixin {

    @Shadow private LongSet sectionsAffectedByLightUpdates;

    @Overwrite
    protected int getStoredLevel(long levelPos) {
        IntBlockPos pos = HashUtil.blockLookup.get(levelPos);
        if (pos != null) {
            long secKey = SectionPos.asLong(
                SectionPos.blockToSectionCoord(pos.x),
                SectionPos.blockToSectionCoord(pos.y),
                SectionPos.blockToSectionCoord(pos.z)
            );
            DataLayer dl = HashUtil.callGetDataLayer(this, secKey, true);
            if (dl == null) return 15;
            return dl.get(
                SectionPos.sectionRelative(pos.x),
                SectionPos.sectionRelative(pos.y),
                SectionPos.sectionRelative(pos.z)
            );
        }
        long i = SectionPos.blockToSection(levelPos);
        DataLayer dl = HashUtil.callGetDataLayer(this, i, true);
        if (dl == null) return 15;
        return dl.get(
            SectionPos.sectionRelative(net.minecraft.core.BlockPos.getX(levelPos)),
            SectionPos.sectionRelative(net.minecraft.core.BlockPos.getY(levelPos)),
            SectionPos.sectionRelative(net.minecraft.core.BlockPos.getZ(levelPos))
        );
    }

    @Overwrite
    protected void setStoredLevel(long levelPos, int lightLevel) {
        IntBlockPos pos = HashUtil.blockLookup.get(levelPos);
        if (pos != null) {
            long secKey = SectionPos.asLong(
                SectionPos.blockToSectionCoord(pos.x),
                SectionPos.blockToSectionCoord(pos.y),
                SectionPos.blockToSectionCoord(pos.z)
            );
            DataLayer dl = HashUtil.callGetDataLayerToWrite(this, secKey);
            if (dl == null) return;
            dl.set(
                SectionPos.sectionRelative(pos.x),
                SectionPos.sectionRelative(pos.y),
                SectionPos.sectionRelative(pos.z),
                lightLevel
            );
            return;
        }
        long i = SectionPos.blockToSection(levelPos);
        DataLayer dl = HashUtil.callGetDataLayerToWrite(this, i);
        if (dl == null) return;
        dl.set(
            SectionPos.sectionRelative(net.minecraft.core.BlockPos.getX(levelPos)),
            SectionPos.sectionRelative(net.minecraft.core.BlockPos.getY(levelPos)),
            SectionPos.sectionRelative(net.minecraft.core.BlockPos.getZ(levelPos)),
            lightLevel
        );
    }

    @Overwrite
    protected boolean lightOnInSection(long sectionPos) {
        return HashUtil.callGetDataLayer(this, sectionPos, true) != null;
    }

    @Overwrite
    protected void markSectionAndNeighborsAsAffected(long sectionPos) {
        IntSectionPos sp = HashUtil.sectionLookup.get(sectionPos);
        int sx, sy, sz;
        if (sp != null) { sx = sp.x; sy = sp.y; sz = sp.z; }
        else { sx = SectionPos.x(sectionPos); sy = SectionPos.y(sectionPos); sz = SectionPos.z(sectionPos); }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    this.sectionsAffectedByLightUpdates.add(SectionPos.asLong(sx + dx, sy + dy, sz + dz));
                }
            }
        }
    }
}
