package com.inf.farlands.mixin.threeInt;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ChunkGenerator;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChunkGenerator.class)
public class ChunkGeneratorMixin {

    @Redirect(
        method = "applyBiomeDecoration",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;")
    )
    private LevelChunkSection[] redirectGetSections(ChunkAccess chunkaccess) {
        LevelChunkSection[] raw = chunkaccess.getSections();
        // Filter nulls — null sections have no biomes to collect
        List<LevelChunkSection> nonNull = new ArrayList<>(raw.length);
        for (LevelChunkSection s : raw) {
            if (s != null) nonNull.add(s);
        }
        return nonNull.toArray(new LevelChunkSection[0]);
    }
}
