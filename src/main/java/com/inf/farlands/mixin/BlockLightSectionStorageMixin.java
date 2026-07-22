package com.inf.farlands.mixin;

import com.inf.farlands.HashUtil;
import com.inf.farlands.IntBlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.BlockLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(BlockLightSectionStorage.class)
public abstract class BlockLightSectionStorageMixin {

    @Overwrite
    protected int getLightValue(long levelPos) {
        IntBlockPos bp = HashUtil.blockLookup.get(levelPos);
        int rx, ry, rz;
        if (bp != null) {
            rx = SectionPos.sectionRelative(bp.x);
            ry = SectionPos.sectionRelative(bp.y);
            rz = SectionPos.sectionRelative(bp.z);
        } else {
            rx = SectionPos.sectionRelative(net.minecraft.core.BlockPos.getX(levelPos));
            ry = SectionPos.sectionRelative(net.minecraft.core.BlockPos.getY(levelPos));
            rz = SectionPos.sectionRelative(net.minecraft.core.BlockPos.getZ(levelPos));
        }
        long sec = SectionPos.blockToSection(levelPos);
        DataLayer dl = HashUtil.callGetDataLayer(this, sec, false);
        return dl == null ? 0 : dl.get(rx, ry, rz);
    }
}
