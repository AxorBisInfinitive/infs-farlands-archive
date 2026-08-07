package com.inf.farlands.mixin.threeInt;

import com.inf.farlands.InfFarlands;
import com.inf.farlands.IntBlockPos;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.LightEngine;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LightEngine.class)
public abstract class LightEngineMixin {

    @Inject(method = "updateSectionStatus", at = @At("HEAD"))
    private void refreshSectionLastAccess(SectionPos pos, boolean isQueueEmpty, CallbackInfo ci) {
        // 在方法开头刷新 TTL
        SectionPos.x(pos.asLong());
    }

    /** 诊断（LE）：LightEngine.getLightValue(BlockPos) 入口计数——玩家格匹配计入 leProbeCount */
    @Inject(method = "getLightValue", at = @At("HEAD"))
    private void diagGetLightValue(BlockPos levelPos, CallbackInfoReturnable<Integer> cir) {
        com.inf.farlands.LightDiag.leEnterCount++;
        if (levelPos.getX() == com.inf.farlands.LightDiag.probeX
                && levelPos.getY() == com.inf.farlands.LightDiag.probeY
                && levelPos.getZ() == com.inf.farlands.LightDiag.probeZ) {
            com.inf.farlands.LightDiag.leProbeCount++;
        }
    }

    // ---------------- #1 光照 OOM 诊断（updating map 规模追踪）----------------

    @Shadow
    private LongOpenHashSet blockNodesToCheck;

    @Shadow
    private LongArrayFIFOQueue decreaseQueue;

    @Shadow
    private LongArrayFIFOQueue increaseQueue;

    @Shadow
    protected abstract void checkNode(long packedPos);

    @Shadow
    protected abstract void propagateIncrease(long packedPos, long queueEntry, int lightLevel);

    @Shadow
    protected abstract void propagateDecrease(long packedPos, long lightLevel);

    @Shadow
    private void clearChunkCache() {
    }

    @Unique
    private long lightRunStartNanos;

    private static final Field F_STORAGE;
    private static final Field F_UPDATING_DATA;
    private static final Field F_MAP;
    private static final Field F_SECTION_STATES;
    private static final Field F_CHANGED;
    private static final Field F_QUEUED;
    private static final Field F_LAYER;
    private static final Method M_GET_STORED_LEVEL;
    private static final Method M_SET_STORED_LEVEL;
    private static final Method M_MARK_INCONSISTENCIES;
    private static final Method M_SWAP_SECTION_MAP;

