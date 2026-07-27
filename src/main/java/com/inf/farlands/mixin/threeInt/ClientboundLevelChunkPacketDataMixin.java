package com.inf.farlands.mixin.threeInt;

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
        int i = 0;
        LevelChunkSection dummy = null;
        for (LevelChunkSection s : chunk.getSections()) {
            if (s == null) {
                if (dummy == null) dummy = new LevelChunkSection(ChunkAccessMixin._getBiomeRegistry());
                s = dummy;
            }
            i += s.getSerializedSize();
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
            s.write(buffer);
        }
    }
}
