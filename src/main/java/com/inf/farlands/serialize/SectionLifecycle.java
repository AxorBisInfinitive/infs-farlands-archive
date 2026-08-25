package com.inf.farlands.serialize;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 *   section ∉ 玩家窗口并集 ± 余量 8 且 chunk 无在途（生成/光照）
 *   → 脏：快照 → encode 池（并行）→ 主线程 prepare 批（alloc）→ IO 写 → commit → 删内存
 *   → 未脏：零 IO 直接删内存（磁盘已有）
 *   encode/写失败：不 commit → 内存保留（dirty 重试）——两段式提交
 *
 * 卸载（兜底）：flushChunk 快照脏 section → 同流程（只 commit 不删内存，chunk 释放）
 *
 * 读回（加载/滑入）：主线程 getSlot 即时判定（offsets 权威）→ IO 批量读 + decode
 *   → 主线程应用（数据+光照+stage+§5）；无数据 → 生成管线
 *
 * 并发：服务端 setBlock 窗口约束（axisY/ServerLevelSetBlockMixin）保证窗口外不可写
 *   → 清理快照的 section 无并发写（encode 池读安全）。
 */
public final class SectionLifecycle {

    /** 每 tick 清理入队上限。 */
    public static final int CLEANUP_BUDGET = 1024;
    /** 清理余量（section）：防边界抖动 + 保证"滑回读到的必然是已落盘数据"。 */
    public static final int CLEANUP_MARGIN = 8;

