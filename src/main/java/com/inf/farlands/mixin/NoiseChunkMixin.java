package com.inf.farlands.mixin;

import com.inf.farlands.Config;
import com.inf.farlands.terrain.BetaTerrain;
import com.inf.farlands.terrain.BetaTerrainFormula;
import com.inf.farlands.terrain.BetaTerrainNoise;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {

    @ModifyVariable(method = "getInterpolatedState", at = @At("TAIL"))
    private BlockState overrideBeta(BlockState original) {
        if (!Config.betaTerrain) return original;
        BetaTerrainNoise noise = BetaTerrain.get();
        if (noise == null) return original;

        int y = ((NoiseChunk) (Object) this).blockY();
        if (y < 0) return original;

        int x = ((NoiseChunk) (Object) this).blockX();
        int z = ((NoiseChunk) (Object) this).blockZ();
        double d = BetaTerrainFormula.density(x, y, z, noise);

        if (d > 0.0) return Blocks.STONE.defaultBlockState();

        FluidState fluid = original.getFluidState();
        return fluid.isEmpty()
            ? Blocks.AIR.defaultBlockState()
            : fluid.createLegacyBlock();
    }
}
