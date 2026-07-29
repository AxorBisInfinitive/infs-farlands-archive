package com.inf.farlands.mixin.axisY;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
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
     * Fix: use chunk.getSectionYFromSectionIndex(i) instead of
     * level.getSectionYFromSectionIndex(i). The level method returns
     * i + getMinSection() which ignores axisY window offset.
     *
     * Also: use setSectionDirty (single section) instead of
     * setSectionDirtyWithNeighbors (27 sections). Y repacketing
     * doesn't change section data — neighbors don't need recompile.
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
            this.minecraft.levelRenderer.setSectionDirty(x, sectionY, z);
        }
    }
}