    static {
        try {
            F_STORAGE = LightEngine.class.getDeclaredField("storage");
            F_STORAGE.setAccessible(true);
            F_UPDATING_DATA = LayerLightSectionStorage.class.getDeclaredField("updatingSectionData");
            F_UPDATING_DATA.setAccessible(true);
            F_MAP = DataLayerStorageMap.class.getDeclaredField("map");
            F_MAP.setAccessible(true);
            F_SECTION_STATES = LayerLightSectionStorage.class.getDeclaredField("sectionStates");
            F_SECTION_STATES.setAccessible(true);
            F_CHANGED = LayerLightSectionStorage.class.getDeclaredField("changedSections");
            F_CHANGED.setAccessible(true);
            F_QUEUED = LayerLightSectionStorage.class.getDeclaredField("queuedSections");
            F_QUEUED.setAccessible(true);
            F_LAYER = LayerLightSectionStorage.class.getDeclaredField("layer");
            F_LAYER.setAccessible(true);
            M_GET_STORED_LEVEL = LayerLightSectionStorage.class.getDeclaredMethod("getStoredLevel", long.class);
            M_GET_STORED_LEVEL.setAccessible(true);
            M_SET_STORED_LEVEL = LayerLightSectionStorage.class.getDeclaredMethod("setStoredLevel", long.class, int.class);
            M_SET_STORED_LEVEL.setAccessible(true);
            M_MARK_INCONSISTENCIES = LayerLightSectionStorage.class.getDeclaredMethod("markNewInconsistencies", LightEngine.class);
            M_MARK_INCONSISTENCIES.setAccessible(true);
            M_SWAP_SECTION_MAP = LayerLightSectionStorage.class.getDeclaredMethod("swapSectionMap");
            M_SWAP_SECTION_MAP.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Unique
    private LayerLightSectionStorage refStorage() {
        try {
            return (LayerLightSectionStorage) F_STORAGE.get(this);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Unique
    private int storageGetStoredLevel(long pos) {
        try {
            return (int) M_GET_STORED_LEVEL.invoke(refStorage(), pos);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Unique
    private void storageSetStoredLevel(long pos, int level) {
        try {
            M_SET_STORED_LEVEL.invoke(refStorage(), pos, level);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Unique
    private void storageMarkNewInconsistencies() {
        try {
            M_MARK_INCONSISTENCIES.invoke(refStorage(), this);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Unique
    private void storageSwapSectionMap() {
        try {
            M_SWAP_SECTION_MAP.invoke(refStorage());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Unique
    private static volatile long lastLightStatPrint = 0;

    @Unique
    private void logLightState() {
        long now = System.currentTimeMillis();
        long last = lastLightStatPrint;
        if (now - last < 1000) {
            return;
        }
        lastLightStatPrint = now;
        try {
            LayerLightSectionStorage storage = refStorage();
            Object updating = F_UPDATING_DATA.get(storage);
            int updatingSize = ((Map<?, ?>) F_MAP.get(updating)).size();
            int statesSize = ((Map<?, ?>) F_SECTION_STATES.get(storage)).size();
            int changedSize = ((Collection<?>) F_CHANGED.get(storage)).size();
            int queuedSize = ((Map<?, ?>) F_QUEUED.get(storage)).size();
            InfFarlands.LOGGER.info("LIGHTSTAT layer={} t={} run={}s block={} inc={} dec={} updating={} states={} changed={} queued={} create={} miss={}",
                    ((LightLayer) F_LAYER.get(storage)).name(),
                    now / 1000,
                    (System.nanoTime() - this.lightRunStartNanos) / 1_000_000_000L,
                    this.blockNodesToCheck.size(),
                    this.increaseQueue.size(),
                    this.decreaseQueue.size(),
                    updatingSize, statesSize, changedSize, queuedSize,
                    com.inf.farlands.HashUtil.diagSetStoredLevelCreate,
                    com.inf.farlands.HashUtil.diagBlockPosMiss);
        } catch (Exception e) {
            InfFarlands.LOGGER.error("LIGHTSTAT error", e);
        }
    }

    /** vanilla 逻辑逐行复制（LightEngine.java L146-162）+ 每秒状态打印 */
    @Overwrite
    public int runLightUpdates() {
        this.lightRunStartNanos = System.nanoTime();
        LongIterator longiterator = this.blockNodesToCheck.iterator();
        while (longiterator.hasNext()) {
            this.checkNode(longiterator.nextLong());
            this.logLightState();
        }
        this.blockNodesToCheck.clear();
        this.blockNodesToCheck.trim(512);
        int i = 0;
        i += this.propagateDecreases();
        i += this.propagateIncreases();
        this.clearChunkCache();
        this.storageMarkNewInconsistencies();
        this.storageSwapSectionMap();
        return i;
    }

    /** vanilla 逻辑逐行复制（LightEngine.java L184-193）+ 每秒状态打印（死循环时仍输出） */
    @Overwrite
    private int propagateDecreases() {
        int i;
        for (i = 0; !this.decreaseQueue.isEmpty(); i++) {
            this.logLightState();
            long j = this.decreaseQueue.dequeueLong();
            long k = this.decreaseQueue.dequeueLong();
            this.propagateDecrease(j, k);
        }
        return i;
    }

    /** 诊断（PINC）：emission 写入事件（EMIT）/ 传播断链事件（SKIP，l != i1 不 propagate） */
    @Unique
    private void logPinc(String tag, long packedPos, int l, int i1) {
        IntBlockPos p = IntBlockPos.getBlockPos(packedPos);
        String layerName = "?";
        try {
            layerName = ((LightLayer) F_LAYER.get(refStorage())).name();
        } catch (Exception ignored) {
        }
        InfFarlands.LOGGER.info("PINC {} layer={} pos={},{},{} l={} i1={}",
                tag, layerName, p.x, p.y, p.z, l, i1);
    }

    /** vanilla 逻辑逐行复制（LightEngine.java L164-182）+ 每秒状态打印（死循环时仍输出） */
    @Overwrite
    private int propagateIncreases() {
        int i;
        for (i = 0; !this.increaseQueue.isEmpty(); i++) {
            this.logLightState();
            long j = this.increaseQueue.dequeueLong();
            long k = this.increaseQueue.dequeueLong();
            int l = this.storageGetStoredLevel(j);
            int i1 = LightEngine.QueueEntry.getFromLevel(k);
            boolean emission = LightEngine.QueueEntry.isIncreaseFromEmission(k);
            if (emission && l < i1) {
                this.storageSetStoredLevel(j, i1);
                l = i1;
                this.logPinc("EMIT", j, l, i1);
            }
            if (l == i1) {
                this.propagateIncrease(j, k, l);
            } else {
                this.logPinc("SKIP", j, l, i1);
            }
        }
        return i;
    }
}
