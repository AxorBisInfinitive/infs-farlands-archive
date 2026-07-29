package com.inf.farlands.mixin.axisYOverflowFix;

import java.util.EnumSet;

import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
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

    @Overwrite
    public void setRawData(ChunkAccess chunk, Heightmap.Types type, long[] data) {
        long[] along = this.data.getRaw();
        if (along.length == data.length) {
            System.arraycopy(data, 0, along, 0, data.length);
        } else {
            primeHeightmaps(chunk, EnumSet.of(type));
        }
    }

    @Shadow
    private static void primeHeightmaps(ChunkAccess chunk, java.util.Set<Heightmap.Types> types) {
        throw new AbstractMethodError();
    }

    @Inject(method = "setHeight", at = @At("HEAD"))
    private void ensureCapacity(int x, int z, int value, CallbackInfo ci) {
        int minY = this.chunk.getMinBuildHeight();
        int stored = value - minY;
        int maxStored = (1 << this.data.getBits()) - 1;
        if (stored >= 0 && stored <= maxStored) return;

        int span = value - minY + 256;
        int bits = 64 - Long.numberOfLeadingZeros((long)span);
        if (bits < 1) bits = 1;
        SimpleBitStorage news = new SimpleBitStorage(bits, 256);
        for (int i = 0; i < 256; i++) news.set(i, this.data.get(i));
        this.data = news;
    }
}
