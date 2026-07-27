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
        LevelChunkSection[] sections = chunk.getSections();
        int size = 5;
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection s = sections[i];
            if (s != null) {
                size += 5 + s.getSerializedSize();
            }
        }
        return size;
    }

    @SuppressWarnings("null")
    @Overwrite
    public static void extractChunkData(FriendlyByteBuf buffer, LevelChunk chunk) {
        System.err.println("[axisY extractData] " + chunk.getClass().getSimpleName() + " sections.length=" + chunk.getSections().length);
        LevelChunkSection[] sections = chunk.getSections();
        int count = 0;
        for (LevelChunkSection s : sections) if (s != null) count++;
        buffer.writeVarInt(count);
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection s = sections[i];
            if (s != null) {
                buffer.writeVarInt(chunk.getSectionYFromSectionIndex(i));
                s.write(buffer);
            }
        }
    }
}
