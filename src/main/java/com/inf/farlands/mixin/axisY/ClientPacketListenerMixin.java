package com.inf.farlands.mixin.axisY;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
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

    /**
     * Fix: iterate each chunk's actual window sections instead of
     * level.getMinSection()..getMaxSection(). At ±2.14B the chunk's
     * sections are at Y ~134M, not -4..19.
     */
    @SuppressWarnings("null")
    @Overwrite
    public void handleChunksBiomes(ClientboundChunksBiomesPacket packet) {
        net.minecraft.network.protocol.PacketUtils.ensureRunningOnSameThread(packet, (ClientPacketListener)(Object)this, Minecraft.getInstance());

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
                            Minecraft.getInstance().levelRenderer.setSectionDirty(
                                data.pos().x + i, sectionY, data.pos().z + j);
                        }
                    }
                }
            }
        }
    }

    /**
     * Fix: capture chunk section Ys before drop, then clean light
     * data for actual sections instead of level min/max range.
     * At ±2.14B chunk sections are at Y ~134M, not -4..19.
     */
    @SuppressWarnings("null")
    @Overwrite
    public void handleForgetLevelChunk(ClientboundForgetLevelChunkPacket packet) {
        net.minecraft.network.protocol.PacketUtils.ensureRunningOnSameThread(packet, (ClientPacketListener)(Object)this, Minecraft.getInstance());
        ChunkPos cpos = packet.pos();

        int[] sectionYs = null;
        ChunkAccess ca = this.level.getChunkSource().getChunk(cpos.x, cpos.z, ChunkStatus.FULL, false);
        if (ca instanceof LevelChunk c) {
            LevelChunkSection[] secs = c.getSections();
            sectionYs = new int[secs.length];
            for (int i = 0; i < secs.length; i++) {
                sectionYs[i] = c.getSectionYFromSectionIndex(i);
            }
        }
        final int[] ys = sectionYs;

        this.level.getChunkSource().drop(cpos);

        this.level.queueLightUpdate(() -> {
            LevelLightEngine le = this.level.getLightEngine();
            le.setLightEnabled(cpos, false);
            if (ys != null) {
                for (int sy : ys) {
                    le.queueSectionData(LightLayer.BLOCK, SectionPos.of(cpos, sy), null);
                    le.queueSectionData(LightLayer.SKY, SectionPos.of(cpos, sy), null);
                }
                for (int sy : ys) {
                    le.updateSectionStatus(SectionPos.of(cpos, sy), true);
                }
            } else {
                for (int i = le.getMinLightSection(); i < le.getMaxLightSection(); i++) {
                    le.queueSectionData(LightLayer.BLOCK, SectionPos.of(cpos, i), null);
                    le.queueSectionData(LightLayer.SKY, SectionPos.of(cpos, i), null);
                }
                for (int j = this.level.getMinSection(); j < this.level.getMaxSection(); j++) {
                    le.updateSectionStatus(SectionPos.of(cpos, j), true);
                }
            }
        });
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

            if (chunkPos.x == 0 && chunkPos.z == 0 && sectionY == 4) {
                int cnt = 0;
                for (int bx = 0; bx < 16; bx++)
                    for (int by = 0; by < 16; by++)
                        for (int bz = 0; bz < 16; bz++)
                            if (!section.getBlockState(bx, by, bz).isAir()) cnt++;
                com.inf.farlands.InfFarlands.LOGGER.warn("[ENABLE-LIGHT] chunk=[0,0] sy=4 hasAir={} nonAirBlocks={}",
                        section.hasOnlyAir(), cnt);
            }
        }
    }
}
