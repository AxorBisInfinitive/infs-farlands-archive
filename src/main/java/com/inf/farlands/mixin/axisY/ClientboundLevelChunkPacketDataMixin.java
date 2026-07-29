package com.inf.farlands.mixin.axisY;

import com.inf.farlands.InfFarlands;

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

    private static final Field F_WINDOW_MIN_Y;
    static {
        Field f = null;
        Field my = null;
        try {
            for (Field ff : ChunkAccess.class.getDeclaredFields()) {
                if (ff.getName().endsWith("windowSections")) {
                    f = ff;
                }
                if (ff.getName().endsWith("windowMinY")) {
                    my = ff;
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        if (f == null) {
            throw new RuntimeException("windowSections field not found");
        }
        if (my == null) {
            throw new RuntimeException("windowMinY field not found");
        }
        f.setAccessible(true);
        my.setAccessible(true);
        F_WINDOW_MIN_Y = my;
    }

    @Overwrite
    private static int calculateChunkSize(LevelChunk chunk) {
        int i = 5;
        for (LevelChunkSection s : chunk.getSections()) {
            i += 5 + s.getSerializedSize();
        }
        return i;
    }

    private static int logCount;

    @Overwrite
    public static void extractChunkData(FriendlyByteBuf buffer, LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        buffer.writeVarInt(sections.length);
        int minY;
        try {
            minY = F_WINDOW_MIN_Y.getInt(chunk);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        if (logCount++ < 10) {
            InfFarlands.LOGGER.info("extractChunkData count={} minY={} chunk={}", sections.length, minY, chunk.getPos());
        }
        for (int i = 0; i < sections.length; i++) {
            buffer.writeVarInt(minY + i);
            sections[i].write(buffer);
        }
    }
}