    /** commit 后删内存的单位（写成功才 commit + 删）。 */
    private record CleanupUnit(LevelChunk chunk, int sectionY) {
    }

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
        List<SectionIO.EncodeTask> tasks = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (ChunkHolder holder : getChunks(level)) {
                LevelChunk lc = holder.getTickingChunk();
                if (lc == null || GenQueue.isChunkBusy(lc)) {
                    continue;
                }
                WindowedChunk wc = (WindowedChunk) lc;
                // 增量扫描：只遍历窗口并集（±余量）外的 section——成本 O(log n + 边界外数)
                wc.forEachOutsideWindows(CLEANUP_MARGIN, sy -> {
                    if (budget[0] <= 0) {
                        return;
                    }
                    if (wc.isSectionDirty(sy)) {
                        SectionIO.EncodeTask t = makeTask(lc, sy);
                        if (t != null) {
                            tasks.add(t);
                            budget[0]--;
                        }
                    } else {
                        removeFromMemory(lc, sy);
                    }
                });
            }
        }
        if (!tasks.isEmpty()) {
            submitCleanupBatch(tasks);
        }
    }

    /** 卸载时写该 chunk 全部脏 section（ChunkMap.scheduleUnload 调用，主线程）。 */
    public static void flushChunk(LevelChunk lc) {
        List<SectionIO.EncodeTask> tasks = new ArrayList<>();
        WindowedChunk wc = (WindowedChunk) lc;
        for (Integer sy : wc.windowedAllSections().keySet()) {
            if (wc.isSectionDirty(sy)) {
                SectionIO.EncodeTask t = makeTask(lc, sy);
                if (t != null) {
                    tasks.add(t);
                }
            }
        }
        if (!tasks.isEmpty()) {
            submitFlushBatch(tasks);
        }
    }

    /** 快照（主线程）：section + 光照层 + stage + biomes（encode 池读取）。 */
    private static SectionIO.EncodeTask makeTask(LevelChunk lc, int sy) {
        LevelChunkSection section = ((WindowedChunk) lc).windowedAllSections().get(sy);
        if (section == null) {
            return null;
        }
        ServerLevel level = (ServerLevel) lc.getLevel();
        LevelLightEngine le = level.getChunkSource().getLightEngine();
        DataLayer bl = le.getLayerListener(LightLayer.BLOCK).getDataLayerData(SectionPos.of(lc.getPos(), sy));
        DataLayer sl = le.getLayerListener(LightLayer.SKY).getDataLayerData(SectionPos.of(lc.getPos(), sy));
        int stage = FarLandsGenState.getStage(lc, sy);
        Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        return new SectionIO.EncodeTask(lc, sy, section, bl, sl, stage, biomes);
    }

    /**
     * 清理批（两段式）：encode 池 → 主线程 prepare 批（按文件分组）→ IO 写 →
     * 成功回调主线程 commit + 删内存。encode/写失败：不 commit（内存保留，dirty 重试）。
     */
    private static void submitCleanupBatch(List<SectionIO.EncodeTask> tasks) {
        SectionIO.submitEncode(tasks, results -> {
            Map<Path, List<SectionStorage.PendingWrite>> byFile = new LinkedHashMap<>();
            Map<Path, List<CleanupUnit>> unitsByFile = new LinkedHashMap<>();
            Map<Path, ServerLevel> levelByPath = new HashMap<>();
            for (SectionIO.EncodedResult r : results) {
                if (r.entry() == null) {
                    continue; // encode 失败：不写，内存保留
                }
                ServerLevel level = (ServerLevel) r.chunk().getLevel();
                ChunkPos cp = r.chunk().getPos();
                Path path = SectionIO.filePath(level, cp.x, cp.z, r.sectionY());
                SectionStorage st = SectionIO.getOrOpen(path);
                SectionStorage.PendingWrite pw = st.prepareWrite(
                        SectionStorage.slotIndex(cp.x & 31, cp.z & 31, r.sectionY() & 31), r.entry());
                if (pw != null) {
                    byFile.computeIfAbsent(path, k -> new ArrayList<>()).add(pw);
                    unitsByFile.computeIfAbsent(path, k -> new ArrayList<>())
                            .add(new CleanupUnit(r.chunk(), r.sectionY()));
                    levelByPath.put(path, level);
                }
            }
            for (Map.Entry<Path, List<SectionStorage.PendingWrite>> e : byFile.entrySet()) {
                Path path = e.getKey();
                List<SectionStorage.PendingWrite> batch = e.getValue();
                List<CleanupUnit> units = unitsByFile.get(path);
                SectionIO.submitWrite(levelByPath.get(path), path, batch, () -> {
                    SectionStorage st = SectionIO.getOrOpen(path);
                    for (SectionStorage.PendingWrite pw : batch) {
                        st.commitWrite(pw);
                    }
                    for (CleanupUnit u : units) {
                        removeFromMemory(u.chunk(), u.sectionY());
                    }
                });
            }
        });
    }

    /** 卸载批：同清理批，但 commit 后不删内存（chunk 卸载整体释放）。 */
    private static void submitFlushBatch(List<SectionIO.EncodeTask> tasks) {
        SectionIO.submitEncode(tasks, results -> {
            Map<Path, List<SectionStorage.PendingWrite>> byFile = new LinkedHashMap<>();
            Map<Path, ServerLevel> levelByPath = new HashMap<>();
            for (SectionIO.EncodedResult r : results) {
                if (r.entry() == null) {
                    continue;
                }
                ServerLevel level = (ServerLevel) r.chunk().getLevel();
                ChunkPos cp = r.chunk().getPos();
                Path path = SectionIO.filePath(level, cp.x, cp.z, r.sectionY());
                SectionStorage st = SectionIO.getOrOpen(path);
                SectionStorage.PendingWrite pw = st.prepareWrite(
                        SectionStorage.slotIndex(cp.x & 31, cp.z & 31, r.sectionY() & 31), r.entry());
                if (pw != null) {
                    byFile.computeIfAbsent(path, k -> new ArrayList<>()).add(pw);
                    levelByPath.put(path, level);
                }
            }
            for (Map.Entry<Path, List<SectionStorage.PendingWrite>> e : byFile.entrySet()) {
                Path path = e.getKey();
                List<SectionStorage.PendingWrite> batch = e.getValue();
                SectionIO.submitWrite(levelByPath.get(path), path, batch, () -> {
                    SectionStorage st = SectionIO.getOrOpen(path);
                    for (SectionStorage.PendingWrite pw : batch) {
                        st.commitWrite(pw);
                    }
                });
            }
        });
    }

    /** 删内存：section + stage + 脏标记 + 光照层（主线程）。窗口内不删。 */
    private static void removeFromMemory(LevelChunk lc, int sy) {
        if (EntitySectionWindow.inAnyWindow(sy)) {
            return;
        }
        WindowedChunk wc = (WindowedChunk) lc;
        wc.windowedAllSections().remove(sy);
        wc.removeActiveSection(sy);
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
        List<Integer> windowSy = new ArrayList<>();
        EntitySectionWindow.forEachSectionInAnyWindow(windowSy::add);
        SectionIO.markReadingBatch(lc, windowSy);

        Map<Path, List<SectionStorage.SlotRef>> byFile = new LinkedHashMap<>();
        Map<Path, ServerLevel> levelByPath = new HashMap<>();
        for (int sy : windowSy) {
            Path path = SectionIO.filePath(level, cp.x, cp.z, sy);
            if (!Files.exists(path)) {
                continue; // 无文件 = 无数据（不创建）
            }
            SectionStorage st = SectionIO.getOrOpen(path);
            SectionStorage.SlotRef ref = st.getSlot(
                    SectionStorage.slotIndex(cp.x & 31, cp.z & 31, sy & 31), sy);
            if (ref != null) {
                byFile.computeIfAbsent(path, k -> new ArrayList<>()).add(ref);
                levelByPath.put(path, level);
            }
        }
        if (byFile.isEmpty()) {
            SectionIO.unmarkReadingBatch(lc, windowSy);
            onDone.run();
            return;
        }
        AtomicInteger pending = new AtomicInteger(byFile.size());
        for (Map.Entry<Path, List<SectionStorage.SlotRef>> e : byFile.entrySet()) {
            SectionIO.submitRead(levelByPath.get(e.getKey()), e.getKey(), e.getValue(), decodedList -> {
                for (SectionIO.DecodedWithSy d : decodedList) {
                    applyDecoded(lc, d.sectionY(), d.decoded());
                }
                if (pending.decrementAndGet() <= 0) {
                    SectionIO.unmarkReadingBatch(lc, windowSy);
                    onDone.run();
                }
            });
        }
    }

    /** 窗口滑入单 section 读回（主线程；完成后 onDone——可随后入生成队列）。 */
    public static void loadSection(LevelChunk lc, int sectionY, Runnable onDone) {
        SectionIO.markReading(lc, sectionY);
        ServerLevel level = (ServerLevel) lc.getLevel();
        ChunkPos cp = lc.getPos();
        Path path = SectionIO.filePath(level, cp.x, cp.z, sectionY);
        if (!Files.exists(path)) {
            SectionIO.unmarkReading(lc, sectionY);
            onDone.run();
            return;
        }
        SectionStorage st = SectionIO.getOrOpen(path);
        SectionStorage.SlotRef ref = st.getSlot(
                SectionStorage.slotIndex(cp.x & 31, cp.z & 31, sectionY & 31), sectionY);
        if (ref == null) {
            SectionIO.unmarkReading(lc, sectionY);
            onDone.run();
            return;
        }
        SectionIO.submitRead(level, path, List.of(ref), decodedList -> {
            SectionIO.unmarkReading(lc, sectionY);
            for (SectionIO.DecodedWithSy d : decodedList) {
                applyDecoded(lc, d.sectionY(), d.decoded());
            }
            onDone.run();
        });
    }

    /** 读回结果应用（主线程）：数据 + 光照 + stage + §5 补发。读回不标脏（磁盘已有）。 */
    private static void applyDecoded(LevelChunk lc, int sy, SectionSerializer.DecodedSection decoded) {
        WindowedChunk wc = (WindowedChunk) lc;
        wc.windowedAllSections().put(sy, decoded.section());
        wc.addActiveSection(sy);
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
