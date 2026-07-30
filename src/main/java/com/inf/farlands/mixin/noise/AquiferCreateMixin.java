package com.inf.farlands.mixin.noise;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.blending.Blender;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Prevent Aquifer OOM / NegativeArraySize at extreme Y by returning
 * a disabled (noop) aquifer when minY is outside a reasonable range.
 */
@Mixin(Aquifer.class)
public class AquiferCreateMixin {

    @Overwrite
    public static Aquifer create(NoiseChunk noiseChunk, ChunkPos chunkPos, NoiseRouter noiseRouter,
            PositionalRandomFactory positionalRandomFactory, int minY, int height,
            Aquifer.FluidPicker fluidPicker) {
        if (minY > 1024 || minY < -1024) {
            return Aquifer.createDisabled(fluidPicker);
        }
        return new Aquifer.NoiseBasedAquifer(noiseChunk, chunkPos, noiseRouter, positionalRandomFactory,
                minY, height, fluidPicker);
    }
}
