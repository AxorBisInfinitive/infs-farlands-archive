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
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Heightmap.class)
public class HeightmapMixin {

    @Shadow @Final @Mutable
    private BitStorage data;

    @Shadow
    private ChunkAccess chunk;

    @Inject(method = "setHeight", at = @At("HEAD"))
    private void ensureCapacity(int x, int z, int value, CallbackInfo ci) {
        int minY = this.chunk.getMinBuildHeight();
        long storedNew = (long)value - (long)minY;
        long maxStoredOld = (1L << this.data.getBits()) - 1L;
        if (storedNew <= maxStoredOld) return;

        long maxStored = Math.max(storedNew, maxStoredOld);
        if (maxStored < 0L) maxStored = 0L;
        int bits = 64 - Long.numberOfLeadingZeros(maxStored);
        if (bits < 1) bits = 1;
        SimpleBitStorage news = new SimpleBitStorage(bits, 256);
        for (int i = 0; i < 256; i++) news.set(i, this.data.get(i));
        this.data = news;
    }

    @ModifyArg(method = "setHeight", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/BitStorage;set(II)V"), index = 1)
    private int clampNegativeValue(int value) {
        return Math.max(value, 0);
    }

    private static final ThreadLocal<Integer> currentUpdateY = new ThreadLocal<>();

    @Inject(method = "update", at = @At("HEAD"))
    private void captureUpdateY(int x, int y, int z, BlockState state, CallbackInfoReturnable<?> ci) {
        currentUpdateY.set(y);
    }

    @Redirect(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getMinBuildHeight()I"))
    private int capUpdateLoop(ChunkAccess chunk) {
        Integer yObj = currentUpdateY.get();
        int vanillaMin = chunk.getMinBuildHeight();
        if (yObj == null) return vanillaMin;
        int cap = yObj - 2048;
        return Math.max(vanillaMin, cap);
    }
}
