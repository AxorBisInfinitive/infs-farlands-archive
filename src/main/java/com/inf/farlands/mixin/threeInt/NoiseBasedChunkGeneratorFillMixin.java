package com.inf.farlands.mixin.threeInt;

import java.util.Set;

import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.google.common.collect.Sets;
import com.inf.farlands.HashUtil;

@Mixin(NoiseBasedChunkGenerator.class)
public class NoiseBasedChunkGeneratorFillMixin {

    @Redirect(
        method = "fillFromNoise",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getSection(I)Lnet/minecraft/world/level/chunk/LevelChunkSection;")
    )
    private LevelChunkSection redirectGetSectionForFill(ChunkAccess chunk, int index) {
        int sectionY = chunk.getSectionYFromSectionIndex(index);
        long key = chunk.getPos().toLong();
        int[] range = HashUtil.chunkRanges.get(key);
        if (range != null && sectionY >= range[0] && sectionY <= range[1]) {
            LevelChunkSection s = chunk.getSection(index);
            if (s == null) {
                s = new LevelChunkSection(
                    chunk.getLevel().registryAccess()
                        .registryOrThrow(net.minecraft.core.registries.Registries.BIOME)
                );
                // Put into allSections via reflection
                try {
                    java.lang.reflect.Field f = ChunkAccess.class.getDeclaredField("allSections");
                    f.setAccessible(true);
                    @SuppressWarnings("unchecked")
                    java.util.Map<Integer, LevelChunkSection> all =
                        (java.util.Map<Integer, LevelChunkSection>) f.get(chunk);
                    all.put(sectionY, s);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
            return s;
        }
        return null; // outside Y range — skip
    }

    @Redirect(
        method = "fillFromNoise",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;acquire()V")
    )
    private void redirectAcquire(LevelChunkSection section) {
        if (section != null) section.acquire();
    }

    @Redirect(
        method = "fillFromNoise",
        at = @At(value = "INVOKE", target = "Ljava/util/Set;add(Ljava/lang/Object;)Z")
    )
    private boolean redirectSetAdd(Set<LevelChunkSection> set, LevelChunkSection section) {
        if (section != null) return set.add(section);
        return false;
    }

    @Redirect(
        method = "fillFromNoise",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;release()V")
    )
    private void redirectRelease(LevelChunkSection section) {
        if (section != null) section.release();
    }
}
