package com.inf.farlands.serialize;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.inf.farlands.EntitySectionWindow;
import com.inf.farlands.InfFarlands;
import com.inf.farlands.WindowedChunk;
import com.inf.farlands.light.FarLandsLightEngine;
import com.inf.farlands.terrainPipeline.FarLandsGenState;
import com.inf.farlands.terrainPipeline.GenQueue;

import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LevelLightEngine;

/**
 * fsa 生命周期层：清理判定/批调度/内存管理/读回。
 *
 * 清理（主触发，窗口变化时）：
 *   section ∉ 任何玩家窗口并集 ± 余量 8 且 chunk 无在途（生成/光照）
 *   → 脏：异步 encode+write（IO 队列）→ 完成回调删内存（含 stage + 脏标记 + 光照层）
 *   → 未脏：零 IO 直接删内存（磁盘已有）
 *
 * 卸载（兜底）：flushChunk 写该 chunk 全部脏 section。
 *
 * 读回（加载/滑入）：查 fsa → 有：数据+光照+stage 恢复 + §5 补发；无：交给生成管线。
 *
 * 线程：判定/删内存/读回应用在主线程；encode/写/读在 IO 单线程队列（SectionIO）。
 */
public final class SectionLifecycle {

    /** 每 tick 清理入队上限。 */
    public static final int CLEANUP_BUDGET = 1024;
    /** 清理余量（section）：防边界抖动 + 保证"滑回读到的必然是已落盘数据"。 */
    public static final int CLEANUP_MARGIN = 8;

    private static final Method M_GET_CHUNKS;

