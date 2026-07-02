package com.inf.farlands.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Level.class)
public abstract class LevelMixin {

    @ModifyVariable(
        method = "getBlockState",
        at = @At("HEAD"),
        argsOnly = true,
        index = 1
    )
    private BlockPos remapBlockPos(BlockPos pos) {
        return remap(pos);
    }

    @ModifyVariable(
        method = "getFluidState",
        at = @At("HEAD"),
        argsOnly = true,
        index = 1
    )
    private BlockPos remapFluidPos(BlockPos pos) {
        return remap(pos);
    }

    private BlockPos remap(BlockPos pos) {
        int cx = SectionPos.blockToSectionCoord(pos.getX());
        int cz = SectionPos.blockToSectionCoord(pos.getZ());
        if (
            Math.abs((long) cx) > 33_554_432 || Math.abs((long) cz) > 33_554_432
        ) {
            long ux = pos.getX() & 0xFFFFFFFFL;
            long uz = pos.getZ() & 0xFFFFFFFFL;
            return new BlockPos((int) ux, pos.getY(), (int) uz);
        }
        return pos;
    }
}
