package com.inf.farlands.mixin.placement;

import com.inf.farlands.CarvingMaskStorage;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacementContext;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * PlacementContext.getCarvingMask 适配：vanilla 硬编码 {@code ((ProtoChunk) level.getChunk(...))}
 * ——mod 短路后 chunk 是 LevelChunk（无 ProtoChunk 的 carvingMasks 字段）→ ClassCastException
 * （CarvingMaskPlacement 洞穴内放矿的必经路径）。
 *
 * 改走 {@link CarvingMaskStorage} 接口（ChunkAccessMixin 注入，LevelChunk/ProtoChunk 均实现）——
 * vanilla 管线（ProtoChunk 也是 ChunkAccess，接口已注入）同样兼容，零行为变化。
 */
@Mixin(PlacementContext.class)
public abstract class PlacementContextMixin {

    @Shadow
    private WorldGenLevel level;

    @Overwrite
    public CarvingMask getCarvingMask(ChunkPos chunkPos, GenerationStep.Carving step) {
        return ((CarvingMaskStorage) this.level.getChunk(chunkPos.x, chunkPos.z)).getOrCreateCarvingMask(step);
    }
}
