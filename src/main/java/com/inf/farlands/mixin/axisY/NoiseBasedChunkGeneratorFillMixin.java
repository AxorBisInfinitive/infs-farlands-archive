package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Supplier;

import com.inf.farlands.Config;
import com.inf.farlands.InfFarlands;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.biome.Biome;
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

    private static final Field F_LHA;
    static {
        try {
            F_LHA = ChunkAccess.class.getDeclaredField("levelHeightAccessor");
            F_LHA.setAccessible(true);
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
    @Unique
    public void fillWindowSections(ServerLevel level, ChunkAccess chunk, int minSection, int maxSection) {
        try {
            // Scan for contiguous gap segments.
            Field allF = ChunkAccess.class.getDeclaredField("allSections");
            allF.setAccessible(true);
            @SuppressWarnings("unchecked")
            java.util.Map<Integer, LevelChunkSection> all =
                    (java.util.Map<Integer, LevelChunkSection>) allF.get(chunk);

            NoiseGeneratorSettings genSettings = this.settings.value();
            NoiseSettings orig = genSettings.noiseSettings();
            int noiseH = orig.noiseSizeHorizontal();
            int noiseV = orig.noiseSizeVertical();
            int cellW = 1 << noiseH;

            RandomState randomState = level.getChunkSource().randomState();
            Beardifier beardifier = Beardifier.forStructuresInChunk(
                    level.structureManager(), chunk.getPos());
            int cellCountXZ = 16 / cellW;

            int segStart = -1;
            for (int sy = minSection; sy <= maxSection; sy++) {
                LevelChunkSection s = all.get(sy);
                if (s == null || s.hasOnlyAir()) {
                    if (segStart < 0) segStart = sy;
                } else if (segStart >= 0) {
                    // End of a gap segment — fill it
                    int segEnd = sy - 1;
                    fillSegment(level, chunk, genSettings, noiseH, noiseV, cellW,
                            randomState, beardifier, cellCountXZ, segStart, segEnd);
                    segStart = -1;
                }
            }
            // Handle trailing segment
            if (segStart >= 0) {
                fillSegment(level, chunk, genSettings, noiseH, noiseV, cellW,
                        randomState, beardifier, cellCountXZ, segStart, maxSection);
            }

            applySurfaceInWindow(level, chunk, genSettings, randomState, cellCountXZ,
                    noiseH, noiseV, minSection, maxSection);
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

            doFillRangeWithNoiseChunk(nc, chunk, segStart, segEnd,
                    actualMinCellY, actualCellCountY);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Run the real SurfaceSystem on the window we just filled.
     * Temporarily replaces chunk.levelHeightAccessor with a wrapper
     * whose getMinBuildHeight() returns the window bottom so the
     * surface loop only walks the 34-section window instead of
     * iterating from 134M down to -64.
     */
    @Unique
    private void applySurfaceInWindow(ServerLevel level, ChunkAccess chunk,
            NoiseGeneratorSettings genSettings, RandomState randomState,
            int cellCountXZ, int noiseH, int noiseV,
            int minSection, int maxSection) {
        try {
            LevelHeightAccessor origLHA = (LevelHeightAccessor) F_LHA.get(chunk);
            // Allow enough depth for stone-column search to find non-stone
            // (deepslate/bedrock) without the outer loop being huge.
            int depthBottom = origLHA.getMinBuildHeight();
            int windowBottom = minSection * 16;
            final int capY = windowBottom + 32;
            LevelHeightAccessor surfaceLHA = new LevelHeightAccessor() {
                public int getMinBuildHeight() { return depthBottom; }
                public int getMaxBuildHeight() { return Config.worldGenMaxY; }
                public int getHeight() { return origLHA.getHeight(); }
                public int getMinSection() { return origLHA.getMinSection(); }
                public int getMaxSection() { return origLHA.getMaxSection(); }
                public int getSectionsCount() { return origLHA.getSectionsCount(); }
                public int getSectionYFromSectionIndex(int i) { return origLHA.getSectionYFromSectionIndex(i); }
                public int getSectionIndexFromSectionY(int y) { return origLHA.getSectionIndexFromSectionY(y); }
                public int getSectionIndex(int y) { return origLHA.getSectionIndex(y); }
                public boolean isOutsideBuildHeight(int y) { return origLHA.isOutsideBuildHeight(y); }
            };
            F_LHA.set(chunk, surfaceLHA);

            // Cap heightmap to capY so the outer loop doesn't iterate 134M times.
            // buildSurface walks from heightmap down to getMinBuildHeight.
            Heightmap hm = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
            int[] origHm = new int[256];
            int hmCaps = 0;
            for (int i = 0; i < 256; i++) {
                int h = hm.getFirstAvailable(i & 15, i >> 4);
                origHm[i] = h;
                if (h > capY) {
                    hm.update(i & 15, capY, i >> 4, Blocks.STONE.defaultBlockState());
                    hmCaps++;
                }
            }

            Beardifier beardifier = Beardifier.forStructuresInChunk(
                    level.structureManager(), chunk.getPos());
            NoiseChunk nc = CTOR_NOISE_CHUNK.newInstance(
                    cellCountXZ, randomState,
                    chunk.getPos().getMinBlockX(), chunk.getPos().getMinBlockZ(),
                    CTOR_NOISE_SETTINGS.newInstance(
                            minSection * 16, (maxSection - minSection + 1) * 16, noiseH, noiseV),
                    (DensityFunctions.BeardifierOrMarker) beardifier,
                    genSettings, this.globalFluidPicker.get(), Blender.empty());

            randomState.surfaceSystem().buildSurface(
                    randomState,
                    level.getBiomeManager(),
                    level.registryAccess().registryOrThrow(Registries.BIOME),
                    genSettings.useLegacyRandomSource(),
                    new WorldGenerationContext((NoiseBasedChunkGenerator) (Object) this, level),
                    chunk,
                    nc,
                    genSettings.surfaceRule());

            // Restore original heightmap
            for (int i = 0; i < 256; i++) {
                if (origHm[i] > capY) {
                    hm.update(i & 15, origHm[i], i >> 4, Blocks.STONE.defaultBlockState());
                }
            }
            F_LHA.set(chunk, origLHA);

            // Log
            int maxH = 0, maxX = 0, maxZ = 0;
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int h = hm.getFirstAvailable(x, z);
                    if (h > maxH) { maxH = h; maxX = x; maxZ = z; }
                }
            }
            BlockPos mp = new BlockPos(chunk.getPos().getMinBlockX() + maxX, maxH,
                    chunk.getPos().getMinBlockZ() + maxZ);
            BlockState top = chunk.getBlockState(mp);
            InfFarlands.LOGGER.warn("[SURFACE] chunk={} window=[{},{}] hmCaps={} maxH={} at({},{}) top={}",
                    chunk.getPos(), minSection, maxSection, hmCaps, maxH, maxX, maxZ, top);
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
