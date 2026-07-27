package com.inf.farlands.mixin.threeInt;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ProtoChunk.class)
public abstract class ProtoChunkMixin {

    @Shadow
    protected LevelHeightAccessor levelHeightAccessor;

    @Shadow
    public abstract boolean isOutsideBuildHeight(int y);

    @Overwrite
    public BlockState getBlockState(BlockPos pos) {
        int y = pos.getY();
        if (this.isOutsideBuildHeight(y)) return Blocks.VOID_AIR.defaultBlockState();
        LevelChunkSection s = ((ChunkAccess)(Object)this).getSection(this.levelHeightAccessor.getSectionIndex(y));
        return (s == null || s.hasOnlyAir())
            ? Blocks.AIR.defaultBlockState()
            : s.getBlockState(pos.getX() & 15, y & 15, pos.getZ() & 15);
    }

    @Overwrite
    public FluidState getFluidState(BlockPos pos) {
        int y = pos.getY();
        if (this.isOutsideBuildHeight(y)) return Fluids.EMPTY.defaultFluidState();
        LevelChunkSection s = ((ChunkAccess)(Object)this).getSection(this.levelHeightAccessor.getSectionIndex(y));
        return (s == null || s.hasOnlyAir())
            ? Fluids.EMPTY.defaultFluidState()
            : s.getFluidState(pos.getX() & 15, y & 15, pos.getZ() & 15);
    }
}
