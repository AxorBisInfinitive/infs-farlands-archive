package com.inf.farlands.terrainPipeline;

import com.inf.farlands.InfFarlands;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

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
 * beta 地形填充（独立类，不依赖 vanilla generator mixin）。
 *
 * 1 section = 1 NoiseChunk（原子模型）：fill(sectionY) 构造覆盖该 section 的
 * 自定义 NoiseSettings + NoiseChunk，密度函数（NoiseChunkMixin 替换 finalDensity
 * 为 BetaDensityFunction）填方块。beta 噪声（LegacyPerlinNoise 的 (int) 强转）在
 * 极端 Y 溢出 → 天空/虚空边境之地。
 *
 * 并发约束：fillCellColumn 更新 chunk 共享 heightmap（BitStorage 非线程安全）——
 * 同 chunk 的 fill 必须串行（调用方 synchronized(chunk)）；不同 chunk 并行。
 */
public final class NoiseFiller {

    private final NoiseGeneratorSettings settings;
    private final Aquifer.FluidPicker fluidPicker;

    private NoiseFiller(NoiseGeneratorSettings settings) {
        this.settings = settings;
        this.fluidPicker = createFluidPicker(settings);
    }

    /** 从 generator 构造（GenQueue 惰性缓存持有）。 */
    public static NoiseFiller of(ServerLevel level) {
        NoiseBasedChunkGenerator gen = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        return new NoiseFiller(gen.generatorSettings().value());
    }

    private static Aquifer.FluidPicker createFluidPicker(NoiseGeneratorSettings settings) {
        Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
        int seaLevel = settings.seaLevel();
        Aquifer.FluidStatus water = new Aquifer.FluidStatus(seaLevel, settings.defaultFluid());
        return (x, y, z) -> y < Math.min(-54, seaLevel) ? lava : water;
    }

    // ---- 反射句柄（从 axisY/NoiseBasedChunkGeneratorMixin 移入）----

