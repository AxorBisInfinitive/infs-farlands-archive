package com.inf.farlands.mixin.axisYOverflowFix;

import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Heightmap.class)
public class HeightmapMixin {

    @Shadow @Final @Mutable
    private BitStorage data;

    @Shadow
    private ChunkAccess chunk;

    @Shadow
    private Predicate<BlockState> isOpaque;

    @Shadow
    private int getFirstAvailable(int x, int z) { return 0; }

    @Shadow
    private void setHeight(int x, int z, int value) {}

    @Inject(method = "setHeight", at = @At("HEAD"))
    private void ensureCapacity(int x, int z, int value, CallbackInfo ci) {
        int minY = this.chunk.getMinBuildHeight();
        int stored = value - minY;
        int maxStored = (1 << this.data.getBits()) - 1;
        if (stored >= 0 && stored <= maxStored) return;

        long span = (long)value - (long)minY + 256L;
        int bits = 64 - Long.numberOfLeadingZeros(span - 1L);
        if (bits < 1) bits = 1;
        SimpleBitStorage news = new SimpleBitStorage(bits, 256);
        for (int i = 0; i < 256; i++) news.set(i, this.data.get(i));
        this.data = news;
    }

    @Overwrite
    public boolean update(int x, int y, int z, BlockState state) {
        int i = this.getFirstAvailable(x, z);
        if (y <= i - 2) {
            return false;
        } else {
            if (this.isOpaque.test(state)) {
                if (y >= i) {
                    this.setHeight(x, z, y + 1);
                    return true;
                }
            } else if (i - 1 == y) {
                BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
                int minBuild = this.chunk.getMinBuildHeight();
                int searchFloor = Math.max(minBuild, this.chunk.getMinSection() * 16);
                for (int j = y - 1; j >= searchFloor; j--) {
                    mpos.set(x, j, z);
                    if (this.isOpaque.test(this.chunk.getBlockState(mpos))) {
                        this.setHeight(x, z, j + 1);
                        return true;
                    }
                }
                this.setHeight(x, z, searchFloor);
                return true;
            }

            return false;
        }
    }
}
