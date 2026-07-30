package com.inf.farlands.mixin.noise;

import java.lang.reflect.Constructor;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.blending.Blender;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(Aquifer.class)
public class AquiferCreateMixin {

    private static final Constructor<?> CTOR_NOISE_BASED_AQUIFER;
    static {
        try {
            CTOR_NOISE_BASED_AQUIFER = Aquifer.NoiseBasedAquifer.class.getDeclaredConstructor(
                    NoiseChunk.class, ChunkPos.class, NoiseRouter.class,
                    PositionalRandomFactory.class, int.class, int.class,
                    Aquifer.FluidPicker.class);
            CTOR_NOISE_BASED_AQUIFER.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Overwrite
    public static Aquifer create(NoiseChunk noiseChunk, ChunkPos chunkPos, NoiseRouter noiseRouter,
            PositionalRandomFactory positionalRandomFactory, int minY, int height,
            Aquifer.FluidPicker fluidPicker) {
        if (minY > 1024 || minY < -1024) {
            return Aquifer.createDisabled(fluidPicker);
        }
        try {
            return (Aquifer) CTOR_NOISE_BASED_AQUIFER.newInstance(noiseChunk, chunkPos, noiseRouter,
                    positionalRandomFactory, minY, height, fluidPicker);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
