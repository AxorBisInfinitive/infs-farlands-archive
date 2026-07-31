package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.EnumSet;
import java.util.function.Supplier;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.SurfaceSystem;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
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

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseBasedChunkGeneratorFillMixin {

    @Shadow
    protected Holder<NoiseGeneratorSettings> settings;

    @Shadow
    private Supplier<Aquifer.FluidPicker> globalFluidPicker;

    @Shadow
    public abstract NoiseChunk createNoiseChunk(ChunkAccess chunk, StructureManager manager, Blender blender,
            RandomState random);

    @Shadow
    public abstract BlockState debugPreliminarySurfaceLevel(
            NoiseChunk noisechunk, int x, int y, int z, BlockState state);

    // ---- reflection ----

    private static final Method M_CELL_WIDTH;
    private static final Method M_CELL_HEIGHT;
    private static final Method M_SELECT_CELL_YZ;
    private static final Method M_ADVANCE_CELL_X;
    private static final Method M_INIT_FIRST_CELL_X;
    private static final Method M_UPDATE_FOR_Y;
    private static final Method M_UPDATE_FOR_X;
    private static final Method M_UPDATE_FOR_Z;
    private static final Method M_GET_INTERP_STATE;
    private static final Constructor<NoiseChunk> CTOR_NOISE_CHUNK;
    private static final Constructor<NoiseSettings> CTOR_NOISE_SETTINGS;
    private static final Field F_NOISE_CHUNK_CELL_NOISE_MIN_Y;
    private static final Field F_NOISE_CHUNK_CELL_COUNT_Y;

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
            CTOR_NOISE_CHUNK = NoiseChunk.class.getDeclaredConstructor(
                    int.class, RandomState.class, int.class, int.class,
                    NoiseSettings.class, DensityFunctions.BeardifierOrMarker.class,
                    NoiseGeneratorSettings.class, Aquifer.FluidPicker.class, Blender.class);
            CTOR_NOISE_CHUNK.setAccessible(true);
            CTOR_NOISE_SETTINGS = NoiseSettings.class.getDeclaredConstructor(
                    int.class, int.class, int.class, int.class);
            CTOR_NOISE_SETTINGS.setAccessible(true);
            F_NOISE_CHUNK_CELL_NOISE_MIN_Y = NoiseChunk.class.getDeclaredField("cellNoiseMinY");
            F_NOISE_CHUNK_CELL_NOISE_MIN_Y.setAccessible(true);
            F_NOISE_CHUNK_CELL_COUNT_Y = NoiseChunk.class.getDeclaredField("cellCountY");
            F_NOISE_CHUNK_CELL_COUNT_Y.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ---- doFill — stub, vanilla pipeline skipped ----

    @Overwrite
    private ChunkAccess doFill(Blender blender, StructureManager structureManager, RandomState random,
            ChunkAccess chunk, int minCellY, int cellCountY) {
        return chunk;
    }

    private static final Field F_PIPELINE_WINDOW_MIN_Y;
    private static final Field F_NOISE_FILLED_SECTIONS;
    private static final Logger LOGGER = LogUtils.getLogger();
    static {
        try {
            F_PIPELINE_WINDOW_MIN_Y = ChunkAccess.class.getDeclaredField("pipelineWindowMinY");
            F_PIPELINE_WINDOW_MIN_Y.setAccessible(true);
            F_NOISE_FILLED_SECTIONS = ChunkAccess.class.getDeclaredField("noiseFilledSections");
            F_NOISE_FILLED_SECTIONS.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static final java.lang.ThreadLocal<Boolean> FILLING =
            java.lang.ThreadLocal.withInitial(() -> false);

    // ---- per-section noise fill ----

    @Unique
    public void fillSection(ServerLevel level, ChunkAccess chunk, int sectionY) {
        try {
            @SuppressWarnings("unchecked")
            java.util.Set<Integer> noiseFilled =
                    (java.util.Set<Integer>) F_NOISE_FILLED_SECTIONS.get(chunk);
            if (noiseFilled.contains(sectionY)) {
                return;
            }

            Field allF = ChunkAccess.class.getDeclaredField("allSections");
            allF.setAccessible(true);
            @SuppressWarnings("unchecked")
            java.util.Map<Integer, LevelChunkSection> all =
                    (java.util.Map<Integer, LevelChunkSection>) allF.get(chunk);

            // 1. create section
            LevelChunkSection section = chunk.getSection(
                    chunk.getSectionIndexFromSectionY(sectionY));

            // 2. biomes
            BiomeSource biomeSource = ((ChunkGenerator) (Object) this).getBiomeSource();
            Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
            ChunkPos cpos = chunk.getPos();
            int quartX = QuartPos.fromBlock(cpos.getMinBlockX());
            int quartZ = QuartPos.fromBlock(cpos.getMinBlockZ());
            section.fillBiomesFromNoise(biomeSource, sampler,
                    quartX, QuartPos.fromSection(sectionY), quartZ);

            // 3. noise — one NoiseChunk covers exactly 16 blocks
            NoiseGeneratorSettings genSettings = this.settings.value();
            NoiseSettings orig = genSettings.noiseSettings();
            int noiseH = orig.noiseSizeHorizontal();
            int noiseV = orig.noiseSizeVertical();

            int minBlockY = sectionY * 16;
            NoiseSettings customNS = CTOR_NOISE_SETTINGS.newInstance(
                    minBlockY, 16, noiseH, noiseV);

            Beardifier beardifier = Beardifier.forStructuresInChunk(
                    level.structureManager(), cpos);
            RandomState randomState = level.getChunkSource().randomState();
            int cellCountXZ = net.minecraft.core.QuartPos.fromBlock(16);

            NoiseChunk nc = CTOR_NOISE_CHUNK.newInstance(
                    cellCountXZ, randomState,
                    cpos.getMinBlockX(), cpos.getMinBlockZ(),
                    customNS, (DensityFunctions.BeardifierOrMarker) beardifier,
                    genSettings, this.globalFluidPicker.get(), Blender.empty());

            int ch = (int) M_CELL_HEIGHT.invoke(nc);
            int cw = (int) M_CELL_WIDTH.invoke(nc);
            int minCellY = F_NOISE_CHUNK_CELL_NOISE_MIN_Y.getInt(nc);
            int cellCountY = F_NOISE_CHUNK_CELL_COUNT_Y.getInt(nc);
            int cyStart = Math.max(0, sectionY * 16 / ch - minCellY);
            int cyEnd = Math.min(cellCountY - 1,
                    (sectionY * 16 + 15) / ch - minCellY);
            if (cyStart > cyEnd) return;

            M_INIT_FIRST_CELL_X.invoke(nc);
            int cellsX = 16 / cw;
            int cellsZ = 16 / cw;
            int baseX = cpos.getMinBlockX();
            int baseZ = cpos.getMinBlockZ();
            BlockState defaultBlock = genSettings.defaultBlock();

            for (int cx = 0; cx < cellsX; cx++) {
                M_ADVANCE_CELL_X.invoke(nc, cx);
                for (int cz = 0; cz < cellsZ; cz++) {
                    for (int cy = cyEnd; cy >= cyStart; cy--) {
                        M_SELECT_CELL_YZ.invoke(nc, cy, cz);
                        for (int ky = ch - 1; ky >= 0; ky--) {
                            int blockY = (minCellY + cy) * ch + ky;
                            if (SectionPos.blockToSectionCoord(blockY) != sectionY) {
                                continue;
                            }
                            int ry = blockY & 15;
                            M_UPDATE_FOR_Y.invoke(nc, blockY, (double) ky / (double) ch);
                            for (int kx = 0; kx < cw; kx++) {
                                int blockX = baseX + cx * cw + kx;
                                int rx = blockX & 15;
                                M_UPDATE_FOR_X.invoke(nc, blockX, (double) kx / (double) cw);
                                for (int kz = 0; kz < cw; kz++) {
                                    int blockZ = baseZ + cz * cw + kz;
                                    int rz = blockZ & 15;
                                    M_UPDATE_FOR_Z.invoke(nc, blockZ, (double) kz / (double) cw);
                                    BlockState bs = (BlockState) M_GET_INTERP_STATE.invoke(nc);
                                    if (bs == null) bs = defaultBlock;
                                    bs = debugPreliminarySurfaceLevel(nc, blockX, blockY, blockZ, bs);
                                    if (bs != Blocks.AIR.defaultBlockState()
                                            && !SharedConstants.debugVoidTerrain(cpos)) {
                                        section.setBlockState(rx, ry, rz, bs, false);
                                    }
                                }
                            }
                        }
                    }
                }
            }

            noiseFilled.add(sectionY);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ---- per-section surface ----

    @Unique
    private void applySurfaceSection(ChunkAccess chunk, int sectionY,
            Object surfaceContext, Method updateXZ, Method updateY,
            Object rule, Method tryApply,
            BlockState defaultBlock,
            java.util.Map<Integer, LevelChunkSection> all) {
        try {
            LevelChunkSection section = all.get(sectionY);
            if (section == null) return;
            LevelChunkSection above = all.get(sectionY + 1);
            ChunkPos cpos = chunk.getPos();
            int bx = cpos.getMinBlockX();
            int bz = cpos.getMinBlockZ();

            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int stoneAbove = 0;
                    if (above != null) {
                        for (int ay = (sectionY + 1) * 16; ay < (sectionY + 2) * 16; ay++) {
                            BlockState ab = above.getBlockState(x, ay & 15, z);
                            if (ab == defaultBlock) {
                                stoneAbove++;
                            } else {
                                break;
                            }
                        }
                    }

                    updateXZ.invoke(surfaceContext, bx + x, bz + z);
                    for (int y = sectionY * 16 + 15; y >= sectionY * 16; y--) {
                        BlockState b = section.getBlockState(x, y & 15, z);
                        if (b == defaultBlock) {
                            stoneAbove++;
                            updateY.invoke(surfaceContext, stoneAbove, 0,
                                    Integer.MIN_VALUE, bx + x, y, bz + z);
                            BlockState result = (BlockState) tryApply.invoke(
                                    rule, bx + x, y, bz + z);
                            if (result != null
                                    && !result.is(net.minecraft.world.level.block.Blocks.BEDROCK)) {
                                section.setBlockState(x, y & 15, z, result, false);
                            }
                        } else if (b.isAir()) {
                            stoneAbove = 0;
                        } else {
                            break;
                        }
                    }
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ---- on-demand fill — called from markChunkPendingToSend ----

    @Unique
    public void fillWindowSections(ServerLevel level, ChunkAccess chunk, int minSection, int maxSection) {
        boolean outer = !FILLING.get();
        if (outer) FILLING.set(true);
        try {
            Field allF = ChunkAccess.class.getDeclaredField("allSections");
            allF.setAccessible(true);
            @SuppressWarnings("unchecked")
            java.util.Map<Integer, LevelChunkSection> all =
                    (java.util.Map<Integer, LevelChunkSection>) allF.get(chunk);

            @SuppressWarnings("unchecked")
            java.util.Set<Integer> noiseFilled =
                    (java.util.Set<Integer>) F_NOISE_FILLED_SECTIONS.get(chunk);

            for (int sy = minSection; sy <= maxSection; sy++) {
                if (!noiseFilled.contains(sy)) {
                    fillSection(level, chunk, sy);
                }
            }

            if (!outer) return;

            int prevMin;
            try {
                prevMin = F_PIPELINE_WINDOW_MIN_Y.getInt(chunk);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            if (prevMin == minSection) return;


            // Skip surface rules and everything below at extreme Y —
            // biome lookups in surface rules trigger chunk loading hangs.
            if (Math.abs((long) minSection * 16) > com.inf.farlands.Constants.MAX_BLOCK
                    || Math.abs((long) maxSection * 16) > com.inf.farlands.Constants.MAX_BLOCK) return;

            // SURFACE
            NoiseGeneratorSettings genSettings = this.settings.value();
            BlockState defaultBlock = genSettings.defaultBlock();
            RandomState randomState = level.getChunkSource().randomState();
            NoiseChunk nc = chunk.getOrCreateNoiseChunk(
                    p -> createNoiseChunk(p, level.structureManager(),
                            Blender.empty(), randomState));
            try {
                Class<?> ctxClass = Class.forName(
                        "net.minecraft.world.level.levelgen.SurfaceRules$Context");
                Constructor<?> ctxCtor = ctxClass.getDeclaredConstructor(
                        SurfaceSystem.class, RandomState.class, ChunkAccess.class,
                        NoiseChunk.class, java.util.function.Function.class,
                        Registry.class, WorldGenerationContext.class);
                ctxCtor.setAccessible(true);
                Object context = ctxCtor.newInstance(
                        randomState.surfaceSystem(), randomState, chunk, nc,
                        (java.util.function.Function<BlockPos, Holder<Biome>>)
                                level.getBiomeManager()::getBiome,
                        level.registryAccess().registryOrThrow(Registries.BIOME),
                        new WorldGenerationContext(
                                (NoiseBasedChunkGenerator) (Object) this, level));
                Method updateXZ = ctxClass.getDeclaredMethod("updateXZ", int.class, int.class);
                updateXZ.setAccessible(true);
                Method updateY = ctxClass.getDeclaredMethod("updateY",
                        int.class, int.class, int.class, int.class, int.class, int.class);
                updateY.setAccessible(true);
                Object rule = genSettings.surfaceRule().getClass()
                        .getDeclaredMethod("apply", ctxClass)
                        .invoke(genSettings.surfaceRule(), context);
                Method tryApply = rule.getClass().getDeclaredMethod("tryApply", int.class, int.class, int.class);
                tryApply.setAccessible(true);

                for (int sy = maxSection; sy >= minSection; sy--) {
                    applySurfaceSection(chunk, sy, context, updateXZ, updateY,
                            rule, tryApply, defaultBlock, all);
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }

            // heightmap prime
            Heightmap.primeHeightmaps(chunk, EnumSet.of(
                    Heightmap.Types.MOTION_BLOCKING,
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    Heightmap.Types.OCEAN_FLOOR,
                    Heightmap.Types.WORLD_SURFACE));

            // 3x3 neighbor pre-fill — ensure NOISE on all neighbors before ABD.
            // noiseFilledSections prevents re-fill when the neighbor later triggers
            // its own fillWindowSections.
            ChunkPos cpos = chunk.getPos();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    net.minecraft.world.level.chunk.LevelChunk nc2 =
                            level.getChunk(cpos.x + dx, cpos.z + dz);
                    for (int sy = minSection; sy <= maxSection; sy++) {
                        this.fillSection(level, nc2, sy);
                    }
                }
            }

            // ABD
            ((ChunkGenerator) (Object) this).applyBiomeDecoration(
                    level, chunk, level.structureManager());

            // DEBUG: check if ABD wrote into neighbor chunks
            if (outer) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dz == 0) continue;
                        ChunkAccess nb = level.getChunk(cpos.x + dx, cpos.z + dz);
                        for (int sy = minSection; sy <= maxSection; sy++) {
                            LevelChunkSection sec = nb.getSection(nb.getSectionIndexFromSectionY(sy));
                            int nonNoise = 0;
                            for (int x = 0; x < 16; x++)
                                for (int y = 0; y < 16; y++)
                                    for (int z = 0; z < 16; z++) {
                                        BlockState bs = sec.getBlockState(x, y, z);
                                        if (bs.isAir()) continue;
                                        net.minecraft.world.level.block.Block b = bs.getBlock();
                                        if (b != Blocks.STONE && b != Blocks.DEEPSLATE
                                                && b != Blocks.WATER && b != Blocks.LAVA
                                                && b != Blocks.BEDROCK && b != Blocks.DIRT
                                                && b != Blocks.GRASS_BLOCK && b != Blocks.SAND
                                                && b != Blocks.GRAVEL && b != Blocks.ANDESITE
                                                && b != Blocks.DIORITE && b != Blocks.GRANITE
                                                && b != Blocks.TUFF) {
                                            nonNoise++;
                                        }
                                    }
                            if (nonNoise > 0) {
                                LOGGER.warn("[ABD-SPILL] chunk={} neighbor={} sy={} nonNoise={}",
                                        chunk.getPos(), nb.getPos(), sy, nonNoise);
                            }
                        }
                    }
                }
            }

            // LIGHT — sky source at nearest 32-multiple above window
            com.inf.farlands.HashUtil.SKY_LIGHT_TOP.set(maxSection);
            try {
                net.minecraft.server.level.ThreadedLevelLightEngine le =
                        level.getChunkSource().getLightEngine();
                le.setLightEnabled(cpos, true);
                le.retainData(cpos, false);
                le.initializeLight(chunk, true);
            } finally {
                com.inf.farlands.HashUtil.SKY_LIGHT_TOP.remove();
            }

            try {
                F_PIPELINE_WINDOW_MIN_Y.setInt(chunk, minSection);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            if (outer) FILLING.remove();
        }
    }
}
