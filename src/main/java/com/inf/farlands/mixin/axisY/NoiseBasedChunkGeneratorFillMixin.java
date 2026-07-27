package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Method;

import com.inf.farlands.HashUtil;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseBasedChunkGeneratorFillMixin {

    @Shadow
    protected Holder<NoiseGeneratorSettings> settings;

    @Shadow
    public abstract NoiseChunk createNoiseChunk(ChunkAccess chunk, StructureManager manager, Blender blender,
            RandomState random);

    @Shadow
    public abstract BlockState debugPreliminarySurfaceLevel(
            NoiseChunk noisechunk, int x, int y, int z, BlockState state);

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
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static boolean outsideRange(ChunkAccess chunk, int sectionY) {
        long key = chunk.getPos().toLong();
        int[] range = HashUtil.chunkRanges.get(key);
        if (range != null) {
            return sectionY < range[0] || sectionY > range[1];
        }
        // No player: generate vanilla overworld core terrain only
        return sectionY < -4 || sectionY > 19;
    }

    @SuppressWarnings("null")
    @Overwrite
    private ChunkAccess doFill(Blender blender, StructureManager structureManager, RandomState random,
            ChunkAccess chunk, int minCellY, int cellCountY) {
        try {
            NoiseChunk noisechunk = chunk.getOrCreateNoiseChunk(
                    p -> createNoiseChunk(p, structureManager, blender, random));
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
            long key = chunk.getPos().toLong();
            int[] range = HashUtil.chunkRanges.get(key);

            for (int cx = 0; cx < cellsX; cx++) {
                M_ADVANCE_CELL_X.invoke(noisechunk, cx);
                for (int cz = 0; cz < cellsZ; cz++) {
                    int prevSecIdx = chunk.getSectionsCount() - 1;
                    LevelChunkSection section = chunk.getSection(prevSecIdx);

                    // Process each relevant section range
                    if (range != null) {
                        processCellRange(noisechunk, chunk, range[0], range[1], minCellY, cellCountY, ch,
                                cw, cx, cz, baseX, baseZ, hmOcean, hmSurface, aquifer, mpos, cpos);
                    }
                    processCellRange(noisechunk, chunk, -4, 19, minCellY, cellCountY, ch,
                            cw, cx, cz, baseX, baseZ, hmOcean, hmSurface, aquifer, mpos, cpos);
                }
            }
            return chunk;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void processCellRange(
            NoiseChunk noisechunk, ChunkAccess chunk,
            int minSection, int maxSection,
            int minCellY, int cellCountY, int ch, int cw,
            int cx, int cz, int baseX, int baseZ,
            Heightmap hmOcean, Heightmap hmSurface, Aquifer aquifer,
            BlockPos.MutableBlockPos mpos, ChunkPos cpos) throws Exception {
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
                                chunk.markPosForPostprocessing(mpos);
                            }
                        }
                    }
                }
            }
        }
    }
}
