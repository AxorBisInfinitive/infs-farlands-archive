package com.inf.farlands.mixin;

import com.inf.farlands.HashUtil;
import com.inf.farlands.IntSectionPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import net.minecraft.world.level.LevelHeightAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(SectionStorage.class)
public abstract class SectionStorageMixin {

    @Shadow protected LevelHeightAccessor levelHeightAccessor;

    @Overwrite
    protected boolean outsideStoredRange(long sectionKey) {
        IntSectionPos sp = HashUtil.sectionLookup.get(sectionKey);
        int y = sp != null ? sp.y : SectionPos.y(sectionKey);
        int i = SectionPos.sectionToBlockCoord(y);
        return this.levelHeightAccessor.isOutsideBuildHeight(i);
    }
}
