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
    @Shadow protected abstract void enqueueDecrease(long packedPos, long queueEntry);
    @Shadow protected abstract void enqueueIncrease(long packedPos, long queueEntry);
    @Shadow private static Direction[] PROPAGATION_DIRECTIONS;

    // === method3: block-level key → IntBlockPos ===
    private static IntBlockPos getBlockPos(long key) {
        IntBlockPos bp = HashUtil.blockLookup.get(key);
        return bp != null ? bp
            : new IntBlockPos(BlockPos.getX(key), BlockPos.getY(key), BlockPos.getZ(key));
    }

    // --- Reflection bridges (no refmap → can't @Shadow inherited methods) ---
    private static final java.lang.reflect.Method M_GET_EMISSION;
    private static final java.lang.reflect.Method M_GET_STATE;
    private static final java.lang.reflect.Method M_GET_OPACITY;
    private static final java.lang.reflect.Method M_SHAPE_OCCLUDES;
    private static final java.lang.reflect.Method M_IS_EMPTY_SHAPE;
    private static final java.lang.reflect.Method M_STORING;
    private static final java.lang.reflect.Method M_STORAGE_GET;
    private static final java.lang.reflect.Method M_STORAGE_SET;
    static {
        try {
            Class<?> le = LightEngine.class;
            M_GET_EMISSION = le.getDeclaredMethod("getEmission", Long.TYPE, BlockState.class);
            M_GET_EMISSION.setAccessible(true);
            M_GET_STATE = le.getDeclaredMethod("getState", BlockPos.class);
            M_GET_STATE.setAccessible(true);
            M_GET_OPACITY = le.getDeclaredMethod("getOpacity", BlockState.class, BlockPos.class);
            M_GET_OPACITY.setAccessible(true);
            M_SHAPE_OCCLUDES = le.getDeclaredMethod("shapeOccludes", Long.TYPE, BlockState.class, Long.TYPE, BlockState.class, Direction.class);
            M_SHAPE_OCCLUDES.setAccessible(true);
            M_IS_EMPTY_SHAPE = le.getDeclaredMethod("isEmptyShape", BlockState.class);
            M_IS_EMPTY_SHAPE.setAccessible(true);
            M_STORING = net.minecraft.world.level.lighting.LayerLightSectionStorage.class
                .getDeclaredMethod("storingLightForSection", Long.TYPE);
            M_STORING.setAccessible(true);
            M_STORAGE_GET = net.minecraft.world.level.lighting.LayerLightSectionStorage.class
                .getDeclaredMethod("getStoredLevel", Long.TYPE);
            M_STORAGE_GET.setAccessible(true);
            M_STORAGE_SET = net.minecraft.world.level.lighting.LayerLightSectionStorage.class
                .getDeclaredMethod("setStoredLevel", Long.TYPE, Integer.TYPE);
            M_STORAGE_SET.setAccessible(true);
        } catch (Exception e) { throw new RuntimeException(e); }
    }
    private int callGetEmission(long p, BlockState s)    { try { return (int) M_GET_EMISSION.invoke(this, p, s); } catch (Exception e) { throw new RuntimeException(e); } }
    private BlockState callGetState(BlockPos p)           { try { return (BlockState) M_GET_STATE.invoke(this, p); } catch (Exception e) { throw new RuntimeException(e); } }
    private int callGetOpacity(BlockState s, BlockPos p) { try { return (int) M_GET_OPACITY.invoke(this, s, p); } catch (Exception e) { throw new RuntimeException(e); } }
    private boolean callShapeOccludes(long a, BlockState sa, long b, BlockState sb, Direction d) { try { return (boolean) M_SHAPE_OCCLUDES.invoke(this, a, sa, b, sb, d); } catch (Exception e) { throw new RuntimeException(e); } }
    private boolean callIsEmptyShape(BlockState s)       { try { return (boolean) M_IS_EMPTY_SHAPE.invoke(null, s); } catch (Exception e) { throw new RuntimeException(e); } }
    private boolean storageStoring(long s)               { try { return (boolean) M_STORING.invoke(storage, s); } catch (Exception e) { throw new RuntimeException(e); } }
    private int storageGet(long p)                       { try { return (int) M_STORAGE_GET.invoke(storage, p); } catch (Exception e) { throw new RuntimeException(e); } }
    private void storageSet(long p, int l)               { try { M_STORAGE_SET.invoke(storage, p, l); } catch (Exception e) { throw new RuntimeException(e); } }

    @Overwrite
    protected void propagateIncrease(long packedPos, long queueEntry, int lightLevel) {
        IntBlockPos src = getBlockPos(packedPos);
        int sx = src.x, sy = src.y, sz = src.z;
        BlockState blockstate = null;
        for (Direction dir : PROPAGATION_DIRECTIONS) {
            if (LightEngine.QueueEntry.shouldPropagateInDirection(queueEntry, dir)) {
                int nx = sx + dir.getStepX(), ny = sy + dir.getStepY(), nz = sz + dir.getStepZ();
                long nKey = HashUtil.hashPos((long)nx, (long)ny, (long)nz);
                HashUtil.blockLookup.put(nKey, new IntBlockPos(nx, ny, nz));
                long nSec = SectionPos.blockToSection(nKey);
                if (storageStoring(nSec)) {
                    int k = storageGet(nKey), l = lightLevel - 1;
                    if (l > k) {
                        mutablePos.set(nx, ny, nz);
                        BlockState bs1 = callGetState(mutablePos);
                        int i1 = lightLevel - callGetOpacity(bs1, mutablePos);
                        if (i1 > k) {
                            if (blockstate == null)
                                blockstate = LightEngine.QueueEntry.isFromEmptyShape(queueEntry)
                                    ? Blocks.AIR.defaultBlockState() : callGetState(mutablePos.set(sx, sy, sz));
                            if (!callShapeOccludes(packedPos, blockstate, nKey, bs1, dir)) {
                                storageSet(nKey, i1);
                                if (i1 > 1)
                                    enqueueIncrease(nKey, LightEngine.QueueEntry.increaseSkipOneDirection(i1, callIsEmptyShape(bs1), dir.getOpposite()));
                            }
                        }
                    }
                }
            }
        }
    }

    @Overwrite
    protected void propagateDecrease(long packedPos, long lightLevel) {
        IntBlockPos src = getBlockPos(packedPos);
        int sx = src.x, sy = src.y, sz = src.z;
        int i = LightEngine.QueueEntry.getFromLevel(lightLevel);
        for (Direction dir : PROPAGATION_DIRECTIONS) {
            if (LightEngine.QueueEntry.shouldPropagateInDirection(lightLevel, dir)) {
                int nx = sx + dir.getStepX(), ny = sy + dir.getStepY(), nz = sz + dir.getStepZ();
                long nKey = HashUtil.hashPos((long)nx, (long)ny, (long)nz);
                HashUtil.blockLookup.put(nKey, new IntBlockPos(nx, ny, nz));
                long nSec = SectionPos.blockToSection(nKey);
                if (storageStoring(nSec)) {
                    int k = storageGet(nKey);
                    if (k != 0) {
                        if (k <= i - 1) {
                            BlockState bs = callGetState(mutablePos.set(nx, ny, nz));
                            int l = callGetEmission(nKey, bs);
                            storageSet(nKey, 0);
                            if (l < k) enqueueDecrease(nKey, LightEngine.QueueEntry.decreaseSkipOneDirection(k, dir.getOpposite()));
                            if (l > 0) enqueueIncrease(nKey, LightEngine.QueueEntry.increaseLightFromEmission(l, callIsEmptyShape(bs)));
                        } else {
                            enqueueIncrease(nKey, LightEngine.QueueEntry.increaseOnlyOneDirection(k, false, dir.getOpposite()));
                        }
                    }
                }
            }
        }
    }
}
