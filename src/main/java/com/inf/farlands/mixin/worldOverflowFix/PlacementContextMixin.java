package com.inf.farlands.mixin.worldOverflowFix;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacementContext;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(PlacementContext.class)
public class PlacementContextMixin {

    @Overwrite
    public CarvingMask getCarvingMask(ChunkPos chunkPos, GenerationStep.Carving step) {
        ChunkAccess chunk = ((PlacementContext) (Object) this).getLevel()
                .getChunk(chunkPos.x, chunkPos.z);
        if (chunk instanceof ProtoChunk pc) {
            return pc.getOrCreateCarvingMask(step);
        }
        // LevelChunk: create a permissive mask (all positions allowed)
        return new CarvingMask(chunk.getHeight(), chunk.getMinBuildHeight());
    }
}
