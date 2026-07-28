package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Field;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(ClientboundChunksBiomesPacket.ChunkBiomeData.class)
public class ClientboundChunksBiomesPacket$ChunkBiomeDataMixin {

    private static final Field F_WINDOW_MIN_Y;
    static {
        Field f = null;
        try {
            for (Field ff : ChunkAccess.class.getDeclaredFields()) {
                if (ff.getName().endsWith("windowMinY")) {
                    f = ff;
                    break;
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        if (f == null)
            throw new RuntimeException("windowMinY field not found");
        f.setAccessible(true);
        F_WINDOW_MIN_Y = f;
    }

    @Overwrite
    private static int calculateChunkSize(LevelChunk chunk) {
        int size = 5;
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection s = sections[i];
            if (s != null) {
                size += 5;
                size += s.getBiomes().getSerializedSize();
            }
        }
        return size;
    }

    @Overwrite
    public static void extractChunkData(FriendlyByteBuf buffer, LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        int count = 0;
        for (LevelChunkSection s : sections) if (s != null) count++;
        buffer.writeVarInt(count);
        int minY;
        try {
            minY = F_WINDOW_MIN_Y.getInt(chunk);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection s = sections[i];
            if (s != null) {
                buffer.writeVarInt(minY + i);
                s.getBiomes().write(buffer);
            }
        }
    }
}
