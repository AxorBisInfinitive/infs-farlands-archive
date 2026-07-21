package com.inf.farlands.mixin;

import com.inf.farlands.Config;
import com.inf.farlands.terrain.BetaDensityFunction;
import java.util.Collections;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {

    @Unique
    private static final ThreadLocal<ChunkAccess> CURRENT_CHUNK = new ThreadLocal<>();

    public static ChunkAccess getCurrentChunk() { return CURRENT_CHUNK.get(); }
    public static void setCurrentChunk(ChunkAccess c) { CURRENT_CHUNK.set(c); }

    @Shadow
    protected abstract DensityFunction wrap(DensityFunction df);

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
        BetaDensityFunction df = new BetaDensityFunction();
        return df;
    }
}
