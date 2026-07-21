package com.inf.farlands.mixin;

import com.inf.farlands.BiomeNoiseFlag;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tags PerlinNoise calls originating from biome queries so
 * PerlinNoiseMixin can use safe wrapping for biome noise
 * while keeping Far Lands unwrapped path for terrain noise.
 */
@Mixin(Climate.Sampler.class)
public class ClimateSamplerMixin {

    @Inject(method = "sample", at = @At("HEAD"))
    private void beforeSample(int x, int y, int z, CallbackInfoReturnable<Climate.TargetPoint> cir) {
        BiomeNoiseFlag.IN_BIOME_QUERY.set(true);
    }

    @Inject(method = "sample", at = @At("RETURN"))
    private void afterSample(int x, int y, int z, CallbackInfoReturnable<Climate.TargetPoint> cir) {
        BiomeNoiseFlag.IN_BIOME_QUERY.set(false);
    }
}
