package com.inf.farlands.terrain.sectionFiller;

import com.inf.farlands.terrain.TerrainSystem;
import com.inf.farlands.terrain.system.BiomeSystemRegistry;
import com.inf.farlands.terrain.system.NoiseSystemRegistry;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

/**
 * 末地 section 填充器：维度系统 = Config.endTerrainSystem（默认 VANILLA_THE_END，
 * vanilla 链裸地形）。逻辑全部继承 {@link AbstractSectionFiller}；无维度 biome
 * 侧信道（末地 vanilla 链无 biome 高度场）。
 */
@SuppressWarnings("null")
public final class TheEndSectionFiller extends AbstractSectionFiller {

    private TheEndSectionFiller(NoiseGeneratorSettings settings) {
        super(settings);
    }

    /** 从 generator 构造，由 GenQueue 惰性缓存持有。 */
    public static TheEndSectionFiller of(ServerLevel level) {
        NoiseBasedChunkGenerator gen = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        return new TheEndSectionFiller(gen.generatorSettings().value());
    }

    @Override
    protected SectionFillerContext.TerrainDimension dimension() {
        return SectionFillerContext.TerrainDimension.END;
    }

    @Override
    protected TerrainSystem terrainSystem() {
        return NoiseSystemRegistry.getTheEnd();
    }

    @Override
    protected void fillBiomes(ServerLevel level, ChunkAccess chunk, int minSectionY, int maxSectionY) {
        BiomeSystemRegistry.getTheEnd().fillBiomes(level, chunk, minSectionY, maxSectionY);
    }
}
