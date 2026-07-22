package com.inf.farlands.mixin;

import com.inf.farlands.HashUtil;
import com.inf.farlands.IntBlockPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.BlockLightEngine;
import net.minecraft.world.level.lighting.BlockLightSectionStorage;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(BlockLightEngine.class)
public abstract class BlockLightEngineMixin {

    @Shadow private BlockPos.MutableBlockPos mutablePos;
    @Shadow private BlockLightSectionStorage storage;
    @Shadow protected abstract int getEmission(long packedPos, BlockState state);
    @Shadow protected abstract BlockState getState(BlockPos pos);
    @Shadow protected abstract int getOpacity(BlockState state, BlockPos pos);
    @Shadow protected abstract boolean shapeOccludes(long packedPos, BlockState stateA, long neighborPos, BlockState stateB, Direction dir);
    @Shadow protected abstract void enqueueDecrease(long packedPos, long queueEntry);
    @Shadow protected abstract void enqueueIncrease(long packedPos, long queueEntry);
    @Shadow private static boolean isEmptyShape(BlockState state) { return false; }
    @Shadow private static long PULL_LIGHT_IN_ENTRY;
    @Shadow private static Direction[] PROPAGATION_DIRECTIONS;

    // --- Reflection bridges ---
    private static final java.lang.reflect.Method STORAGE_STORING_LIGHT_FOR_SECTION;
    private static final java.lang.reflect.Method STORAGE_GET_STORED_LEVEL;
    private static final java.lang.reflect.Method STORAGE_SET_STORED_LEVEL;
    static {
        try {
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
        } catch (Exception e) { throw new RuntimeException(e); }
    }
    private boolean storageStoring(long sec) { try { return (boolean) STORAGE_STORING_LIGHT_FOR_SECTION.invoke(storage, sec); } catch (Exception e) { throw new RuntimeException(e); } }
    private int storageGet(long pos) { try { return (int) STORAGE_GET_STORED_LEVEL.invoke(storage, pos); } catch (Exception e) { throw new RuntimeException(e); } }
    private void storageSet(long pos, int level) { try { STORAGE_SET_STORED_LEVEL.invoke(storage, pos, level); } catch (Exception e) { throw new RuntimeException(e); } }

    // === propagateIncrease ===

    @Overwrite
    protected void propagateIncrease(long packedPos, long queueEntry, int lightLevel) {
        IntBlockPos src = HashUtil.blockLookup.get(packedPos);
        int sx, sy, sz;
        if (src != null) { sx = src.x; sy = src.y; sz = src.z; }
        else { sx = BlockPos.getX(packedPos); sy = BlockPos.getY(packedPos); sz = BlockPos.getZ(packedPos); }

        BlockState blockstate = null;
        for (Direction direction : PROPAGATION_DIRECTIONS) {
            if (LightEngine.QueueEntry.shouldPropagateInDirection(queueEntry, direction)) {
                int nx = sx + direction.getStepX();
                int ny = sy + direction.getStepY();
                int nz = sz + direction.getStepZ();
                long nKey = HashUtil.hashPos((long)nx, (long)ny, (long)nz);
                HashUtil.blockLookup.put(nKey, new IntBlockPos(nx, ny, nz));

                long nSec = SectionPos.blockToSection(nKey);
                if (storageStoring(nSec)) {
                    int k = storageGet(nKey);
                    int l = lightLevel - 1;
                    if (l > k) {
                        mutablePos.set(nx, ny, nz);
                        BlockState blockstate1 = getState(mutablePos);
                        int i1 = lightLevel - getOpacity(blockstate1, mutablePos);
                        if (i1 > k) {
                            if (blockstate == null) {
                                blockstate = LightEngine.QueueEntry.isFromEmptyShape(queueEntry)
                                    ? Blocks.AIR.defaultBlockState()
                                    : getState(mutablePos.set(sx, sy, sz));
                            }
                            if (!shapeOccludes(packedPos, blockstate, nKey, blockstate1, direction)) {
                                storageSet(nKey, i1);
                                if (i1 > 1) {
                                    enqueueIncrease(nKey,
                                        LightEngine.QueueEntry.increaseSkipOneDirection(i1, isEmptyShape(blockstate1), direction.getOpposite()));
                                }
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

        int i = LightEngine.QueueEntry.getFromLevel(lightLevel);
        for (Direction direction : PROPAGATION_DIRECTIONS) {
            if (LightEngine.QueueEntry.shouldPropagateInDirection(lightLevel, direction)) {
                int nx = sx + direction.getStepX();
                int ny = sy + direction.getStepY();
                int nz = sz + direction.getStepZ();
                long nKey = HashUtil.hashPos((long)nx, (long)ny, (long)nz);
                HashUtil.blockLookup.put(nKey, new IntBlockPos(nx, ny, nz));

                long nSec = SectionPos.blockToSection(nKey);
                if (storageStoring(nSec)) {
                    int k = storageGet(nKey);
                    if (k != 0) {
                        if (k <= i - 1) {
                            BlockState blockstate = getState(mutablePos.set(nx, ny, nz));
                            int l = getEmission(nKey, blockstate);
                            storageSet(nKey, 0);
                            if (l < k) {
                                enqueueDecrease(nKey,
                                    LightEngine.QueueEntry.decreaseSkipOneDirection(k, direction.getOpposite()));
                            }
                            if (l > 0) {
                                enqueueIncrease(nKey,
                                    LightEngine.QueueEntry.increaseLightFromEmission(l, isEmptyShape(blockstate)));
                            }
                        } else {
                            enqueueIncrease(nKey,
                                LightEngine.QueueEntry.increaseOnlyOneDirection(k, false, direction.getOpposite()));
                        }
                    }
                }
            }
        }
    }
}
