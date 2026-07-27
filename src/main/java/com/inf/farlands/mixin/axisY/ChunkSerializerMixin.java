package com.inf.farlands.mixin.axisY;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.reflect.Field;
import java.util.Map;

@Mixin(ChunkSerializer.class)
public class ChunkSerializerMixin {

    private static final Field F_ALL_SECTIONS;
    static {
        try {
            F_ALL_SECTIONS = ChunkAccess.class.getDeclaredField("allSections");
            F_ALL_SECTIONS.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Redirect(
        method = "write",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;")
    )
    @SuppressWarnings("unchecked")
    private static LevelChunkSection[] redirectGetSections(ChunkAccess chunk) {
        try {
            Map<Integer, LevelChunkSection> all = (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(chunk);
            int min = chunk.getMinSection(), max = chunk.getMaxSection();
            LevelChunkSection[] arr = new LevelChunkSection[max - min];
            for (int i = min; i < max; i++) {
                arr[i - min] = all.get(i);
            }
            return arr;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
