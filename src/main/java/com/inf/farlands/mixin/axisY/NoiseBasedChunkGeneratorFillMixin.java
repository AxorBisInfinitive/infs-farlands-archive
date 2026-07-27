package com.inf.farlands.mixin.axisY;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.inf.farlands.HashUtil;

import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;

import java.lang.reflect.Field;

@Mixin(NoiseBasedChunkGenerator.class)
public class NoiseBasedChunkGeneratorFillMixin {

    private static final Field F_CACHED_BIOME_REGISTRY;
    static {
        try {
            F_CACHED_BIOME_REGISTRY = ChunkAccess.class.getDeclaredField("cachedBiomeRegistry");
            F_CACHED_BIOME_REGISTRY.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Registry<Biome> getBiomeRegistry() {
        try {
            return (Registry<Biome>) F_CACHED_BIOME_REGISTRY.get(null);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("null")
    private static final ThreadLocal<LevelChunkSection> DUMMY = ThreadLocal
            .withInitial(() -> new LevelChunkSection(getBiomeRegistry()));

    @Redirect(method = "doFill", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getSection(I)Lnet/minecraft/world/level/chunk/LevelChunkSection;"))
    private LevelChunkSection redirectGetSection(ChunkAccess chunk, int index) {
        int sectionY = chunk.getSectionYFromSectionIndex(index);
        int worldMin = chunk.getMinSection(), worldMax = chunk.getMaxSection() - 1;
        long key = chunk.getPos().toLong();
        int[] range = HashUtil.chunkRanges.get(key);
        if (range != null) {
            if (sectionY >= range[0] && sectionY <= range[1]) {
                return chunk.getSection(index);
            }
            return DUMMY.get();
        }
        // No player range: generate within world height, capped at 128 sections
        if (sectionY >= worldMin && sectionY < worldMin + 128) {
            return chunk.getSection(index);
        }
        return DUMMY.get();
    }
}
