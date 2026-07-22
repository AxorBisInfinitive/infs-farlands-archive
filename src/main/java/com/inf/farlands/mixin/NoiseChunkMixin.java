package com.inf.farlands.mixin;

import com.inf.farlands.Config;
import com.inf.farlands.terrain.BetaClimateNoise;
import com.inf.farlands.terrain.BetaContinentalness;
import com.inf.farlands.terrain.BetaDensityFunction;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {

    @Redirect(method = "<init>", at = @At(
        value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;finalDensity()Lnet/minecraft/world/level/levelgen/DensityFunction;"
    ))
    private DensityFunction replaceFinalDensity(NoiseRouter router) {
        if (!Config.betaTerrain) return router.finalDensity();
        return new BetaDensityFunction();
    }

    // --- replace all 6 Climate.Sampler parameters with beta-derived values ---

    @Redirect(method = "cachedClimateSampler", at = @At(
        value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;temperature()Lnet/minecraft/world/level/levelgen/DensityFunction;"
    ))
    private DensityFunction replaceTemperature(NoiseRouter router) {
        if (!Config.betaTerrain) return router.temperature();
        return new BetaClimateNoise(3, 512.0);
    }

    @Redirect(method = "cachedClimateSampler", at = @At(
        value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;vegetation()Lnet/minecraft/world/level/levelgen/DensityFunction;"
    ))
    private DensityFunction replaceVegetation(NoiseRouter router) {
        if (!Config.betaTerrain) return router.vegetation();
        return new BetaClimateNoise(4, 8000.0);
    }

    @Redirect(method = "cachedClimateSampler", at = @At(
        value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;continents()Lnet/minecraft/world/level/levelgen/DensityFunction;"
    ))
    private DensityFunction replaceContinents(NoiseRouter router) {
        if (!Config.betaTerrain) return router.continents();
        return new BetaContinentalness(new BetaDensityFunction());
    }

    @Redirect(method = "cachedClimateSampler", at = @At(
        value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;erosion()Lnet/minecraft/world/level/levelgen/DensityFunction;"
    ))
    private DensityFunction replaceErosion(NoiseRouter router) {
        if (!Config.betaTerrain) return router.erosion();
        return DensityFunctions.constant(0.0);
    }

    @Redirect(method = "cachedClimateSampler", at = @At(
        value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;depth()Lnet/minecraft/world/level/levelgen/DensityFunction;"
    ))
    private DensityFunction replaceDepth(NoiseRouter router) {
        if (!Config.betaTerrain) return router.depth();
        return DensityFunctions.constant(0.0);
    }

    @Redirect(method = "cachedClimateSampler", at = @At(
        value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;ridges()Lnet/minecraft/world/level/levelgen/DensityFunction;"
    ))
    private DensityFunction replaceRidges(NoiseRouter router) {
        if (!Config.betaTerrain) return router.ridges();
        return DensityFunctions.constant(0.0);
    }
}
