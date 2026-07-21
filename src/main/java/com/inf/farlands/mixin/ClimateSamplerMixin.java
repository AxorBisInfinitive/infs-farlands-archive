package com.inf.farlands.mixin;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Climate.Sampler.class)
public class ClimateSamplerMixin {

    @ModifyArg(
        method = "sample",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/DensityFunction$SinglePointContext;<init>(III)V"
        ),
        index = 0
    )
    private int wrapBlockX(int x) {
        return (int) PerlinNoise.wrap(x);
    }

    @ModifyArg(
        method = "sample",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/DensityFunction$SinglePointContext;<init>(III)V"
        ),
        index = 2
    )
    private int wrapBlockZ(int z) {
        return (int) PerlinNoise.wrap(z);
    }
}
