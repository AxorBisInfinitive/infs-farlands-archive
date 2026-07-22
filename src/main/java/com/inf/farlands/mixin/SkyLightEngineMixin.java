package com.inf.farlands.mixin;

import com.inf.farlands.HashUtil;
import com.inf.farlands.IntBlockPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.level.lighting.SkyLightEngine;
import net.minecraft.world.level.lighting.SkyLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(SkyLightEngine.class)
public abstract class SkyLightEngineMixin {

    @Shadow private SkyLightSectionStorage storage;
    @Shadow protected abstract int getLowestSourceY(int x, int z, int defaultReturnValue);
    @Shadow private void updateSourcesInColumn(int x, int z, int lowestY) {}
    @Shadow private boolean crossedSectionEdge(Direction direction, int x, int z) { return false; }
    @Shadow private static long REMOVE_SKY_SOURCE_ENTRY;
    @Shadow private static long ADD_SKY_SOURCE_ENTRY;
    @Shadow private static long PULL_LIGHT_IN_ENTRY;
    @Shadow protected abstract void enqueueDecrease(long packedPos, long queueEntry);
    @Shadow protected abstract void enqueueIncrease(long packedPos, long queueEntry);

    // --- Reflection bridges for protected LayerLightSectionStorage methods ---
    // Called via SkyLightSectionStorage which extends LayerLightSectionStorage —
    // the concrete class IS in the target package at runtime, but the
    // compiler rejects the call from our package. Reflection bypasses this.

    private static final java.lang.reflect.Method STORAGE_LIGHT_ON_IN_SECTION;
    private static final java.lang.reflect.Method STORAGE_STORING_LIGHT_FOR_SECTION;
    private static final java.lang.reflect.Method STORAGE_GET_STORED_LEVEL;
    private static final java.lang.reflect.Method STORAGE_SET_STORED_LEVEL;
    private static final java.lang.reflect.Method STORAGE_HAS_LIGHT_DATA_AT_OR_BELOW;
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
}
