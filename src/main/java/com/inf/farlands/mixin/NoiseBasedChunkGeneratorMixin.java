package com.inf.farlands.mixin;

import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NoiseBasedChunkGenerator.class)
public class NoiseBasedChunkGeneratorMixin {

    @Inject(method = "spawnOriginalMobs", at = @At("HEAD"), cancellable = true)
    private void skipInFarlands(
        WorldGenLevel level,
        ChunkAccess chunk,
        CallbackInfo ci
    ) {
        int cx = chunk.getPos().x;
        int cz = chunk.getPos().z;
        if (
            Math.abs((long) cx) > 33_554_432 ||
            Math.abs((long) cz) > 33_554_432
        ) {
            ci.cancel();
        }
    }
}
