package com.inf.farlands.mixin.noise;

import com.inf.farlands.terrain.NoiseSystemRegistry;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {

    /** finalDensity 由当前噪声系统提供（Config.noiseSystem 选择；vanilla 原样放行）。 */
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;finalDensity()Lnet/minecraft/world/level/levelgen/DensityFunction;"))
    private DensityFunction replaceFinalDensity(NoiseRouter router) {
        return NoiseSystemRegistry.get().createFinalDensity(router);
    }
}
