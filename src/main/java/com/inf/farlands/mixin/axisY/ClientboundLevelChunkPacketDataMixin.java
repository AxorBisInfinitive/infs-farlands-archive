package com.inf.farlands.mixin.axisY;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import java.lang.reflect.Field;
import java.util.Map;

@Mixin(ClientboundLevelChunkPacketData.class)
public class ClientboundLevelChunkPacketDataMixin {

    private static final Field F_ALL_SECTIONS;
    static {
        try {
            F_ALL_SECTIONS = ChunkAccess.class.getDeclaredField("allSections");
            F_ALL_SECTIONS.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    @Overwrite
    private static int calculateChunkSize(LevelChunk chunk) {
        LevelChunkSection[] window = chunk.getSections();
        int size = 5; // sectionCount varInt
        for (int i = 0; i < window.length; i++) {
            LevelChunkSection s = window[i];
            if (s != null) {
                size += 5 + s.getSerializedSize();
            }
        }
        return size;
    }

    @SuppressWarnings({ "null", "unchecked" })
    @Overwrite
    public static void extractChunkData(FriendlyByteBuf buffer, LevelChunk chunk) {
        try {
            LevelChunkSection[] window = chunk.getSections();
            buffer.writeVarInt(window.length);
            for (int i = 0; i < window.length; i++) {
                LevelChunkSection s = window[i];
                if (s != null) {
                    buffer.writeVarInt(chunk.getSectionYFromSectionIndex(i));
                    s.write(buffer);
                }
            }
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }
}
