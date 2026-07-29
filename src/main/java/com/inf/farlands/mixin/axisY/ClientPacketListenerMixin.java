package com.inf.farlands.mixin.axisY;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.lighting.LevelLightEngine;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {

    @Shadow
    private net.minecraft.client.multiplayer.ClientLevel level;

    @Shadow
    private net.minecraft.client.Minecraft minecraft;

    /**
     * Fix: iterate each chunk's actual window sections instead of
     * level.getMinSection()..getMaxSection(). At ±2.14B the chunk's
     * sections are at Y ~134M, not -4..19.
     */
    @SuppressWarnings("null")
    @Overwrite
    public void handleChunksBiomes(ClientboundChunksBiomesPacket packet) {
        net.minecraft.network.protocol.PacketUtils.ensureRunningOnSameThread(packet, (ClientPacketListener)(Object)this, this.minecraft);

        for (ClientboundChunksBiomesPacket.ChunkBiomeData data : packet.chunkBiomeData()) {
            this.level
                .getChunkSource()
                .replaceBiomes(data.pos().x, data.pos().z, data.getReadBuffer());
        }

        for (ClientboundChunksBiomesPacket.ChunkBiomeData data : packet.chunkBiomeData()) {
            this.level.onChunkLoaded(new ChunkPos(data.pos().x, data.pos().z));
        }

        for (ClientboundChunksBiomesPacket.ChunkBiomeData data : packet.chunkBiomeData()) {
            for (int i = -1; i <= 1; i++) {
                for (int j = -1; j <= 1; j++) {
                    ChunkAccess ca = this.level.getChunkSource().getChunk(
                        data.pos().x + i, data.pos().z + j, ChunkStatus.FULL, false);
                    if (ca instanceof LevelChunk c) {
                        LevelChunkSection[] secs = c.getSections();
                        for (int k = 0; k < secs.length; k++) {
                            int sectionY = c.getSectionYFromSectionIndex(k);
                            this.minecraft.levelRenderer.setSectionDirty(
                                data.pos().x + i, sectionY, data.pos().z + j);
                        }
                    }
                }
            }
        }
    }

    /**
     * Fix: use chunk.getSectionYFromSectionIndex(i) instead of
     * level.getSectionYFromSectionIndex(i). The level method returns
     * i + getMinSection() which ignores axisY window offset.
     */
    @SuppressWarnings("null")
    @Overwrite
    private void enableChunkLight(LevelChunk chunk, int x, int z) {
        LevelLightEngine lightEngine = this.level.getChunkSource().getLightEngine();
        LevelChunkSection[] sections = chunk.getSections();
        ChunkPos chunkPos = chunk.getPos();

        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            int sectionY = chunk.getSectionYFromSectionIndex(i);
            lightEngine.updateSectionStatus(SectionPos.of(chunkPos, sectionY), section.hasOnlyAir());
            this.level.setSectionDirtyWithNeighbors(x, sectionY, z);
        }
    }
}
