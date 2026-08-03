package com.inf.farlands.mixin.axisY;

import com.inf.farlands.WindowedChunk;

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
        int i = 5;
        for (LevelChunkSection s : chunk.getSections()) {
            i += 5 + s.getSerializedSize();
        }
        return i;
    }

    @Overwrite
    public static void extractChunkData(FriendlyByteBuf buffer, LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        buffer.writeVarInt(sections.length);
        int minY = ((WindowedChunk) chunk).getWindowMinY();
        for (int i = 0; i < sections.length; i++) {
            buffer.writeVarInt(minY + i);
            sections[i].write(buffer);
        }
    }
}
