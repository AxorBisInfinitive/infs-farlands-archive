package com.inf.farlands.terrain.system.theEnd.decorationVanilla;

import com.inf.farlands.terrain.DecorationSystem;
import com.inf.farlands.terrain.decorated.FarLandsGenRegion;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;

/**
 * vanilla 1.21.1 末地地物装饰系统：末地 biome 的 feature 列表（紫颂植物/末地石平台等），
 * 复用 vanilla Feature/PlacedFeature 注册表。
 *
 * <p>与主世界 VanillaDecorationSystem 同构——FarLandsGenRegion + applyBiomeDecoration；
 * 差异仅在维度（NoiseFillerContext.END）与 biome 数据（末地 feature 列表）。
 *
 * <p>无状态：全部局部构造，单例共享安全。
 */
public final class VanillaDecorationSystem implements DecorationSystem {

    @Override
    public void applyDecorations(ServerLevel level, ChunkAccess chunk) {
        com.inf.farlands.terrain.noisefiller.NoiseFillerContext.set(
                com.inf.farlands.terrain.noisefiller.NoiseFillerContext.TerrainDimension.END);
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
