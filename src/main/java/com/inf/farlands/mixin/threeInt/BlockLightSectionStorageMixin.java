package com.inf.farlands.mixin.threeInt;

import com.inf.farlands.HashUtil;
import com.inf.farlands.InfFarlands;
import com.inf.farlands.IntBlockPos;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.BlockLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BlockLightSectionStorage.class)
public abstract class BlockLightSectionStorageMixin {
    // @Override
    // protected int getLightValue(long levelPos) {
    // long i = SectionPos.blockToSection(levelPos);
    // DataLayer datalayer = this.getDataLayer(i, false);
    // return datalayer == null
    // ? 0
    // : datalayer.get(
    // SectionPos.sectionRelative(BlockPos.getX(levelPos)),
    // SectionPos.sectionRelative(BlockPos.getY(levelPos)),
    // SectionPos.sectionRelative(BlockPos.getZ(levelPos))
    // );
    // }
    /** 诊断（BLV）：渲染读值——value < 2 才打（异常值），限频 500ms */
    @Unique
    private static volatile long lastLightRead = 0;

    @Unique
    private void logLightRead(IntBlockPos bp, boolean dlNull, int value) {
        long now = System.currentTimeMillis();
        long last = lastLightRead;
        if (now - last < 500) {
            return;
        }
        lastLightRead = now;
        InfFarlands.LOGGER.info("BLV pos={},{},{} dlNull={} value={}",
                bp.x, bp.y, bp.z, dlNull, value);
    }

    @Overwrite
    protected int getLightValue(long levelPos) {
        IntBlockPos bp = IntBlockPos.getBlockPos(levelPos);
        long sec = SectionPos.blockToSection(levelPos);
        DataLayer dl = HashUtil.callGetDataLayer(this, sec, false);
        int value = dl == null ? 0
                : dl.get(SectionPos.sectionRelative(bp.x), SectionPos.sectionRelative(bp.y),
                        SectionPos.sectionRelative(bp.z));
        if (value < 2) {
            this.logLightRead(bp, dl == null, value);
        }
        return value;
    }
}
