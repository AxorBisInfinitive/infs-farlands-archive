package com.inf.farlands.mixin;

import com.inf.farlands.HashUtil;
import com.inf.farlands.IntBlockPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.level.lighting.SkyLightEngine;
import net.minecraft.world.level.lighting.SkyLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(SkyLightEngine.class)
public abstract class SkyLightEngineMixin {

    @Shadow private SkyLightSectionStorage storage;
    @Shadow private BlockPos.MutableBlockPos mutablePos;
    @Shadow protected abstract int getLowestSourceY(int x, int z, int defaultReturnValue);
    @Shadow private void updateSourcesInColumn(int x, int z, int lowestY) {}
    @Shadow private boolean crossedSectionEdge(Direction direction, int x, int z) { return false; }
    @Shadow private static long REMOVE_SKY_SOURCE_ENTRY;
    @Shadow private static long ADD_SKY_SOURCE_ENTRY;
    @Shadow private static long PULL_LIGHT_IN_ENTRY;
    @Shadow private static long REMOVE_TOP_SKY_SOURCE_ENTRY;
    @Shadow protected abstract void enqueueDecrease(long packedPos, long queueEntry);
    @Shadow protected abstract void enqueueIncrease(long packedPos, long queueEntry);
    @Shadow protected abstract BlockState getState(BlockPos pos);
    @Shadow protected abstract int getOpacity(BlockState state, BlockPos pos);
    @Shadow protected abstract boolean shapeOccludes(long packedPos, BlockState stateA, long neighborPos, BlockState stateB, Direction dir);
    @Shadow private static boolean isEmptyShape(BlockState state) { return false; }
    @Shadow private static boolean isSourceLevel(int level) { return false; }
    @Shadow private static Direction[] PROPAGATION_DIRECTIONS;

    // --- Reflection bridges for protected LayerLightSectionStorage methods ---
    // Called via SkyLightSectionStorage which extends LayerLightSectionStorage —
    // the concrete class IS in the target package at runtime, but the
    // compiler rejects the call from our package. Reflection bypasses this.

