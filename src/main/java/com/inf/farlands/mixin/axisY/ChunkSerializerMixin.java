package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Field;
import java.util.Map;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChunkSerializer.class)
public class ChunkSerializerMixin {

    private static final Field F_ALL_SECTIONS;
    private static final Field F_LHA;
    static {
        try {
            F_ALL_SECTIONS = ChunkAccess.class.getDeclaredField("allSections");
            F_ALL_SECTIONS.setAccessible(true);
            F_LHA = ChunkAccess.class.getDeclaredField("levelHeightAccessor");
            F_LHA.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Redirect(method = "write", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;"))
    @SuppressWarnings("unchecked")
    private static LevelChunkSection[] redirectGetSections(ChunkAccess chunk) {
        try {
            LevelHeightAccessor lha = (LevelHeightAccessor) F_LHA.get(chunk);
            Map<Integer, LevelChunkSection> all = (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(chunk);
            int min = chunk.getMinSection(), max = chunk.getMaxSection();
            LevelChunkSection[] arr = new LevelChunkSection[max - min];
            for (int i = min; i < max; i++) {
                LevelChunkSection s = all.get(i);
                if (s == null) {
                    s = chunk.getSection(lha.getSectionIndexFromSectionY(i));
                }
                arr[i - min] = s;
            }
            return arr;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** Convert byte Y to int Y when adding section entries to the list. */
    @Redirect(method = "write", at = @At(value = "INVOKE", target = "Lnet/minecraft/nbt/ListTag;add(Lnet/minecraft/nbt/Tag;)Z"))
    private static boolean redirectSectionAdd(ListTag list, Tag entry) {
        if (entry instanceof CompoundTag ct && ct.contains("Y", 1)) {
            int sectionY = ct.getByte("Y");
            ct.remove("Y");
            ct.putInt("Y", sectionY);
        }
        return list.add(entry);
    }

    /** Read int Y first (new format), fallback to byte Y (old format). */
    @Redirect(method = "read", at = @At(value = "INVOKE", target = "Lnet/minecraft/nbt/CompoundTag;getByte(Ljava/lang/String;)B"))
    private static byte redirectGetY(CompoundTag tag, String key) {
        if (tag.contains(key, 3)) {
            return (byte) tag.getInt(key);
        }
        return tag.getByte(key);
    }
}