    private static final Method M_CELL_WIDTH;
    private static final Method M_CELL_HEIGHT;
    private static final Method M_SELECT_CELL_YZ;
    private static final Method M_ADVANCE_CELL_X;
    private static final Method M_INIT_FIRST_CELL_X;
    private static final Method M_UPDATE_FOR_Y;
    private static final Method M_UPDATE_FOR_X;
    private static final Method M_UPDATE_FOR_Z;
    private static final Method M_GET_INTERP_STATE;
    private static final Method M_AQUIFER;
    private static final Constructor<NoiseChunk> CTOR_NOISE_CHUNK;
    private static final Constructor<NoiseSettings> CTOR_NOISE_SETTINGS;
    static {
        try {
            M_CELL_WIDTH = NoiseChunk.class.getDeclaredMethod("cellWidth");
            M_CELL_WIDTH.setAccessible(true);
            M_CELL_HEIGHT = NoiseChunk.class.getDeclaredMethod("cellHeight");
            M_CELL_HEIGHT.setAccessible(true);
            M_SELECT_CELL_YZ = NoiseChunk.class.getDeclaredMethod("selectCellYZ", int.class, int.class);
            M_SELECT_CELL_YZ.setAccessible(true);
            M_ADVANCE_CELL_X = NoiseChunk.class.getDeclaredMethod("advanceCellX", int.class);
            M_ADVANCE_CELL_X.setAccessible(true);
            M_INIT_FIRST_CELL_X = NoiseChunk.class.getDeclaredMethod("initializeForFirstCellX");
            M_INIT_FIRST_CELL_X.setAccessible(true);
            M_UPDATE_FOR_Y = NoiseChunk.class.getDeclaredMethod("updateForY", int.class, double.class);
            M_UPDATE_FOR_Y.setAccessible(true);
            M_UPDATE_FOR_X = NoiseChunk.class.getDeclaredMethod("updateForX", int.class, double.class);
            M_UPDATE_FOR_X.setAccessible(true);
            M_UPDATE_FOR_Z = NoiseChunk.class.getDeclaredMethod("updateForZ", int.class, double.class);
            M_UPDATE_FOR_Z.setAccessible(true);
            M_GET_INTERP_STATE = NoiseChunk.class.getDeclaredMethod("getInterpolatedState");
            M_GET_INTERP_STATE.setAccessible(true);
            M_AQUIFER = NoiseChunk.class.getDeclaredMethod("aquifer");
            M_AQUIFER.setAccessible(true);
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

    /** 填一段 section 的 beta 地形（1 段 = 1 NoiseChunk）。调用方保证同 chunk 串行。 */
    public void fill(ServerLevel level, ChunkAccess chunk, int minSectionY, int maxSectionY) {
        try {
            NoiseSettings orig = settings.noiseSettings();
            int noiseH = orig.noiseSizeHorizontal();
            int noiseV = orig.noiseSizeVertical();
            int cellW = QuartPos.toBlock(noiseH);
            int cellH = QuartPos.toBlock(noiseV);

            // 构建恰好覆盖该段 section 的 NoiseSettings（避免 NoiseSettings.create 的 MAX_Y 校验）
            NoiseSettings customNS = CTOR_NOISE_SETTINGS.newInstance(
                    minSectionY * 16, (maxSectionY - minSectionY + 1) * 16, noiseH, noiseV);

            RandomState randomState = level.getChunkSource().randomState();
            Beardifier beardifier = Beardifier.forStructuresInChunk(level.structureManager(), chunk.getPos());

            int cellCountXZ = 16 / cellW;
            NoiseChunk nc = CTOR_NOISE_CHUNK.newInstance(
                    cellCountXZ, randomState,
                    chunk.getPos().getMinBlockX(), chunk.getPos().getMinBlockZ(),
                    customNS, beardifier, settings,
                    this.fluidPicker, Blender.empty());

            int minCellY = Mth.floorDiv(customNS.minY(), cellH);
            int cellCountY = Mth.floorDiv(customNS.height(), cellH);

            doFillRangeWithNoiseChunk(nc, chunk, minSectionY, maxSectionY, minCellY, cellCountY);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ---- 填充循环（从 axisY/NoiseBasedChunkGeneratorMixin 移入，settings.value() 改 settings）----

    private void doFillRangeWithNoiseChunk(NoiseChunk noisechunk, ChunkAccess chunk,
            int minSection, int maxSection, int minCellY, int cellCountY) {
        try {
            Heightmap hmOcean = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
            Heightmap hmSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
            ChunkPos cpos = chunk.getPos();
            int baseX = cpos.getMinBlockX();
            int baseZ = cpos.getMinBlockZ();
            Aquifer aquifer = (Aquifer) M_AQUIFER.invoke(noisechunk);
            M_INIT_FIRST_CELL_X.invoke(noisechunk);
            BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
            int cw = (int) M_CELL_WIDTH.invoke(noisechunk);
            int ch = (int) M_CELL_HEIGHT.invoke(noisechunk);
            int cellsX = 16 / cw;
            int cellsZ = 16 / cw;

            int totalBlocks = 0;
            for (int cx = 0; cx < cellsX; cx++) {
                M_ADVANCE_CELL_X.invoke(noisechunk, cx);
                for (int cz = 0; cz < cellsZ; cz++) {
                    totalBlocks += fillCellColumn(noisechunk, chunk, minSection, maxSection, minCellY, cellCountY,
                            ch, cw, cx, cz, baseX, baseZ, hmOcean, hmSurface, aquifer, mpos, cpos);
                }
            }
            if (totalBlocks > 0) {
                InfFarlands.LOGGER.info("GENFILLSEC chunk={} secY=[{}..{}] blocks={}", cpos, minSection, maxSection, totalBlocks);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("null")
    private int fillCellColumn(
            NoiseChunk noisechunk,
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
        int blocks = 0;
        boolean sampled = false;
        int cyStart = Math.max(0, minSection * 16 / ch - minCellY);
        int cyEnd = Math.min(cellCountY - 1, (maxSection * 16 + 15) / ch - minCellY);
        if (cyStart > cyEnd) {
            return 0;
        }

        int prevSecIdx = chunk.getSectionsCount() - 1;
        LevelChunkSection section = chunk.getSection(prevSecIdx);
        for (int cy = cyEnd; cy >= cyStart; cy--) {
            M_SELECT_CELL_YZ.invoke(noisechunk, cy, cz);
            for (int ky = ch - 1; ky >= 0; ky--) {
                int blockY = (minCellY + cy) * ch + ky;
                int ry = blockY & 15;
                int secIdx = chunk.getSectionIndex(blockY);
                if (prevSecIdx != secIdx) {
                    prevSecIdx = secIdx;
                    section = chunk.getSection(secIdx);
                }
                M_UPDATE_FOR_Y.invoke(noisechunk, blockY, (double) ky / (double) ch);
                for (int kx = 0; kx < cw; kx++) {
                    int blockX = baseX + cx * cw + kx;
                    int rx = blockX & 15;
                    M_UPDATE_FOR_X.invoke(noisechunk, blockX, (double) kx / (double) cw);
                    for (int kz = 0; kz < cw; kz++) {
                        int blockZ = baseZ + cz * cw + kz;
                        int rz = blockZ & 15;
                        M_UPDATE_FOR_Z.invoke(noisechunk, blockZ, (double) kz / (double) cw);
                        BlockState bs = (BlockState) M_GET_INTERP_STATE.invoke(noisechunk);
                        if (bs == null) {
                            bs = settings.defaultBlock();
                        }
                        if (!sampled) {
                            sampled = true;
                            InfFarlands.LOGGER.info("FILLCELL blockY={} secIdx={} secY={} air={}", blockY, secIdx,
                                    chunk.getSectionYFromSectionIndex(secIdx), bs == Blocks.AIR.defaultBlockState());
                        }
                        if (bs != Blocks.AIR.defaultBlockState() && !net.minecraft.SharedConstants.debugVoidTerrain(cpos)) {
                            section.setBlockState(rx, ry, rz, bs, false);
                            blocks++;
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
        return blocks;
    }
}