    private static final java.lang.reflect.Method STORAGE_LIGHT_ON_IN_SECTION;
    private static final java.lang.reflect.Method STORAGE_STORING_LIGHT_FOR_SECTION;
    private static final java.lang.reflect.Method STORAGE_GET_STORED_LEVEL;
    private static final java.lang.reflect.Method STORAGE_SET_STORED_LEVEL;
    private static final java.lang.reflect.Method STORAGE_HAS_LIGHT_DATA_AT_OR_BELOW;
    private static final java.lang.reflect.Method STORAGE_IS_ABOVE_DATA;
    static {
        try {
            STORAGE_LIGHT_ON_IN_SECTION =
                net.minecraft.world.level.lighting.LayerLightSectionStorage.class
                    .getDeclaredMethod("lightOnInSection", Long.TYPE);
            STORAGE_LIGHT_ON_IN_SECTION.setAccessible(true);
            STORAGE_STORING_LIGHT_FOR_SECTION =
                net.minecraft.world.level.lighting.LayerLightSectionStorage.class
                    .getDeclaredMethod("storingLightForSection", Long.TYPE);
            STORAGE_STORING_LIGHT_FOR_SECTION.setAccessible(true);
            STORAGE_GET_STORED_LEVEL =
                net.minecraft.world.level.lighting.LayerLightSectionStorage.class
                    .getDeclaredMethod("getStoredLevel", Long.TYPE);
            STORAGE_GET_STORED_LEVEL.setAccessible(true);
            STORAGE_SET_STORED_LEVEL =
                net.minecraft.world.level.lighting.LayerLightSectionStorage.class
                    .getDeclaredMethod("setStoredLevel", Long.TYPE, Integer.TYPE);
            STORAGE_SET_STORED_LEVEL.setAccessible(true);
            STORAGE_HAS_LIGHT_DATA_AT_OR_BELOW =
                net.minecraft.world.level.lighting.SkyLightSectionStorage.class
                    .getDeclaredMethod("hasLightDataAtOrBelow", Integer.TYPE);
            STORAGE_HAS_LIGHT_DATA_AT_OR_BELOW.setAccessible(true);
            STORAGE_IS_ABOVE_DATA =
                net.minecraft.world.level.lighting.SkyLightSectionStorage.class
                    .getDeclaredMethod("isAboveData", Long.TYPE);
            STORAGE_IS_ABOVE_DATA.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private boolean storageLightOnInSection(long sec) {
        try { return (boolean) STORAGE_LIGHT_ON_IN_SECTION.invoke(storage, sec); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private boolean storageStoringLightForSection(long sec) {
        try { return (boolean) STORAGE_STORING_LIGHT_FOR_SECTION.invoke(storage, sec); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private int storageGetStoredLevel(long pos) {
        try { return (int) STORAGE_GET_STORED_LEVEL.invoke(storage, pos); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private void storageSetStoredLevel(long pos, int level) {
        try { STORAGE_SET_STORED_LEVEL.invoke(storage, pos, level); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private boolean storageHasLightDataAtOrBelow(int y) {
        try { return (boolean) STORAGE_HAS_LIGHT_DATA_AT_OR_BELOW.invoke(storage, y); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private boolean storageIsAboveData(long sec) {
        try { return (boolean) STORAGE_IS_ABOVE_DATA.invoke(storage, sec); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    // === checkNode ===

    @Overwrite
    protected void checkNode(long levelPos) {
        IntBlockPos bp = HashUtil.blockLookup.get(levelPos);
        if (bp != null) {
            checkNodeWithPos(bp.x, bp.y, bp.z, levelPos);
        } else {
            checkNodeWithPos(
                BlockPos.getX(levelPos), BlockPos.getY(levelPos), BlockPos.getZ(levelPos), levelPos
            );
        }
    }

    private void checkNodeWithPos(int x, int y, int z, long levelPos) {
        long l = SectionPos.blockToSection(levelPos);
        int i1 = storageLightOnInSection(l) ? this.getLowestSourceY(x, z, Integer.MAX_VALUE) : Integer.MAX_VALUE;
        if (i1 != Integer.MAX_VALUE) {
            this.updateSourcesInColumn(x, z, i1);
        }

        if (storageStoringLightForSection(l)) {
            boolean flag = y >= i1;
            if (flag) {
                this.enqueueDecrease(levelPos, REMOVE_SKY_SOURCE_ENTRY);
                this.enqueueIncrease(levelPos, ADD_SKY_SOURCE_ENTRY);
            } else {
                int j1 = storageGetStoredLevel(levelPos);
                if (j1 > 0) {
                    storageSetStoredLevel(levelPos, 0);
                    this.enqueueDecrease(levelPos, LightEngine.QueueEntry.decreaseAllDirections(j1));
                } else {
                    this.enqueueDecrease(levelPos, PULL_LIGHT_IN_ENTRY);
                }
            }
        }
    }

    // === countEmptySectionsBelowIfAtBorder ===

    @Overwrite
    private int countEmptySectionsBelowIfAtBorder(long packedPos) {
        IntBlockPos bp = HashUtil.blockLookup.get(packedPos);
        if (bp != null) {
            return countEmptySectionsBelowIfAtBorder(bp.x, bp.y, bp.z);
        }
        return countEmptySectionsBelowIfAtBorder(
            BlockPos.getX(packedPos), BlockPos.getY(packedPos), BlockPos.getZ(packedPos)
        );
    }

    private int countEmptySectionsBelowIfAtBorder(int x, int y, int z) {
        int j = SectionPos.sectionRelative(y);
        if (j != 0) return 0;
        int i1 = SectionPos.sectionRelative(x);
        int j1 = SectionPos.sectionRelative(z);
        if (i1 != 0 && i1 != 15 && j1 != 0 && j1 != 15) return 0;
        int k1 = SectionPos.blockToSectionCoord(x);
        int l1 = SectionPos.blockToSectionCoord(y);
        int i2 = SectionPos.blockToSectionCoord(z);
        int j2 = 0;
        while (!storageStoringLightForSection(SectionPos.asLong(k1, l1 - j2 - 1, i2))
                && storageHasLightDataAtOrBelow(l1 - j2 - 1)) {
            j2++;
        }
        return j2;
    }

    // === propagateFromEmptySections ===

    @Overwrite
    private void propagateFromEmptySections(long packedPos, Direction direction, int level,
                                            boolean shouldIncrease, int emptySections) {
        IntBlockPos bp = HashUtil.blockLookup.get(packedPos);
        if (bp != null) {
            propagateFromEmptySections(bp.x, bp.y, bp.z, direction, level, shouldIncrease, emptySections);
        } else {
            propagateFromEmptySections(
                BlockPos.getX(packedPos), BlockPos.getY(packedPos), BlockPos.getZ(packedPos),
                direction, level, shouldIncrease, emptySections
            );
        }
    }

    private void propagateFromEmptySections(int x, int y, int z, Direction direction, int level,
                                            boolean shouldIncrease, int emptySections) {
        if (emptySections == 0) return;
        if (!crossedSectionEdge(direction, SectionPos.sectionRelative(x), SectionPos.sectionRelative(z))) return;

        int l = SectionPos.blockToSectionCoord(x);
        int i1 = SectionPos.blockToSectionCoord(z);
        int j1 = SectionPos.blockToSectionCoord(y) - 1;
        int k1 = j1 - emptySections + 1;

        while (j1 >= k1) {
            if (!storageStoringLightForSection(SectionPos.asLong(l, j1, i1))) {
                j1--;
            } else {
                int l1 = SectionPos.sectionToBlockCoord(j1);
                for (int i2 = 15; i2 >= 0; i2--) {
                    long j2 = BlockPos.asLong(x, l1 + i2, z);
                    if (shouldIncrease) {
                        storageSetStoredLevel(j2, level);
                        if (level > 1) {
                            this.enqueueIncrease(j2,
                                LightEngine.QueueEntry.increaseSkipOneDirection(level, true, direction.getOpposite()));
                        }
                    } else {
                        storageSetStoredLevel(j2, 0);
                        this.enqueueDecrease(j2,
                            LightEngine.QueueEntry.decreaseSkipOneDirection(level, direction.getOpposite()));
                    }
                }
                j1--;
            }
        }
    }

    // === propagateIncrease ===

    @Overwrite
    protected void propagateIncrease(long packedPos, long queueEntry, int lightLevel) {
        IntBlockPos src = HashUtil.blockLookup.get(packedPos);
        int sx, sy, sz;
        if (src != null) { sx = src.x; sy = src.y; sz = src.z; }
        else { sx = BlockPos.getX(packedPos); sy = BlockPos.getY(packedPos); sz = BlockPos.getZ(packedPos); }

        int i = thisCountEmptySectionsBelowIfAtBorder(sx, sy, sz);
        net.minecraft.world.level.block.state.BlockState blockstate = null;

        for (Direction direction : PROPAGATION_DIRECTIONS) {
            if (LightEngine.QueueEntry.shouldPropagateInDirection(queueEntry, direction)) {
                int nx = sx + direction.getStepX();
                int ny = sy + direction.getStepY();
                int nz = sz + direction.getStepZ();
                long nKey = HashUtil.hashPos((long)nx, (long)ny, (long)nz);
                HashUtil.blockLookup.put(nKey, new IntBlockPos(nx, ny, nz));

                long nSec = SectionPos.blockToSection(nKey);
                if (storageStoringLightForSection(nSec)) {
                    int k = storageGetStoredLevel(nKey);
                    int l = lightLevel - 1;
                    if (l > k) {
                        this.mutablePos.set(nx, ny, nz);
                        net.minecraft.world.level.block.state.BlockState blockstate1 = getState(this.mutablePos);
                        int i1 = lightLevel - getOpacity(blockstate1, this.mutablePos);
                        if (i1 > k) {
                            if (blockstate == null) {
                                blockstate = LightEngine.QueueEntry.isFromEmptyShape(queueEntry)
                                    ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
                                    : getState(this.mutablePos.set(sx, sy, sz));
                            }
                            if (!shapeOccludes(packedPos, blockstate, nKey, blockstate1, direction)) {
                                storageSetStoredLevel(nKey, i1);
                                if (i1 > 1) {
                                    this.enqueueIncrease(nKey,
                                        LightEngine.QueueEntry.increaseSkipOneDirection(i1, isEmptyShape(blockstate1), direction.getOpposite()));
                                }
                                propagateFromEmptySections(nKey, direction, i1, true, i);
                            }
                        }
                    }
                }
            }
        }
    }

    // === propagateDecrease ===

    @Overwrite
    protected void propagateDecrease(long packedPos, long lightLevel) {
        IntBlockPos src = HashUtil.blockLookup.get(packedPos);
        int sx, sy, sz;
        if (src != null) { sx = src.x; sy = src.y; sz = src.z; }
        else { sx = BlockPos.getX(packedPos); sy = BlockPos.getY(packedPos); sz = BlockPos.getZ(packedPos); }

        int i = thisCountEmptySectionsBelowIfAtBorder(sx, sy, sz);
        int j = LightEngine.QueueEntry.getFromLevel(lightLevel);

        for (Direction direction : PROPAGATION_DIRECTIONS) {
            if (LightEngine.QueueEntry.shouldPropagateInDirection(lightLevel, direction)) {
                int nx = sx + direction.getStepX();
                int ny = sy + direction.getStepY();
                int nz = sz + direction.getStepZ();
                long nKey = HashUtil.hashPos((long)nx, (long)ny, (long)nz);
                HashUtil.blockLookup.put(nKey, new IntBlockPos(nx, ny, nz));

                long nSec = SectionPos.blockToSection(nKey);
                if (storageStoringLightForSection(nSec)) {
                    int k = storageGetStoredLevel(nKey);
                    if (k != 0) {
                        if (k <= j - 1) {
                            storageSetStoredLevel(nKey, 0);
                            this.enqueueDecrease(nKey,
                                LightEngine.QueueEntry.decreaseSkipOneDirection(k, direction.getOpposite()));
                            propagateFromEmptySections(nKey, direction, k, false, i);
                        } else {
                            this.enqueueIncrease(nKey,
                                LightEngine.QueueEntry.increaseOnlyOneDirection(k, false, direction.getOpposite()));
                        }
                    }
                }
            }
        }
    }

    // Inlined version of countEmptySectionsBelowIfAtBorder that takes int coords
    // (avoids double CHM lookup from the propagate methods)
    private int thisCountEmptySectionsBelowIfAtBorder(int x, int y, int z) {
        int j = SectionPos.sectionRelative(y);
        if (j != 0) return 0;
        int i1 = SectionPos.sectionRelative(x);
        int j1 = SectionPos.sectionRelative(z);
        if (i1 != 0 && i1 != 15 && j1 != 0 && j1 != 15) return 0;
        int k1 = SectionPos.blockToSectionCoord(x);
        int l1 = SectionPos.blockToSectionCoord(y);
        int i2 = SectionPos.blockToSectionCoord(z);
        int j2 = 0;
        while (!storageStoringLightForSection(SectionPos.asLong(k1, l1 - j2 - 1, i2))
                && storageHasLightDataAtOrBelow(l1 - j2 - 1)) {
            j2++;
        }
        return j2;
    }

    // === addSourcesAbove: eliminate SectionPos.y(i1) ===

    @Overwrite
    private void addSourcesAbove(int x, int z, int maxY, int bottomSectionY) {
        int i = SectionPos.blockToSectionCoord(x);
        int j = SectionPos.blockToSectionCoord(z);
        int k = Math.max(
            Math.max(this.getLowestSourceY(x - 1, z, Integer.MIN_VALUE), this.getLowestSourceY(x + 1, z, Integer.MIN_VALUE)),
            Math.max(this.getLowestSourceY(x, z - 1, Integer.MIN_VALUE), this.getLowestSourceY(x, z + 1, Integer.MIN_VALUE))
        );
        int l = Math.max(maxY, bottomSectionY);
        int secY = SectionPos.blockToSectionCoord(l);
        for (long i1 = SectionPos.asLong(i, secY, j);
             !storageIsAboveData(i1);
             i1 = SectionPos.offset(i1, Direction.UP), secY++) {
            if (storageStoringLightForSection(i1)) {
                int j1 = SectionPos.sectionToBlockCoord(secY);
                int k1 = j1 + 15;
                for (int l1 = Math.max(j1, l); l1 <= k1; l1++) {
                    long i2 = BlockPos.asLong(x, l1, z);
                    if (isSourceLevel(storageGetStoredLevel(i2))) return;
                    storageSetStoredLevel(i2, 15);
                    if (l1 < k || l1 == maxY) {
                        this.enqueueIncrease(i2, ADD_SKY_SOURCE_ENTRY);
                    }
                }
            }
        }
    }
}
