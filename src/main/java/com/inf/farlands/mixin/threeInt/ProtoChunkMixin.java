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
import org.spongepowered.asm.mixin.Unique;

@Mixin(ProtoChunk.class)
public abstract class ProtoChunkMixin {

    @Shadow
    public abstract boolean isOutsideBuildHeight(int y);

    @Unique
    private static LevelHeightAccessor getLHA(ChunkAccess ca) {
        try {
            java.lang.reflect.Field f = ChunkAccess.class.getDeclaredField("levelHeightAccessor");
            f.setAccessible(true);
            return (LevelHeightAccessor) f.get(ca);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Overwrite
    public BlockState getBlockState(BlockPos pos) {
        int y = pos.getY();
        if (this.isOutsideBuildHeight(y)) return Blocks.VOID_AIR.defaultBlockState();
        ChunkAccess ca = (ChunkAccess) (Object) this;
        LevelChunkSection s = ca.getSection(getLHA(ca).getSectionIndex(y));
        return (s == null || s.hasOnlyAir())
            ? Blocks.AIR.defaultBlockState()
            : s.getBlockState(pos.getX() & 15, y & 15, pos.getZ() & 15);
    }

    @Overwrite
    public FluidState getFluidState(BlockPos pos) {
        int y = pos.getY();
        if (this.isOutsideBuildHeight(y)) return Fluids.EMPTY.defaultFluidState();
        ChunkAccess ca = (ChunkAccess) (Object) this;
        LevelChunkSection s = ca.getSection(getLHA(ca).getSectionIndex(y));
        return (s == null || s.hasOnlyAir())
            ? Fluids.EMPTY.defaultFluidState()
            : s.getFluidState(pos.getX() & 15, y & 15, pos.getZ() & 15);
    }
}
