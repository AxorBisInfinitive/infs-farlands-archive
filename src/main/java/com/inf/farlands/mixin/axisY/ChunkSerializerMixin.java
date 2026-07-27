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

    private static final Field ALL_SECTIONS_FIELD;
    static {
        try {
            ALL_SECTIONS_FIELD = ChunkAccess.class.getDeclaredField("allSections");
            ALL_SECTIONS_FIELD.setAccessible(true);
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    @SuppressWarnings("unchecked")
    private static Map<Integer, LevelChunkSection> getAllSections(ChunkAccess chunk) {
        try { return (Map<Integer, LevelChunkSection>) ALL_SECTIONS_FIELD.get(chunk); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    @Redirect(method = "write", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;"))
    private static LevelChunkSection[] redirectGetSections(ChunkAccess chunk) {
        Map<Integer, LevelChunkSection> all = getAllSections(chunk);
        int min = chunk.getMinSection(), max = chunk.getMaxSection();
        LevelChunkSection[] arr = new LevelChunkSection[max - min];
        for (int i = min; i < max; i++) arr[i - min] = all.get(i);
        return arr;
    }
}
