package com.inf.farlands.terrain.noisefiller;

import com.inf.farlands.mixin.noise.NoiseChunkInvoker;
import com.inf.farlands.terrain.BlockSystem;
import com.inf.farlands.terrain.system.NoiseSystemRegistry;
import com.inf.farlands.terrain.TerrainSystem;

import java.lang.reflect.Constructor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

/**
 * beta 地形填充，独立类，不依赖 vanilla generator mixin。
 *
 * 1 section = 1 NoiseChunk，原子模型：fill(sectionY) 构造覆盖该 section 的
 * 自定义 NoiseSettings + NoiseChunk，密度函数由 NoiseChunkMixin 把 finalDensity
 * 替换为 BetaDensityFunction 来填方块。beta 噪声的 LegacyPerlinNoise (int) 强转在
 * 极端 Y 溢出 → 天空/虚空边境之地。
 *
 * 并发约束：fillCellColumn 更新 chunk 共享 heightmap，BitStorage 非线程安全，
 * 同 chunk 的 fill 必须串行，由调用方 synchronized(chunk) 保证；不同 chunk 并行。
 */
@SuppressWarnings("null")
public final class OverworldNoiseFiller implements NoiseFiller {

    private final NoiseGeneratorSettings settings;
    private final Aquifer.FluidPicker fluidPicker;

    private OverworldNoiseFiller(NoiseGeneratorSettings settings) {
        this.settings = settings;
        this.fluidPicker = createFluidPicker(settings);
    }

    /** 从 generator 构造，由 GenQueue 惰性缓存持有。 */
    public static OverworldNoiseFiller of(ServerLevel level) {
        NoiseBasedChunkGenerator gen = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        return new OverworldNoiseFiller(gen.generatorSettings().value());
    }

    private static Aquifer.FluidPicker createFluidPicker(NoiseGeneratorSettings settings) {
        Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
        int seaLevel = settings.seaLevel();
        Aquifer.FluidStatus water = new Aquifer.FluidStatus(seaLevel, settings.defaultFluid());
        return (x, y, z) -> y < Math.min(-54, seaLevel) ? lava : water;
    }

    // ---- 反射句柄：构造器保留，方法调用改 NoiseChunkInvoker 直调 ----

