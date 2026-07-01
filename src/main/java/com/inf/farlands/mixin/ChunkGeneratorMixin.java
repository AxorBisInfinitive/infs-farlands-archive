package com.inf.farlands.mixin;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(ChunkGenerator.class)
public class ChunkGeneratorMixin {

    @Overwrite
    public void createReferences(
        Object level,
        Object structureManager,
        ChunkAccess chunk
    ) {}
}
