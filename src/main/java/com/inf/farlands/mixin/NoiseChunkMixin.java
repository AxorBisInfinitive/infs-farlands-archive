package com.inf.farlands.mixin;

import com.inf.farlands.Config;
import com.inf.farlands.terrain.BetaDensityFunction;
import java.util.Collections;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {

    @Unique
    Climate.Sampler betaClimateSampler;

    @Unique
    NoiseGeneratorSettings betaSettings;

    @Shadow
    protected abstract DensityFunction wrap(DensityFunction df);

    @Inject(method = "<init>", at = @At("HEAD"))
    private void captureSettings(NoiseGeneratorSettings settings, CallbackInfo ci) {
        this.betaSettings = settings;
    }

    @Redirect(
        method = "<init>",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;finalDensity()Lnet/minecraft/world/level/levelgen/DensityFunction;"
        )
    )
    private DensityFunction replaceFinalDensity(NoiseRouter router) {
        DensityFunction original = router.finalDensity();
        if (!Config.betaTerrain) return original;
        this.betaClimateSampler = new Climate.Sampler(
            router.temperature().mapAll(this::wrap),
            router.vegetation().mapAll(this::wrap),
            router.continents().mapAll(this::wrap),
            router.erosion().mapAll(this::wrap),
            router.depth().mapAll(this::wrap),
            router.ridges().mapAll(this::wrap),
            this.betaSettings.spawnTarget()
        );
        BetaDensityFunction df = new BetaDensityFunction();
        df.sampler = this.betaClimateSampler;
        return df;
    }
}