    private static final Constructor<NoiseChunk> CTOR_NOISE_CHUNK;
    private static final Constructor<NoiseSettings> CTOR_NOISE_SETTINGS;
    static {
        try {
            CTOR_NOISE_CHUNK = NoiseChunk.class.getDeclaredConstructor(
                    int.class, RandomState.class, int.class, int.class,
                    NoiseSettings.class, DensityFunctions.BeardifierOrMarker.class,
                    NoiseGeneratorSettings.class, Aquifer.FluidPicker.class, Blender.class);
            CTOR_NOISE_CHUNK.setAccessible(true);
            CTOR_NOISE_SETTINGS = NoiseSettings.class.getDeclaredConstructor(
                    int.class, int.class, int.class, int.class);
            CTOR_NOISE_SETTINGS.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** 填一段 section 的 beta 地形，1 段 = 1 NoiseChunk。调用方保证同 chunk 串行。 */
    public void fill(ServerLevel level, ChunkAccess chunk, int minSectionY, int maxSectionY) {
        RandomState randomState = level.getChunkSource().randomState();
        // 维度侧信道：NoiseChunkMixin 按此分派 finalDensity/aquifer 到主世界系统
        NoiseFillerContext.set(NoiseFillerContext.TerrainDimension.OVERWORLD);
        // 侧信道：beta 1.7.3 / 1.6.4 / 1.16.5 地形系统的 biome 高度场/湿润查询
        // （DensityFunction.compute 无 level 引用）。仿 BetaTerrain.getCurrentChunk 模式，
        // genPool 线程隔离；fill 出口 finally 清。
        com.inf.farlands.terrain.system.overworld.noiseBeta1_7_3.BetaContext.set(
                randomState.sampler(), level.getChunkSource().getGenerator().getBiomeSource());
        com.inf.farlands.terrain.system.overworld.noiseVanilla1_6_4.Noise164Context.set(
                randomState.sampler(), level.getChunkSource().getGenerator().getBiomeSource());
        com.inf.farlands.terrain.system.overworld.noiseVanilla1_16_5.Noise1165Context.set(
                randomState.sampler(), level.getChunkSource().getGenerator().getBiomeSource());
        try {
            NoiseSettings orig = settings.noiseSettings();
            int noiseH = orig.noiseSizeHorizontal();
            int noiseV = orig.noiseSizeVertical();
            int cellW = QuartPos.toBlock(noiseH);
            int cellH = QuartPos.toBlock(noiseV);

            // 构建恰好覆盖该段 section 的 NoiseSettings，避免 NoiseSettings.create 的 MAX_Y 校验
            NoiseSettings customNS = CTOR_NOISE_SETTINGS.newInstance(
                    minSectionY * 16, (maxSectionY - minSectionY + 1) * 16, noiseH, noiseV);

            Beardifier beardifier = Beardifier.forStructuresInChunk(level.structureManager(), chunk.getPos());

            int cellCountXZ = 16 / cellW;
            // fluidPicker 按噪声系统取：VOID 用空气 picker，null 用本类默认
            Aquifer.FluidPicker picker = NoiseSystemRegistry.getOverworld().createFluidPicker(settings);
            if (picker == null) {
                picker = this.fluidPicker;
            }
            NoiseChunk nc = CTOR_NOISE_CHUNK.newInstance(
                    cellCountXZ, randomState,
                    chunk.getPos().getMinBlockX(), chunk.getPos().getMinBlockZ(),
                    customNS, beardifier, settings,
                    picker, Blender.empty());

            int minCellY = Mth.floorDiv(customNS.minY(), cellH);
            int cellCountY = Mth.floorDiv(customNS.height(), cellH);

            NoiseChunkInvoker inv = (NoiseChunkInvoker) nc;
            doFillRangeWithNoiseChunk(inv, chunk, minSectionY, maxSectionY, minCellY, cellCountY);
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            NoiseFillerContext.clear();
            com.inf.farlands.terrain.system.overworld.noiseBeta1_7_3.BetaContext.clear();
            com.inf.farlands.terrain.system.overworld.noiseVanilla1_6_4.Noise164Context.clear();
            com.inf.farlands.terrain.system.overworld.noiseVanilla1_16_5.Noise1165Context.clear();
        }
    }

    // ---- 填充循环：从 axisY/NoiseBasedChunkGeneratorMixin 移入，settings.value() 改 settings ----

    private void doFillRangeWithNoiseChunk(NoiseChunkInvoker inv, ChunkAccess chunk,
            int minSection, int maxSection, int minCellY, int cellCountY) {
        try {
            Heightmap hmOcean = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
            Heightmap hmSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
            ChunkPos cpos = chunk.getPos();
            int baseX = cpos.getMinBlockX();
            int baseZ = cpos.getMinBlockZ();
            Aquifer aquifer = inv.farlands$aquifer();
            inv.farlands$initializeForFirstCellX();
            BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
            int cw = inv.farlands$cellWidth();
            int ch = inv.farlands$cellHeight();
            int cellsX = 16 / cw;
            int cellsZ = 16 / cw;

            for (int cx = 0; cx < cellsX; cx++) {
                inv.farlands$advanceCellX(cx);
                for (int cz = 0; cz < cellsZ; cz++) {
                    fillCellColumn(inv, chunk, minSection, maxSection, minCellY, cellCountY,
                            ch, cw, cx, cz, baseX, baseZ, hmOcean, hmSurface, aquifer, mpos, cpos);
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void fillCellColumn(
            NoiseChunkInvoker inv,
            ChunkAccess chunk,
            int minSection,
            int maxSection,
            int minCellY,
            int cellCountY,
            int ch,
            int cw,
            int cx,
            int cz,
            int baseX,
            int baseZ,
            Heightmap hmOcean,
            Heightmap hmSurface,
            Aquifer aquifer,
            BlockPos.MutableBlockPos mpos,
            ChunkPos cpos) throws Exception {
        int cyStart = Math.max(0, minSection * 16 / ch - minCellY);
        int cyEnd = Math.min(cellCountY - 1, (maxSection * 16 + 15) / ch - minCellY);
        if (cyStart > cyEnd) {
            return;
        }

        int prevSecIdx = chunk.getSectionsCount() - 1;
        LevelChunkSection section = chunk.getSection(prevSecIdx);
        for (int cy = cyEnd; cy >= cyStart; cy--) {
            inv.farlands$selectCellYZ(cy, cz);
            for (int ky = ch - 1; ky >= 0; ky--) {
                int blockY = (minCellY + cy) * ch + ky;
                int ry = blockY & 15;
                int secIdx = chunk.getSectionIndex(blockY);
                if (prevSecIdx != secIdx) {
                    prevSecIdx = secIdx;
                    section = chunk.getSection(secIdx);
                }
                inv.farlands$updateForY(blockY, (double) ky / (double) ch);
                for (int kx = 0; kx < cw; kx++) {
                    int blockX = baseX + cx * cw + kx;
                    int rx = blockX & 15;
                    inv.farlands$updateForX(blockX, (double) kx / (double) cw);
                    for (int kz = 0; kz < cw; kz++) {
                        int blockZ = baseZ + cz * cw + kz;
                        int rz = blockZ & 15;
                        inv.farlands$updateForZ(blockZ, (double) kz / (double) cw);
                        // 块级填充优先（BlockSystem 逐块几何），否则走密度链（NoiseSystem）
                        TerrainSystem sys = NoiseSystemRegistry.getOverworld();
                        BlockState bs = sys instanceof BlockSystem b ? b.fillBlock(blockX, blockY, blockZ) : null;
                        if (bs == null) {
                            bs = inv.farlands$getInterpolatedState();
                            if (bs == null) {
                                bs = settings.defaultBlock();
                            }
                        }
                        if (bs != Blocks.AIR.defaultBlockState() && !net.minecraft.SharedConstants.debugVoidTerrain(cpos)) {
                            section.setBlockState(rx, ry, rz, bs, false);
                            hmOcean.update(rx, blockY, rz, bs);
                            hmSurface.update(rx, blockY, rz, bs);
                            if (aquifer.shouldScheduleFluidUpdate() && !bs.getFluidState().isEmpty()) {
                                mpos.set(blockX, blockY, blockZ);
                                if (chunk instanceof ProtoChunk) {
                                    chunk.markPosForPostprocessing(mpos);
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}