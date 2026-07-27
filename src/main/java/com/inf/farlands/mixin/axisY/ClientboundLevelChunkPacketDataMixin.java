package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Field;
import java.util.Map;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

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
    private static Map<Integer, LevelChunkSection> getAllSections(LevelChunk chunk) {
        try {
            return (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(chunk);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Overwrite
    private static int calculateChunkSize(LevelChunk chunk) {
        int i = 5; // varInt for section count
        for (Map.Entry<Integer, LevelChunkSection> e : getAllSections(chunk).entrySet()) {
            i += 5; // varInt for sectionY
            i += e.getValue().getSerializedSize();
        }
        return i;
    }

    @SuppressWarnings("null")
    @Overwrite
    public static void extractChunkData(FriendlyByteBuf buffer, LevelChunk chunk) {
        Map<Integer, LevelChunkSection> all = getAllSections(chunk);
        buffer.writeVarInt(all.size());
        for (Map.Entry<Integer, LevelChunkSection> e : all.entrySet()) {
            buffer.writeVarInt(e.getKey());
            e.getValue().write(buffer);
        }
    }
}
