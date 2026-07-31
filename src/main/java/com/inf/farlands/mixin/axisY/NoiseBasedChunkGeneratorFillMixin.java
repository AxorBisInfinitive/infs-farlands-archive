package com.inf.farlands.mixin.axisY;

import com.inf.farlands.InfFarlands;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Supplier;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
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
    private static final Method M_AQUIFER;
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
            F_NOISE_CHUNK_CELL_NOISE_MIN_Y = NoiseChunk.class.getDeclaredField("cellNoiseMinY");
            F_NOISE_CHUNK_CELL_NOISE_MIN_Y.setAccessible(true);
            F_NOISE_CHUNK_CELL_COUNT_Y = NoiseChunk.class.getDeclaredField("cellCountY");
            F_NOISE_CHUNK_CELL_COUNT_Y.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ---- doFill — initial generation (called by fillFromNoise) ----

    @Overwrite
    private ChunkAccess doFill(Blender blender, StructureManager structureManager, RandomState random,
            ChunkAccess chunk, int minCellY, int cellCountY) {
        NoiseSettings ns = this.settings.value().noiseSettings()
                .clampToHeightAccessor(chunk.getHeightAccessorForGeneration());
        int cellH = ns.getCellHeight();
        int minSy = SectionPos.blockToSectionCoord(minCellY * cellH);
        int maxSy = SectionPos.blockToSectionCoord((minCellY + cellCountY) * cellH - 1);
        return doFillRange(blender, structureManager, random, chunk, minSy, maxSy);
    }

    // ---- on-demand fill — called from markChunkPendingToSend ----

    /**
     * Fill terrain into chunk sections in {@code [minSection, maxSection]}.
     * Creates a temporary NoiseChunk with a NoiseSettings covering the
     * requested block-Y range so beta terrain can generate at any Y.
     */
    // ---- static helpers for fillWindowSections ----

    @Unique
    private static final java.lang.reflect.Field F_ALL_SECTIONS;
    @Unique
    private static final java.lang.reflect.Field F_BIOME_SOURCE;
    @Unique
    private static final java.lang.reflect.Field F_BIOME_REGISTRY;

    static {
        try {
            F_ALL_SECTIONS = ChunkAccess.class.getDeclaredField("allSections");
            F_ALL_SECTIONS.setAccessible(true);
            F_BIOME_SOURCE = net.minecraft.world.level.chunk.ChunkGenerator.class
                    .getDeclaredField("biomeSource");
            F_BIOME_SOURCE.setAccessible(true);
            F_BIOME_REGISTRY = net.minecraft.world.level.chunk.ChunkAccess.class
                    .getDeclaredField("biomeRegistry");
            F_BIOME_REGISTRY.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Full on-demand pipeline.  Runs steps 1 (BIOMES), 4 (NOISE),
     * 5 (SURFACE), 7 (FEATURES), and 8-9 (LIGHT) for the window.
     * Steps 2-3 (STRUCTURES) and 10 (SPAWN) are deferred until a
     * WorldGenRegion StaticCache2D source is wired in.
     */
    @Unique
    public void fillWindowSections(ServerLevel level, ChunkAccess chunk, int minSection, int maxSection) {
        try {
            @SuppressWarnings("unchecked")
            java.util.Map<Integer, LevelChunkSection> all =
                    (java.util.Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(chunk);

            ChunkPos cpos = chunk.getPos();
            NoiseBasedChunkGenerator gen =
                    (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
            NoiseGeneratorSettings genSettings = this.settings.value();
            NoiseSettings orig = genSettings.noiseSettings();
            int noiseH = orig.noiseSizeHorizontal();
            int noiseV = orig.noiseSizeVertical();
            int cellW = 1 << noiseH;
            RandomState randomState = level.getChunkSource().randomState();
            net.minecraft.world.level.biome.BiomeSource biomeSource =
                    (net.minecraft.world.level.biome.BiomeSource) F_BIOME_SOURCE.get(gen);
            net.minecraft.world.level.biome.Climate.Sampler sampler = randomState.sampler();
            int quartX = net.minecraft.core.QuartPos.fromBlock(cpos.getMinBlockX());
            int quartZ = net.minecraft.core.QuartPos.fromBlock(cpos.getMinBlockZ());

            int noiseMinSection = net.minecraft.core.SectionPos.blockToSectionCoord(orig.minY());
            int noiseMaxSection = net.minecraft.core.SectionPos.blockToSectionCoord(
                    orig.minY() + orig.height() - 1);
            InfFarlands.LOGGER.info("fillWindowSections chunk={} window=[{},{}]", cpos, minSection, maxSection);

            // Pre-create sections in the noise range so biomes and terrain
            // have somewhere to write.  BetaDensityFunction queries biomes
            // via chunk.getNoiseBiome() which needs populated sections.
            for (int sy = Math.max(minSection, noiseMinSection);
                    sy <= Math.min(maxSection, noiseMaxSection); sy++) {
                chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
            }

            // Step 1 — BIOMES: fill biome data for window sections that
            // overlap the noise range (pre-created above).
            int biomeCount = 0;
            for (int sy = minSection; sy <= maxSection; sy++) {
                if (sy < noiseMinSection || sy > noiseMaxSection) continue;
                LevelChunkSection s = all.get(sy);
                if (s == null) continue;
                int quartY = net.minecraft.core.QuartPos.fromSection(sy);
                s.fillBiomesFromNoise(biomeSource, sampler, quartX, quartY, quartZ);
            }

            // Step 4 - NOISE
            // Fill terrain in a 3×3 chunk area so features that span
            // chunk boundaries (geodes, etc.) don't write into empty
            // neighbor sections and block their future NOISE fill.
            final int fNoiseH = noiseH, fNoiseV = noiseV, fCellW = cellW;
            final RandomState fRandomState = randomState;
            final NoiseGeneratorSettings fGenSettings = genSettings;
            final int fCellCountXZ = 16 / cellW;
            ChunkPos.rangeClosed(cpos, 1).forEach(neighbor -> {
                if (neighbor.equals(cpos)) return;
                ChunkAccess nChunk = level.getChunk(neighbor.x, neighbor.z);
                if (nChunk == null) return;
                try {
                    @SuppressWarnings("unchecked")
                    java.util.Map<Integer, LevelChunkSection> nAll =
                            (java.util.Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(nChunk);
                    int nSegStart = -1;
                    for (int sy = noiseMinSection; sy <= noiseMaxSection; sy++) {
                        LevelChunkSection s = nAll.get(sy);
                        boolean air = (s == null || s.hasOnlyAir());
                        if (air) {
                            if (nSegStart == -1) nSegStart = sy;
                        } else if (nSegStart != -1) {
                            fillSegment(level, nChunk, fGenSettings, fNoiseH, fNoiseV, fCellW,
                                    fRandomState,
                                    Beardifier.forStructuresInChunk(level.structureManager(), nChunk.getPos()),
                                    fCellCountXZ, nSegStart, sy - 1);
                            nSegStart = -1;
                        }
                    }
                    if (nSegStart != -1) {
                        fillSegment(level, nChunk, fGenSettings, fNoiseH, fNoiseV, fCellW,
                                fRandomState,
                                Beardifier.forStructuresInChunk(level.structureManager(), nChunk.getPos()),
                                fCellCountXZ, nSegStart, noiseMaxSection);
                    }
                } catch (Exception e) {
                    InfFarlands.LOGGER.warn("Failed to fill neighbor chunk {}: {}", neighbor, e.getMessage());
                }
            });

            // Now fill the current chunk
            Beardifier beardifier = Beardifier.forStructuresInChunk(
                    level.structureManager(), cpos);
            int cellCountXZ = 16 / cellW;

            int segStart = -1;
            boolean anyFilled = false;
            for (int sy = minSection; sy <= maxSection; sy++) {
                if (sy < noiseMinSection || sy > noiseMaxSection) continue;
                LevelChunkSection s = all.get(sy);
                InfFarlands.LOGGER.info("chunk={} sy={} air={} segStart={}", cpos, sy, s.hasOnlyAir(), segStart);
                if (s.hasOnlyAir()) {
                    if (segStart == -1) segStart = sy;
                } else if (segStart != -1) {
                    fillSegment(level, chunk, genSettings, noiseH, noiseV, cellW,
                            randomState, beardifier, cellCountXZ, segStart, sy - 1);
                    segStart = -1;
                    anyFilled = true;
                }
            }
            if (segStart != -1) {
                fillSegment(level, chunk, genSettings, noiseH, noiseV, cellW,
                        randomState, beardifier, cellCountXZ, segStart,
                        Math.min(maxSection, noiseMaxSection));
                anyFilled = true;
            }

            // Step 5 — SURFACE (temporarily disabled for debugging)
            // if (anyFilled) { applySurface(...); }

            if (anyFilled) {
                applySurface(level, chunk, genSettings, randomState, minSection, maxSection);

            // Step 7 — FEATURES
            net.minecraft.world.level.StructureManager sm =
                    level.structureManager().forWorldGenRegion(
                            new net.minecraft.server.level.WorldGenRegion(
                                    level,
                                    createGenCache(level, cpos),
                                    net.minecraft.world.level.chunk.status.ChunkPyramid
                                            .GENERATION_PYRAMID
                                            .getStepTo(net.minecraft.world.level.chunk.status.ChunkStatus.FEATURES),
                                    chunk));
            try {
                java.util.EnumSet<net.minecraft.world.level.levelgen.Heightmap.Types> hms =
                        java.util.EnumSet.of(
                                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                                net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR,
                                net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE);
                net.minecraft.world.level.levelgen.Heightmap.primeHeightmaps(chunk, hms);
            } catch (Exception ignored) {
            }
            gen.applyBiomeDecoration(level, chunk, sm);

            // Steps 8-9 — LIGHT
            net.minecraft.server.level.ThreadedLevelLightEngine lightEngine =
                    level.getChunkSource().getLightEngine();
            lightEngine.setLightEnabled(cpos, true);
            lightEngine.retainData(cpos, false);
            for (int sy = minSection; sy <= maxSection; sy++) {
                lightEngine.updateSectionStatus(
                        net.minecraft.core.SectionPos.of(cpos, sy), false);
            }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Unique
    private static net.minecraft.util.StaticCache2D<net.minecraft.server.level.GenerationChunkHolder> createGenCache(
            ServerLevel level, ChunkPos cpos) {
        try {
            java.lang.reflect.Field csField = net.minecraft.server.level.ServerLevel.class
                    .getDeclaredField("chunkSource");
            csField.setAccessible(true);
            Object cs = csField.get(level);
            net.minecraft.server.level.ChunkMap chunkMap;
            if (cs instanceof net.minecraft.server.level.ChunkMap cm) {
                chunkMap = cm;
            } else {
                java.lang.reflect.Field mapField = cs.getClass().getDeclaredField("chunkMap");
                mapField.setAccessible(true);
                chunkMap = (net.minecraft.server.level.ChunkMap) mapField.get(cs);
            }
            net.minecraft.server.level.ChunkMap finalMap = chunkMap;
            return net.minecraft.util.StaticCache2D.create(
                    cpos.x, cpos.z, 1,
                    (x, z) -> finalMap.acquireGeneration(
                            net.minecraft.world.level.ChunkPos.asLong(x, z)));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Unique
    private void fillSegment(ServerLevel level, ChunkAccess chunk,
            NoiseGeneratorSettings genSettings, int noiseH, int noiseV, int cellW,
            RandomState randomState, Beardifier beardifier, int cellCountXZ,
            int segStart, int segEnd) {
        if (segStart > segEnd) return;
        try {
            int minBlockY = segStart * 16;
            int maxBlockY = (segEnd + 1) * 16 - 1;
            int height = maxBlockY - minBlockY + 1;
            if (height % 16 != 0) height = ((height + 15) / 16) * 16;

            NoiseSettings customNS = CTOR_NOISE_SETTINGS.newInstance(
                    minBlockY, height, noiseH, noiseV);

            NoiseChunk nc = CTOR_NOISE_CHUNK.newInstance(
                    cellCountXZ, randomState,
                    chunk.getPos().getMinBlockX(), chunk.getPos().getMinBlockZ(),
                    customNS, (DensityFunctions.BeardifierOrMarker) beardifier,
                    genSettings, this.globalFluidPicker.get(), Blender.empty());

            int actualMinCellY = F_NOISE_CHUNK_CELL_NOISE_MIN_Y.getInt(nc);
            int actualCellCountY = F_NOISE_CHUNK_CELL_COUNT_Y.getInt(nc);
            int cellH = (int) M_CELL_HEIGHT.invoke(nc);
            int cw2 = (int) M_CELL_WIDTH.invoke(nc);

            // Vanilla fill (matches doFill body line-for-line)
            Heightmap hmOcean = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
            Heightmap hmSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
            ChunkPos cp = chunk.getPos();
            int bx = cp.getMinBlockX();
            int bz = cp.getMinBlockZ();
            Aquifer aquifer = (Aquifer) M_AQUIFER.invoke(nc);
            M_INIT_FIRST_CELL_X.invoke(nc);
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            int cxz = 16 / cw2;
            BlockState air = Blocks.AIR.defaultBlockState();
            BlockState defBlock = genSettings.defaultBlock();
            int placed = 0;

            for (int cx = 0; cx < cxz; cx++) {
                M_ADVANCE_CELL_X.invoke(nc, cx);
                for (int cz = 0; cz < cxz; cz++) {
                    int pIdx = chunk.getSectionsCount() - 1;
                    LevelChunkSection sec = chunk.getSection(pIdx);
                    for (int cy = actualCellCountY - 1; cy >= 0; cy--) {
                        M_SELECT_CELL_YZ.invoke(nc, cy, cz);
                        for (int ky = cellH - 1; ky >= 0; ky--) {
                            int blockY = (actualMinCellY + cy) * cellH + ky;
                            int ry = blockY & 15;
                            int sIdx = chunk.getSectionIndex(blockY);
                            if (pIdx != sIdx) { pIdx = sIdx; sec = chunk.getSection(sIdx); }
                            M_UPDATE_FOR_Y.invoke(nc, blockY, (double) ky / (double) cellH);
                            for (int kx = 0; kx < cw2; kx++) {
                                int blockX = bx + cx * cw2 + kx;
                                int rx = blockX & 15;
                                M_UPDATE_FOR_X.invoke(nc, blockX, (double) kx / (double) cw2);
                                for (int kz = 0; kz < cw2; kz++) {
                                    int blockZ = bz + cz * cw2 + kz;
                                    int rz = blockZ & 15;
                                    M_UPDATE_FOR_Z.invoke(nc, blockZ, (double) kz / (double) cw2);
                                    BlockState bs = (BlockState) M_GET_INTERP_STATE.invoke(nc);
                                    if (bs == null) bs = defBlock;
                                    bs = debugPreliminarySurfaceLevel(nc, blockX, blockY, blockZ, bs);
                                    if (bs != air && !SharedConstants.debugVoidTerrain(cp)) {
                                        sec.setBlockState(rx, ry, rz, bs, false);
                                        placed++;
                                        hmOcean.update(rx, blockY, rz, bs);
                                        hmSurface.update(rx, blockY, rz, bs);
                                        if (aquifer.shouldScheduleFluidUpdate() && !bs.getFluidState().isEmpty()) {
                                            mp.set(blockX, blockY, blockZ);
                                            chunk.markPosForPostprocessing(mp);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            InfFarlands.LOGGER.info("fillSegment chunk={} range=[{},{}] placed={}", cp, segStart, segEnd, placed);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Apply the real SurfaceRule to the window we just filled.
     * Only iterates columns whose heightmap is within or above
     * the window, walking down from surfaceY to windowBottom.
     * No LHA replacement, no heightmap cap, no custom NoiseChunk.
     */
    @Unique
    private void applySurface(ServerLevel level, ChunkAccess chunk,
            NoiseGeneratorSettings genSettings, RandomState randomState,
            int minSection, int maxSection) {
        try {
            int windowBottom = minSection * 16;
            BlockState defaultBlock = genSettings.defaultBlock();

            // Create NoiseChunk with raw NoiseSettings, not clamped to
            // LevelChunk window LHA (which would shift surface rules).
            NoiseSettings origNS = genSettings.noiseSettings();
            NoiseChunk nc = CTOR_NOISE_CHUNK.newInstance(
                    16 / (1 << origNS.noiseSizeHorizontal()), randomState,
                    chunk.getPos().getMinBlockX(), chunk.getPos().getMinBlockZ(),
                    origNS,
                    (DensityFunctions.BeardifierOrMarker) Beardifier.forStructuresInChunk(
                            level.structureManager(), chunk.getPos()),
                    genSettings, this.globalFluidPicker.get(), Blender.empty());

            // Reflect protected SurfaceRules.Context and SurfaceRule
            Class<?> ctxClass = Class.forName(
                    "net.minecraft.world.level.levelgen.SurfaceRules$Context");
            Constructor<?> ctxCtor = ctxClass.getDeclaredConstructor(
                    SurfaceSystem.class, RandomState.class, ChunkAccess.class, NoiseChunk.class,
                    java.util.function.Function.class, Registry.class, WorldGenerationContext.class);
            ctxCtor.setAccessible(true);
            Object context = ctxCtor.newInstance(new Object[]{
                    randomState.surfaceSystem(), randomState, chunk, nc,
                    (java.util.function.Function<BlockPos, Holder<Biome>>) level.getBiomeManager()::getBiome,
                    level.registryAccess().registryOrThrow(Registries.BIOME),
                    new WorldGenerationContext((NoiseBasedChunkGenerator) (Object) this, level)});

            Method updateXZ = ctxClass.getDeclaredMethod("updateXZ", int.class, int.class);
            updateXZ.setAccessible(true);
            Method updateY = ctxClass.getDeclaredMethod("updateY", int.class, int.class, int.class, int.class, int.class, int.class);
            updateY.setAccessible(true);

            Object rule = genSettings.surfaceRule().getClass()
                    .getDeclaredMethod("apply", ctxClass)
                    .invoke(genSettings.surfaceRule(), context);
            Method tryApply = rule.getClass().getDeclaredMethod("tryApply", int.class, int.class, int.class);
            tryApply.setAccessible(true);

            BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
            int bx = chunk.getPos().getMinBlockX();
            int bz = chunk.getPos().getMinBlockZ();

            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    // Find surface by scanning from window top, since extreme-Y
                    // sections don't update the heightmap (to keep client compat).
                    int surfaceY = -1;
                    for (int y = (maxSection + 1) * 16 - 1; y >= windowBottom; y--) {
                        if (!chunk.getBlockState(mpos.set(bx + x, y, bz + z)).isAir()) {
                            surfaceY = y;
                            break;
                        }
                    }
                    if (surfaceY < 0) continue;

                    updateXZ.invoke(context, bx + x, bz + z);
                    int stoneAbove = 0;
                    for (int y = surfaceY; y >= windowBottom; y--) {
                        BlockState block = chunk.getBlockState(mpos.set(bx + x, y, bz + z));
                        if (block == defaultBlock) {
                            stoneAbove++;
                            updateY.invoke(context, stoneAbove, 0, Integer.MIN_VALUE, bx + x, y, bz + z);
                            BlockState result = (BlockState) tryApply.invoke(rule, bx + x, y, bz + z);
                            if (result != null) {
                                chunk.setBlockState(mpos, result, false);
                            }
                        } else if (block.isAir()) {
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

    // ---- common fill ----

    @Unique
    private ChunkAccess doFillRange(Blender blender, StructureManager structureManager, RandomState random,
            ChunkAccess chunk, int minSection, int maxSection) {
        try {
            NoiseChunk nc = chunk.getOrCreateNoiseChunk(
                    p -> createNoiseChunk(p, structureManager, blender, random));
            NoiseSettings ns = this.settings.value().noiseSettings()
                    .clampToHeightAccessor(chunk.getHeightAccessorForGeneration());
            int cellH = ns.getCellHeight();
            int minCellY = Mth.floorDiv(ns.minY(), cellH);
            int cellCountY = Mth.floorDiv(ns.height(), cellH);
            return doFillRangeWithNoiseChunk(nc, chunk, minSection, maxSection, minCellY, cellCountY);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Unique
    @SuppressWarnings("null")
    private ChunkAccess doFillRangeWithNoiseChunk(NoiseChunk noisechunk, ChunkAccess chunk,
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

            int totalSections = chunk.getMaxSection() - chunk.getMinSection();
            for (int i = 0; i < totalSections; i++) {
                chunk.getSection(i);
            }

            for (int cx = 0; cx < cellsX; cx++) {
                M_ADVANCE_CELL_X.invoke(noisechunk, cx);
                for (int cz = 0; cz < cellsZ; cz++) {
                    fillCellColumn(noisechunk, chunk, minSection, maxSection, minCellY, cellCountY,
                            ch, cw, cx, cz, baseX, baseZ, hmOcean, hmSurface, aquifer, mpos, cpos);
                }
            }
            return chunk;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("null")
    private void fillCellColumn(
            NoiseChunk noisechunk, ChunkAccess chunk,
            int minSection, int maxSection,
            int minCellY, int cellCountY,
            int ch, int cw, int cx, int cz,
            int baseX, int baseZ,
            Heightmap hmOcean, Heightmap hmSurface,
            Aquifer aquifer, BlockPos.MutableBlockPos mpos,
            ChunkPos cpos) throws Exception {
        int cyStart = Math.max(0, minSection * 16 / ch - minCellY);
        int cyEnd = Math.min(cellCountY - 1, (maxSection * 16 + 15) / ch - minCellY);
        if (cyStart > cyEnd) return;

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
                        if (bs == null) bs = settings.value().defaultBlock();
                        bs = debugPreliminarySurfaceLevel(noisechunk, blockX, blockY, blockZ, bs);
                        if (bs != Blocks.AIR.defaultBlockState() && !SharedConstants.debugVoidTerrain(cpos)) {
                            section.setBlockState(rx, ry, rz, bs, false);
                            if (blockY < 320) {
                                hmOcean.update(rx, blockY, rz, bs);
                                hmSurface.update(rx, blockY, rz, bs);
                            }
                            if (aquifer.shouldScheduleFluidUpdate() && !bs.getFluidState().isEmpty()) {
                                if (chunk instanceof ProtoChunk) {
                                    mpos.set(blockX, blockY, blockZ);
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
