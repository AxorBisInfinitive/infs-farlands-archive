package com.inf.farlands.mixin.axisYOverflowFix;

import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Heightmap.class)
public class HeightmapMixin {

    @Shadow @Final @Mutable
    private BitStorage data;

    @Shadow
    private ChunkAccess chunk;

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

    // ThreadLocal to pass the y coordinate from @Inject to @Redirect
    private static final ThreadLocal<Integer> currentUpdateY = new ThreadLocal<>();

    @Inject(method = "update", at = @At("HEAD"))
    private void captureUpdateY(int x, int y, int z, BlockState state, CallbackInfo ci) {
        currentUpdateY.set(y);
    }

    @Redirect(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getMinBuildHeight()I"))
    private int capUpdateLoop(ChunkAccess chunk) {
        Integer yObj = currentUpdateY.get();
        int vanillaMin = chunk.getMinBuildHeight();
        if (yObj == null) return vanillaMin;
        // Cap the downward search to 2048 blocks below the broken block.
        // At extreme Y (~2.14B) this prevents 2.14B-iteration OOM.
        // At normal Y (e.g. 70) this cap is below -64, so Math.max
        // keeps vanillaMin, preserving vanilla behavior.
        int cap = yObj - 2048;
        return Math.max(vanillaMin, cap);
    }
}
