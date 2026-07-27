package com.inf.farlands.mixin.axisY;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import java.lang.reflect.Field;

@Mixin(ClientboundChunksBiomesPacket.ChunkBiomeData.class)
public class ClientboundChunksBiomesPacketMixin {

    private static final Field CACHED_BIOME_REGISTRY_FIELD;
    static {
        try {
            CACHED_BIOME_REGISTRY_FIELD = ChunkAccess.class.getDeclaredField("cachedBiomeRegistry");
            CACHED_BIOME_REGISTRY_FIELD.setAccessible(true);
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    @SuppressWarnings("unchecked")
    private static net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome> getBiomeRegistry() {
        try { return (net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome>) CACHED_BIOME_REGISTRY_FIELD.get(null); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    @Overwrite
    private static int calculateChunkSize(LevelChunk chunk) {
        int i = 0;
        LevelChunkSection dummy = null;
        for (LevelChunkSection s : chunk.getSections()) {
            if (s == null) { if (dummy == null) dummy = new LevelChunkSection(getBiomeRegistry()); s = dummy; }
            i += s.getBiomes().getSerializedSize();
        }
        return i;
    }

    @Overwrite
    public static void extractChunkData(FriendlyByteBuf buffer, LevelChunk chunk) {
        LevelChunkSection dummy = null;
        for (LevelChunkSection s : chunk.getSections()) {
            if (s == null) { if (dummy == null) dummy = new LevelChunkSection(getBiomeRegistry()); s = dummy; }
            s.getBiomes().write(buffer);
        }
    }
}
