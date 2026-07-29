package com.inf.farlands.mixin.axisYOverflowFix;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.world.level.chunk.LevelChunk;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import it.unimi.dsi.fastutil.shorts.ShortOpenHashSet;
import it.unimi.dsi.fastutil.shorts.ShortSet;

@Mixin(ChunkHolder.class)
public class ChunkHolderMixin {

    @Shadow @Final @Mutable
    private ShortSet[] changedBlocksPerSection;

    @Shadow
    private boolean hasChangedSections;

    @Shadow
    private LevelChunk getTickingChunk() { return null; }

    @Overwrite
    public void blockChanged(BlockPos pos) {
        LevelChunk levelchunk = this.getTickingChunk();
        if (levelchunk != null) {
            int i = levelchunk.getSectionIndex(pos.getY());
            if (i < 0) return;
            if (i >= this.changedBlocksPerSection.length) {
                ShortSet[] expanded = new ShortSet[i + 1];
                System.arraycopy(this.changedBlocksPerSection, 0, expanded, 0, this.changedBlocksPerSection.length);
                this.changedBlocksPerSection = expanded;
            }
            if (this.changedBlocksPerSection[i] == null) {
                this.hasChangedSections = true;
                this.changedBlocksPerSection[i] = new ShortOpenHashSet();
            }
            this.changedBlocksPerSection[i].add(SectionPos.sectionRelativePos(pos));
        }
    }
}
