package com.inf.farlands.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Level.class)
public abstract class LevelMixin {

    @Shadow
    public abstract boolean isOutsideBuildHeight(BlockPos pos);

    @Shadow
    public abstract LevelChunk getChunk(int x, int z);

    @Overwrite
    public BlockState getBlockState(BlockPos pos) {
        if (this.isOutsideBuildHeight(pos)) {
            return Blocks.VOID_AIR.defaultBlockState();
        }
        int cx = SectionPos.blockToSectionCoord(pos.getX());
        int cz = SectionPos.blockToSectionCoord(pos.getZ());
        if (
            Math.abs((long) cx) > 33_554_432 ||
            Math.abs((long) cz) > 33_554_432
        ) {
            long ux = pos.getX() & 0xFFFFFFFFL;
            long uz = pos.getZ() & 0xFFFFFFFFL;
            cx = (int) (ux >> 4);
            cz = (int) (uz >> 4);
            int bx = (int) (ux & 15);
            int bz = (int) (uz & 15);
            LevelChunk chunk = this.getChunk(cx, cz);
            return chunk.getBlockState(new BlockPos(bx, pos.getY(), bz));
        }
        LevelChunk chunk = this.getChunk(cx, cz);
        return chunk.getBlockState(pos);
    }

    @Overwrite
    public FluidState getFluidState(BlockPos pos) {
        if (this.isOutsideBuildHeight(pos)) {
            return Fluids.EMPTY.defaultFluidState();
        }
        int cx = SectionPos.blockToSectionCoord(pos.getX());
        int cz = SectionPos.blockToSectionCoord(pos.getZ());
        if (
            Math.abs((long) cx) > 33_554_432 ||
            Math.abs((long) cz) > 33_554_432
        ) {
            long ux = pos.getX() & 0xFFFFFFFFL;
            long uz = pos.getZ() & 0xFFFFFFFFL;
            cx = (int) (ux >> 4);
            cz = (int) (uz >> 4);
            int bx = (int) (ux & 15);
            int bz = (int) (uz & 15);
            LevelChunk chunk = this.getChunk(cx, cz);
            return chunk.getFluidState(new BlockPos(bx, pos.getY(), bz));
        }
        LevelChunk chunk = this.getChunk(cx, cz);
        return chunk.getFluidState(pos);
    }
}
