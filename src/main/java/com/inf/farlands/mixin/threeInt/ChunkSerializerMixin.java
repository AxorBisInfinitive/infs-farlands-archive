package com.inf.farlands.mixin.threeInt;

import java.util.Map;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChunkSerializer.class)
public class ChunkSerializerMixin {

    @SuppressWarnings("unchecked")
    private static Map<Integer, LevelChunkSection> getAllSections(ChunkAccess chunk) {
        try {
            java.lang.reflect.Field f = ChunkAccess.class.getDeclaredField("allSections");
            f.setAccessible(true);
            return (Map<Integer, LevelChunkSection>) f.get(chunk);
        } catch (Exception e) {
            throw new RuntimeException("Cannot access allSections", e);
        }
    }

    @Redirect(
        method = "write",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;")
    )
    private static LevelChunkSection[] redirectGetSections(ChunkAccess chunk) {
        Map<Integer, LevelChunkSection> all = getAllSections(chunk);
        int minSection = chunk.getMinSection();
        int maxSection = chunk.getMaxSection();
        int count = maxSection - minSection;
        LevelChunkSection[] arr = new LevelChunkSection[count];
        for (int i = minSection; i < maxSection; i++) {
            arr[i - minSection] = all.get(i);
        }
        return arr;
    }
}
