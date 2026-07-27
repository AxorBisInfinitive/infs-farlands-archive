package com.inf.farlands.mixin.axisY;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import java.lang.reflect.Field;

@Mixin(ClientboundLevelChunkPacketData.class)
public class ClientboundLevelChunkPacketDataMixin {

    private static final Field F_WINDOW_SECTIONS;
    static {
        Field f = null;
        try {
            for (Field ff : ChunkAccess.class.getDeclaredFields()) {
                if (ff.getName().endsWith("windowSections")) {
                    f = ff;
                    break;
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        if (f == null) throw new RuntimeException("windowSections field not found");
        f.setAccessible(true);
        F_WINDOW_SECTIONS = f;
    }

    @Overwrite
    private static int calculateChunkSize(LevelChunk chunk) {
        try {
            LevelChunkSection[] w = (LevelChunkSection[]) F_WINDOW_SECTIONS.get(chunk);
            int size = 5;
            for (int i = 0; i < w.length; i++) {
                LevelChunkSection s = w[i];
                if (s != null) {
                    size += 5 + s.getSerializedSize();
                }
            }
            return size;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Overwrite
    public static void extractChunkData(FriendlyByteBuf buffer, LevelChunk chunk) {
        try {
            LevelChunkSection[] w = (LevelChunkSection[]) F_WINDOW_SECTIONS.get(chunk);
            int count = 0;
            for (LevelChunkSection s : w) if (s != null) count++;
            buffer.writeVarInt(count);
            for (int i = 0; i < w.length; i++) {
                LevelChunkSection s = w[i];
                if (s != null) {
                    buffer.writeVarInt(chunk.getSectionYFromSectionIndex(i));
                    s.write(buffer);
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
