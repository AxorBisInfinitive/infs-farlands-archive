package com.inf.farlands.mixin.axisY;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(ClientboundLevelChunkPacketData.class)
public class ClientboundLevelChunkPacketDataMixin {

    @Overwrite
    private static int calculateChunkSize(LevelChunk chunk) {
        int size = 5; // sectionCount varInt max
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection s = sections[i];
            if (s != null) {
                size += 5; // sectionY varInt max
                size += s.getSerializedSize();
            }
        }
        return size;
    }

    @SuppressWarnings("null")
    @Overwrite
    public static void extractChunkData(FriendlyByteBuf buffer, LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        int count = 0;
        for (LevelChunkSection s : sections) if (s != null) count++;
        System.err.println("[axisY extractData] sections.length=" + sections.length + " count=" + count);
        buffer.writeVarInt(count);
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection s = sections[i];
            if (s != null) {
                int sectionY = chunk.getSectionYFromSectionIndex(i);
                buffer.writeVarInt(sectionY);
                s.write(buffer);
            }
        }
    }
}
