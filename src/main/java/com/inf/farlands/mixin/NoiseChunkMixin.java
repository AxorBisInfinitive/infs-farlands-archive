package com.inf.farlands.mixin;

import com.inf.farlands.Config;
import com.inf.farlands.terrain.BetaDensityFunction;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {

    // Replace initialDensityWithoutJaggedness instead of finalDensity
    // so vanilla post-processing (jaggedness, aquifers, surface builder)
    // still runs on top of beta terrain, preserving water body placement.
    @Redirect(
        method = "<init>",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;initialDensityWithoutJaggedness()Lnet/minecraft/world/level/levelgen/DensityFunction;"
        )
    )
    private DensityFunction replaceInitialDensity(NoiseRouter router) {
        DensityFunction original = router.initialDensityWithoutJaggedness();
        if (!Config.betaTerrain) return original;
        return new BetaDensityFunction();
    }
}
