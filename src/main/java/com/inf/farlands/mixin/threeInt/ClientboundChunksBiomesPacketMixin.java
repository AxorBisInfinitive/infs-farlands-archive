package com.inf.farlands.mixin.threeInt;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(ClientboundChunksBiomesPacket.ChunkBiomeData.class)
public class ClientboundChunksBiomesPacketMixin {

    @Overwrite
    private static int calculateChunkSize(LevelChunk chunk) {
        int i = 0;
        LevelChunkSection dummy = null;
        for (LevelChunkSection s : chunk.getSections()) {
            if (s == null) {
                if (dummy == null) dummy = new LevelChunkSection(ChunkAccessMixin._getBiomeRegistry());
                s = dummy;
            }
            i += s.getBiomes().getSerializedSize();
        }
        return i;
    }

    @Overwrite
    public static void extractChunkData(FriendlyByteBuf buffer, LevelChunk chunk) {
        LevelChunkSection dummy = null;
        for (LevelChunkSection s : chunk.getSections()) {
            if (s == null) {
                if (dummy == null) dummy = new LevelChunkSection(ChunkAccessMixin._getBiomeRegistry());
                s = dummy;
            }
            s.getBiomes().write(buffer);
        }
    }
}
