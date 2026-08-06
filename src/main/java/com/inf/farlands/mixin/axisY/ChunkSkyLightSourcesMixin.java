package com.inf.farlands.mixin.axisY;

import com.inf.farlands.InfFarlands;

import net.minecraft.util.BitStorage;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkSkyLightSources.class)
public class ChunkSkyLightSourcesMixin {

    @Shadow @Final @Mutable
    private BitStorage heightmap;

    @Shadow
    private int minY;

    private static LevelHeightAccessor capturedLevel;

    @Redirect(method = "findLowestSourceY", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;hasOnlyAir()Z"))
    private boolean redirectHasOnlyAir(LevelChunkSection section) {
        return section == null || section.hasOnlyAir();
    }

    @Inject(method = "<init>(Lnet/minecraft/world/level/LevelHeightAccessor;)V", at = @At("HEAD"))
    private static void captureLevel(LevelHeightAccessor level, CallbackInfo ci) {
        capturedLevel = level;
    }

    @ModifyArg(method = "<init>(Lnet/minecraft/world/level/LevelHeightAccessor;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/SimpleBitStorage;<init>(II)V"), index = 0)
    private int fixBits(int overflowedBits) {
        long span = (long)capturedLevel.getMaxBuildHeight() - (long)capturedLevel.getMinBuildHeight() + 2L;
        return 64 - Long.numberOfLeadingZeros(span - 1L);
    }

    /** 诊断（FILLFROM）：fillFrom 后的 heightmap 采样——露天列 getLowestSourceY 判成什么 */
    @Inject(method = "fillFrom", at = @At("RETURN"))
    private void diagFillFrom(ChunkAccess chunk, CallbackInfo ci) {
        try {
            ChunkSkyLightSources self = (ChunkSkyLightSources) (Object) this;
            InfFarlands.LOGGER.info("FILLFROM highestIdx={} y00={} yFF={}",
                    chunk.getHighestFilledSectionIndex(),
                    self.getLowestSourceY(0, 0),
                    self.getLowestSourceY(15, 15));
        } catch (Exception ignored) {
        }
    }

    @Overwrite
    private void set(int index, int value) {
        long stored = (long)value - (long)this.minY;
        int maxStored = (1 << this.heightmap.getBits()) - 1;
        if (stored < 0 || stored > maxStored) return;
        this.heightmap.set(index, (int)stored);
    }
}
