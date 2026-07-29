package com.inf.farlands.mixin.axisYOverflowFix;

import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger LOGGER = LoggerFactory.getLogger("inf_farlands.HeightmapRedirect");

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

    @Redirect(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getMinBuildHeight()I"))
    private int capUpdateLoop(ChunkAccess chunk) {
        int vanillaMin = chunk.getMinBuildHeight();
        int minSection = chunk.getMinSection();
        int cap = Math.max(vanillaMin, minSection * 16);
        LOGGER.info("capUpdateLoop: vanillaMin={}, minSection={}, cap={}, chunkClass={}",
                vanillaMin, minSection, cap, chunk.getClass().getSimpleName());
        return cap;
    }
}
