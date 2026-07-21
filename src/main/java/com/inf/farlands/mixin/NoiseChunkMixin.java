package com.inf.farlands.mixin;

import com.inf.farlands.Config;
import com.inf.farlands.terrain.BetaTerrain;
import com.inf.farlands.terrain.BetaTerrainFormula;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {

    @Redirect(
        method = "getInterpolatedState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/NoiseChunk$BlockStateFiller;calculate(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)Lnet/minecraft/world/level/block/state/BlockState;"
        )
    )
    private BlockState overrideBeta(NoiseChunk.BlockStateFiller rule, DensityFunction.FunctionContext context) {
        BlockState original = rule.calculate(context);
        if (!Config.betaTerrain) return original;
        if (BetaTerrain.get() == null) return original;

        NoiseChunk nc = (NoiseChunk) context;
        int y = nc.blockY();
        if (y < 0) return original;

        int x = nc.blockX();
        int z = nc.blockZ();
        double d = BetaTerrainFormula.density(x, y, z, BetaTerrain.get());

        if (d > 0.0) return Blocks.STONE.defaultBlockState();
        if (original == null) return Blocks.AIR.defaultBlockState();

        FluidState fluid = original.getFluidState();
        return fluid.isEmpty()
            ? Blocks.AIR.defaultBlockState()
            : fluid.createLegacyBlock();
    }
}
