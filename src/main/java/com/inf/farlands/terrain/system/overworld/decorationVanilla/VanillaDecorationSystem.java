package com.inf.farlands.terrain.system.overworld.decorationVanilla;

import com.inf.farlands.terrain.DecorationSystem;
import com.inf.farlands.terrain.decorated.FarLandsGenRegion;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;

/**
 * vanilla 1.21.1 主世界地物装饰系统：biome json 的 11 个 Decoration step feature 列表
 * （树/花/草/矿/洞穴植物等），复用 vanilla Feature/ConfiguredFeature/PlacedFeature 注册表。
 *
 * <p>执行：构造 FarLandsGenRegion（WorldGenLevel 实现，替代 vanilla WorldGenRegion——
 * mod 短路后无 StaticCache2D/ChunkStatus 依赖树）→ 调 ChunkGenerator.applyBiomeDecoration
 * （mod ChunkGeneratorMixin @Overwrite 复刻版，getAllSections 收集 3×3 biome）。邻域依赖
 * （±1 全 CARVERS）由 DecorationFiller.neighborsReady 在调用前保证。
 *
 * <p>Y 语义：feature 起点 blockY 恒 -64（SectionPos.of(chunk, minSection=-4).origin()），
 * 实际位置由 placement modifier 决定（地表植被经高度图 getHeight、矿石用配置绝对 Y 范围）
 * ——极端 Y 纯空气不放置（目标检查失败），极端 Y 玩家建的地表（泥土/草）可承载地表植被。
 *
 * <p>无状态：全部局部构造（FarLandsGenRegion/WorldgenRandom），单例共享安全。
 */
public final class VanillaDecorationSystem implements DecorationSystem {

    @Override
    public void applyDecorations(ServerLevel level, ChunkAccess chunk) {
        // applyBiomeDecoration 不构造 NoiseChunk——个别 feature 内部可能用 generator/randomState，
        // 保守按维度 set（同 SURFACE/CARVER 模式，无害）
        com.inf.farlands.terrain.noisefiller.NoiseFillerContext.set(
                com.inf.farlands.terrain.noisefiller.NoiseFillerContext.TerrainDimension.OVERWORLD);
        try {
            FarLandsGenRegion region = new FarLandsGenRegion(level, chunk);
            ChunkGenerator generator = level.getChunkSource().getGenerator();
            // 用 ServerLevel 的 structureManager（mod 无结构系统，STRUCTURE_STARTS 短路，
            // startsForStructure 返回空；forWorldGenRegion 需要 WorldGenRegion 类型不可用）
            StructureManager structureManager = level.structureManager();
            generator.applyBiomeDecoration(region, chunk, structureManager);
        } finally {
            com.inf.farlands.terrain.noisefiller.NoiseFillerContext.clear();
        }
    }
}
