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
        try {
            F_WINDOW_SECTIONS = Class.forName("com.inf.farlands.mixin.axisY.ChunkAccessMixin").getDeclaredField("windowSections");
            F_WINDOW_SECTIONS.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Overwrite
    private static int calculateChunkSize(LevelChunk chunk) {
        try {
            LevelChunkSection[] w = (LevelChunkSection[]) F_WINDOW_SECTIONS.get(chunk);
            int size = 5; // sectionCount varInt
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

    @SuppressWarnings("null")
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