    static {
        try {
            M_GET_CHUNKS = ChunkMap.class.getDeclaredMethod("getChunks");
            M_GET_CHUNKS.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private SectionLifecycle() {
    }

    // ---- 清理 ----

    /** 窗口变化时扫描清理（主线程，InfFarlands.onServerTick windowChanged 块调用）。 */
    public static void cleanup(MinecraftServer server) {
        int[] budget = { CLEANUP_BUDGET };
        for (ServerLevel level : server.getAllLevels()) {
            for (ChunkHolder holder : getChunks(level)) {
                LevelChunk lc = holder.getTickingChunk();
                if (lc == null || GenQueue.isChunkBusy(lc)) {
                    continue;
                }
                WindowedChunk wc = (WindowedChunk) lc;
                for (Integer sy : wc.windowedAllSections().keySet()) {
                    if (budget[0] <= 0) {
                        return;
                    }
                    if (!EntitySectionWindow.isOutsideAllWindows(sy, CLEANUP_MARGIN)) {
                        continue;
                    }
                    if (wc.isSectionDirty(sy)) {
                        submitCleanup(lc, sy);
                        budget[0]--;
                    } else {
                        removeFromMemory(lc, sy);
                    }
                }
            }
        }
    }

    /** 卸载时写该 chunk 全部脏 section（ChunkMap.scheduleUnload 调用，主线程）。 */
    public static void flushChunk(LevelChunk lc) {
        WindowedChunk wc = (WindowedChunk) lc;
        for (Integer sy : wc.windowedAllSections().keySet()) {
            if (wc.isSectionDirty(sy)) {
                submitCleanup(lc, sy);
            }
        }
    }

    /** 脏 section：异步 encode + 写 fsa → 主线程删内存（已回窗口内则保留）。 */
    private static void submitCleanup(LevelChunk lc, int sy) {
        ServerLevel level = (ServerLevel) lc.getLevel();
        ChunkPos cp = lc.getPos();
        LevelChunkSection section = ((WindowedChunk) lc).windowedAllSections().get(sy);
        if (section == null) {
            removeFromMemory(lc, sy);
            return;
        }
        LevelLightEngine le = level.getChunkSource().getLightEngine();
        DataLayer bl = le.getLayerListener(LightLayer.BLOCK).getDataLayerData(SectionPos.of(cp, sy));
        DataLayer sl = le.getLayerListener(LightLayer.SKY).getDataLayerData(SectionPos.of(cp, sy));
        int stage = FarLandsGenState.getStage(lc, sy);
        Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        int cx = cp.x, cz = cp.z;
        SectionIO.submit(() -> {
            try {
                byte[] entry = SectionSerializer.encode(section, bl, sl, stage, biomes, sy);
                SectionIO.writeSectionNow(level, cx, cz, sy, entry);
            } catch (Exception e) {
                InfFarlands.LOGGER.error("fsa cleanup write failed chunk={},{} sy={}", cx, cz, sy, e);
            }
            SectionIO.runOnMainThread(() -> {
                if (EntitySectionWindow.inAnyWindow(sy)) {
                    return; // 写期间已回窗口内：保留内存（fsa 已写，数据一致）
                }
                removeFromMemory(lc, sy);
            });
        });
    }

    /** 删内存：section + stage + 脏标记 + 光照层（主线程）。窗口内不删。 */
    private static void removeFromMemory(LevelChunk lc, int sy) {
        if (EntitySectionWindow.inAnyWindow(sy)) {
            return;
        }
        WindowedChunk wc = (WindowedChunk) lc;
        wc.windowedAllSections().remove(sy);
        FarLandsGenState.removeStage(lc, sy);
        wc.clearSectionDirty(sy);
        if (lc.getLevel() instanceof ServerLevel sl
                && sl.getChunkSource().getLightEngine() instanceof FarLandsLightEngine fle) {
            SectionPos pos = SectionPos.of(lc.getPos(), sy);
            fle.removeSectionData(LightLayer.BLOCK, pos);
            fle.removeSectionData(LightLayer.SKY, pos);
        }
    }

    // ---- 读回 ----

    /** chunk 加载后读回窗口内 section（主线程；全部完成后 onDone——随后可入生成队列）。 */
    public static void loadChunkSections(LevelChunk lc, Runnable onDone) {
        ServerLevel level = (ServerLevel) lc.getLevel();
        ChunkPos cp = lc.getPos();
        List<Integer> toLoad = new ArrayList<>();
        EntitySectionWindow.forEachSectionInAnyWindow(sy -> toLoad.add(sy));
        AtomicInteger pending = new AtomicInteger(toLoad.size());
        Runnable done = () -> {
            if (pending.decrementAndGet() <= 0 && onDone != null) {
                onDone.run();
            }
        };
        for (int sy : toLoad) {
            SectionIO.readSection(level, cp.x, cp.z, sy,
                    decoded -> {
                        applyDecoded(lc, sy, decoded);
                        done.run();
                    },
                    done);
        }
    }

    /** 窗口滑入单 section 读回（主线程；完成后 onDone——可随后入生成队列）。 */
    public static void loadSection(LevelChunk lc, int sectionY, Runnable onDone) {
        SectionIO.markReading(lc, sectionY);
        ServerLevel level = (ServerLevel) lc.getLevel();
        ChunkPos cp = lc.getPos();
        SectionIO.readSection(level, cp.x, cp.z, sectionY,
                decoded -> {
                    SectionIO.unmarkReading(lc, sectionY);
                    applyDecoded(lc, sectionY, decoded);
                    if (onDone != null) {
                        onDone.run();
                    }
                },
                () -> {
                    SectionIO.unmarkReading(lc, sectionY);
                    if (onDone != null) {
                        onDone.run();
                    }
                });
    }

    /** 读回结果应用（主线程）：数据 + 光照 + stage + §5 补发。读回不标脏（磁盘已有）。 */
    private static void applyDecoded(LevelChunk lc, int sy, SectionSerializer.DecodedSection decoded) {
        WindowedChunk wc = (WindowedChunk) lc;
        wc.windowedAllSections().put(sy, decoded.section());
        lc.getSection(lc.getSectionIndexFromSectionY(sy)); // 数组同步（get 内部 arr[idx]=s）
        if (lc.getLevel() instanceof ServerLevel sl) {
            LevelLightEngine le = sl.getChunkSource().getLightEngine();
            SectionPos pos = SectionPos.of(lc.getPos(), sy);
            if (decoded.blockLight() != null) {
                le.queueSectionData(LightLayer.BLOCK, pos, decoded.blockLight());
            }
            if (decoded.skyLight() != null) {
                le.queueSectionData(LightLayer.SKY, pos, decoded.skyLight());
            }
        }
        FarLandsGenState.setStage(lc, sy, decoded.stage());
        InfFarlands.enqueueSectionSend(lc, sy);
    }

    // ---- 工具 ----

    @SuppressWarnings("unchecked")
    private static Iterable<ChunkHolder> getChunks(ServerLevel level) {
        try {
            return (Iterable<ChunkHolder>) M_GET_CHUNKS.invoke(level.getChunkSource().chunkMap);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
