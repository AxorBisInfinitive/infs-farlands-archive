package com.inf.farlands.mixin.threeInt;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(ClientboundChunksBiomesPacket.ChunkBiomeData.class)
public class ClientboundChunksBiomesPacketMixin {

    private static net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome> getBiomeRegistry() {
        try {
            java.lang.reflect.Field f = ChunkAccess.class.getDeclaredField("cachedBiomeRegistry");
            f.setAccessible(true);
            @SuppressWarnings("unchecked")
            net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome> r =
                (net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome>) f.get(null);
            return r;
        } catch (Exception e) {
            throw new RuntimeException("Cannot access cachedBiomeRegistry", e);
        }
    }

    @Overwrite
    private static int calculateChunkSize(LevelChunk chunk) {
        int i = 0;
        LevelChunkSection dummy = null;
        for (LevelChunkSection s : chunk.getSections()) {
            if (s == null) {
                if (dummy == null) dummy = new LevelChunkSection(getBiomeRegistry());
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
                if (dummy == null) dummy = new LevelChunkSection(getBiomeRegistry());
                s = dummy;
            }
            s.getBiomes().write(buffer);
        }
    }
}
