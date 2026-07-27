package com.inf.farlands.mixin.axisY;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(ClientboundChunksBiomesPacket.ChunkBiomeData.class)
public class ClientboundChunksBiomesPacket$ChunkBiomeDataMixin {

    @Overwrite
    private static int calculateChunkSize(LevelChunk chunk) {
        int i = 0;
        for (LevelChunkSection s : chunk.getSections()) {
            if (s != null) {
                i += s.getBiomes().getSerializedSize();
            }
        }
        return i;
    }

    @SuppressWarnings("null")
    @Overwrite
    public static void extractChunkData(FriendlyByteBuf buffer, LevelChunk chunk) {
        for (LevelChunkSection s : chunk.getSections()) {
            if (s != null) {
                s.getBiomes().write(buffer);
            }
        }
    }
}
