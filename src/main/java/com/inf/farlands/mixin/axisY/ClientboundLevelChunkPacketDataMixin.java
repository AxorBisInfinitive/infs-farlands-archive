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
        try {
            Map<Integer, LevelChunkSection> all = (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(chunk);
            int size = 5; // sectionCount varInt
            for (Map.Entry<Integer, LevelChunkSection> e : all.entrySet()) {
                size += 5 + e.getValue().getSerializedSize(); // sectionY varInt + data
            }
            return size;
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    @SuppressWarnings({ "null", "unchecked" })
    @Overwrite
    public static void extractChunkData(FriendlyByteBuf buffer, LevelChunk chunk) {
        try {
            Map<Integer, LevelChunkSection> all = (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(chunk);
            buffer.writeVarInt(all.size());
            for (Map.Entry<Integer, LevelChunkSection> e : all.entrySet()) {
                buffer.writeVarInt(e.getKey());
                e.getValue().write(buffer);
            }
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }
}
