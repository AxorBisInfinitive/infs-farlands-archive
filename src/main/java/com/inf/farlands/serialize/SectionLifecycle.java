package com.inf.farlands.serialize;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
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
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LevelLightEngine;

/**
 * fsa 生命周期层：清理判定/编码队列/批调度/内存管理/读回。
 *
 * encode 一律主线程（方案 A：静止假设与窗口内 section 冲突——用主线程串行代替静止）：
 *   待编码队列 pendingEncode（ConcurrentLinkedDeque——unloadQueue 线程 flushChunk 入队、
 *   主线程 tick 消费）只存 (chunk, sy, mode)，编码时现取最新状态——等待期间 setBlock/
 *   光照变化被编码捕捉，且编码时刻与主线程写串行 → 无竞态。
 *
 * 每 tick tick() drain 预算（256）：现取 → encode → prepare（按文件+mode 分组）→ IO 写。
 *   CLEANUP（清理）：commit + 删内存（section/stage/dirty/光照）
 *   PERSIST（定期/卸载）：commit + 清 dirty（不删内存）
 *   encode/写失败：不 commit（dirty 保留重试）
 *
 * 触发：cleanup（窗口变化，边界外脏入队 CLEANUP）/ flushChunk（卸载，脏入队 PERSIST）/
 *   flushAllDirty（每 6000 tick，全部脏入队 PERSIST）/ shutdownSyncFlush（关服同步兜底）。
 */
public final class SectionLifecycle {

    /** 每 tick 清理入队上限。 */
    public static final int CLEANUP_BUDGET = 1024;
    /** 清理余量（section）：防边界抖动 + 保证"滑回读到的必然是已落盘数据"。 */
    public static final int CLEANUP_MARGIN = 8;
    /** 每 tick 主线程 encode 上限（分摊预算，防卡 tick）。 */
    public static final int ENCODE_BUDGET = 256;
    /** 定期持久化间隔（tick）：6000 = 5 分钟（20 tick/s）。 */
    public static final long PERSIST_INTERVAL = 6000;

    /** 待编码单元：只存引用，编码时现取最新（主线程串行无竞态）。mode = cleanup 语义。 */
    private record EncodeUnit(LevelChunk chunk, int sectionY, boolean cleanup) {
    }

    /** commit 后动作的单位（cleanup：删内存；persist：清 dirty）。 */
    private record CleanupUnit(LevelChunk chunk, int sectionY) {
    }

    /** 待编码队列（unloadQueue 线程入队 + 主线程 tick 消费，线程安全）。 */
    private static final ConcurrentLinkedDeque<EncodeUnit> pendingEncode = new ConcurrentLinkedDeque<>();

    /** 窗口未建立时加载的 chunk（loadChunkSections windowSy=0 → 标记延迟读回；强引用，
     * 生命周期短——窗口建立后 1 tick 内清空）。重进瞬间 ranges 空 → 读回空转的兜底：
     * 窗口建立后 retryPendingReads 重新触发读回（磁盘数据在但重进漏读 → section 消失）。 */
    private static final Set<LevelChunk> pendingWindowRead = ConcurrentHashMap.newKeySet();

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

    // ---- 触发入队 ----

    /** 窗口变化时扫描清理（主线程，InfFarlands.onServerTick windowChanged 块调用）。 */
    public static void cleanup(MinecraftServer server) {
        int[] budget = { CLEANUP_BUDGET };
        for (ServerLevel level : server.getAllLevels()) {
            for (ChunkHolder holder : getChunks(level)) {
                // getLatestChunk（非 getTickingChunk）：暂停/登出后 chunk 降级（tickingChunkFuture
                // 完成成 UNLOADED）→ getTickingChunk 返回 null → 漏遍历；getLatestChunk 不依赖
                // ticking 状态，只要 chunk 在 holder 即返回。
                ChunkAccess ca = holder.getLatestChunk();
                if (!(ca instanceof LevelChunk lc) || GenQueue.isChunkBusy(lc)) {
                    continue;
                }
                WindowedChunk wc = (WindowedChunk) lc;
                // 增量扫描：只遍历窗口并集（±余量）外的 section——成本 O(log n + 边界外数)
                wc.forEachOutsideWindows(CLEANUP_MARGIN, sy -> {
                    if (budget[0] <= 0) {
                        return;
                    }
                    if (wc.isSectionDirty(sy)) {
                        pendingEncode.add(new EncodeUnit(lc, sy, true));
                        budget[0]--;
                    } else {
                        removeFromMemory(lc, sy);
                    }
                });
            }
        }
    }

    /** 卸载时写该 chunk 全部脏 section（ChunkMap.scheduleUnload 调用，unloadQueue 线程）。
     * 生成/光照在途（isChunkBusy）→ 跳过：半成品/光照未就绪不落盘，数据由光照完成补触发
     * persistChunkDirty 兜底写盘（已知限制：卸载+light 在途竞态——光照层可能已被 removeChunk
     * 清空后补写无光照，既有问题，未修）。 */
    public static void flushChunk(LevelChunk lc) {
        if (GenQueue.isChunkBusy(lc)) {
            return;
        }
        enqueueDirty(lc);
    }

    /** 光照完成补触发（GenQueue.triggerLight whenComplete，lightPool 线程）：该 chunk 脏 section
     * 入队 PERSIST——fill+光照已完成，数据完整。调用点保证不 busy（无条件入队，幂等）。 */
    public static void persistChunkDirty(LevelChunk lc) {
        enqueueDirty(lc);
    }

    /** 该 chunk 全部脏 section 入队 PERSIST（只存引用，主线程 tick 现取现编码）。 */
    private static void enqueueDirty(LevelChunk lc) {
        WindowedChunk wc = (WindowedChunk) lc;
        for (Integer sy : wc.windowedAllSections().keySet()) {
            if (wc.isSectionDirty(sy)) {
                pendingEncode.add(new EncodeUnit(lc, sy, false));
            }
        }
    }

    /** 定期持久化（每 PERSIST_INTERVAL tick，主线程）：全部加载 chunk 脏 section 入队（PERSIST）。 */
    public static void flushAllDirty(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            for (ChunkHolder holder : getChunks(level)) {
                ChunkAccess ca = holder.getLatestChunk();
                if (!(ca instanceof LevelChunk lc)) {
                    continue;
                }
                if (GenQueue.isChunkBusy(lc)) {
                    continue; // 生成/光照在途：跳过（由光照完成补触发 persistChunkDirty 写盘）
                }
                WindowedChunk wc = (WindowedChunk) lc;
                for (Integer sy : wc.windowedAllSections().keySet()) {
                    if (wc.isSectionDirty(sy)) {
                        pendingEncode.add(new EncodeUnit(lc, sy, false));
                    }
                }
            }
        }
    }

    // ---- 每 tick 编码消费（主线程） ----

    /** 每 tick drain 预算：现取 → encode → prepare → 提交写（按文件+mode 分组）。 */
    public static void tick() {
        Map<Path, List<SectionStorage.PendingWrite>> cleanupByFile = new LinkedHashMap<>();
        Map<Path, List<CleanupUnit>> cleanupUnits = new LinkedHashMap<>();
        Map<Path, List<SectionStorage.PendingWrite>> persistByFile = new LinkedHashMap<>();
        Map<Path, List<CleanupUnit>> persistUnits = new LinkedHashMap<>();
        Map<Path, ServerLevel> levelByPath = new HashMap<>();

        int budget = ENCODE_BUDGET;
        while (budget-- > 0) {
            EncodeUnit u = pendingEncode.poll();
            if (u == null) {
                break;
            }
            byte[] entry = encodeNow(u);
            if (entry == null) {
                continue; // encode 失败：丢弃（dirty 保留，下次触发重入队）
            }
            ServerLevel level = (ServerLevel) u.chunk().getLevel();
            ChunkPos cp = u.chunk().getPos();
            Path path = SectionIO.filePath(level, cp.x, cp.z, u.sectionY());
            SectionStorage st = SectionIO.getOrOpen(path);
            SectionStorage.PendingWrite pw = st.prepareWrite(
                    SectionStorage.slotIndex(cp.x & 31, cp.z & 31, u.sectionY() & 31), entry);
            if (pw == null) {
                continue;
            }
            levelByPath.put(path, level);
            if (u.cleanup()) {
                cleanupByFile.computeIfAbsent(path, k -> new ArrayList<>()).add(pw);
                cleanupUnits.computeIfAbsent(path, k -> new ArrayList<>())
                        .add(new CleanupUnit(u.chunk(), u.sectionY()));
            } else {
                persistByFile.computeIfAbsent(path, k -> new ArrayList<>()).add(pw);
                persistUnits.computeIfAbsent(path, k -> new ArrayList<>())
                        .add(new CleanupUnit(u.chunk(), u.sectionY()));
            }
        }
        submitBatches(levelByPath, cleanupByFile, cleanupUnits, true);
        submitBatches(levelByPath, persistByFile, persistUnits, false);
    }

    /** 关服同步兜底（方向 1）：仍脏 section 同步 encode+prepare+doWrite+commit + 同步刷盘。
     * 调用方已 awaitIODrain（IO 队列空）+ drainMainThreadTasks（commit 回调执行完）——
     * 本方法处理屏障后新标脏的（罕见），全主线程同步，无异步回调依赖。 */
    public static void shutdownSyncFlush(MinecraftServer server) {
        Map<Path, List<SectionStorage.PendingWrite>> byFile = new LinkedHashMap<>();
        Map<Path, List<CleanupUnit>> unitsByFile = new LinkedHashMap<>();
        int dirtyCount = 0;
        int busySkip = 0;
        for (ServerLevel level : server.getAllLevels()) {
            for (ChunkHolder holder : getChunks(level)) {
                // getLatestChunk（非 getTickingChunk）：关服/暂停后 chunk 降级非 TICKING →
                // getTickingChunk 返回 null → 漏写盘（数据丢根因）；getLatestChunk 不依赖 ticking。
                ChunkAccess ca = holder.getLatestChunk();
                if (!(ca instanceof LevelChunk lc)) {
                    continue;
                }
                if (GenQueue.isChunkBusy(lc)) {
                    busySkip++; // 诊断：关服等待超时后仍在途（A+B 候选丢失路径）
                    continue;
                }
                WindowedChunk wc = (WindowedChunk) lc;
                for (Integer sy : wc.windowedAllSections().keySet()) {
                    if (!wc.isSectionDirty(sy)) {
                        continue;
                    }
                    dirtyCount++;
                    byte[] entry = encodeNow(new EncodeUnit(lc, sy, false)); // PERSIST 语义
                    if (entry == null) {
                        continue;
                    }
                    ChunkPos cp = lc.getPos();
                    Path path = SectionIO.filePath(level, cp.x, cp.z, sy);
                    SectionStorage st = SectionIO.getOrOpen(path);
                    SectionStorage.PendingWrite pw = st.prepareWrite(
                            SectionStorage.slotIndex(cp.x & 31, cp.z & 31, sy & 31), entry);
                    if (pw != null) {
                        byFile.computeIfAbsent(path, k -> new ArrayList<>()).add(pw);
                        unitsByFile.computeIfAbsent(path, k -> new ArrayList<>())
                                .add(new CleanupUnit(lc, sy));
                    }
                }
            }
        }
        // 诊断：关服汇总（dirty/busySkip/encodeFail——A+B 超时跳过 + H1a 证据）
        InfFarlands.LOGGER.info("SHUTDOWN-SUM dirty={} busySkip={} encodeFail={} files={} entries={}",
                dirtyCount, busySkip, ENCODE_FAIL_COUNT.get(), byFile.size(),
                byFile.values().stream().mapToInt(List::size).sum());
        // 同步写（主线程 file.write）+ commit + 清 dirty
        for (Map.Entry<Path, List<SectionStorage.PendingWrite>> e : byFile.entrySet()) {
            Path path = e.getKey();
            SectionStorage st = SectionIO.getOrOpen(path);
            try {
                st.doWrite(e.getValue());
            } catch (Exception ex) {
                InfFarlands.LOGGER.error("fsa shutdown write failed {}", path, ex);
                continue;
            }
            for (SectionStorage.PendingWrite pw : e.getValue()) {
                st.commitWrite(pw);
            }
            for (CleanupUnit u : unitsByFile.get(path)) {
                ((WindowedChunk) u.chunk()).clearSectionDirty(u.sectionY());
            }
        }
        // 同步刷盘全部缓存文件
        SectionIO.flushAllSync();
    }

    /** 提交写批；onAllDone 按 mode：cleanup → commit + 删内存；persist → commit + 清 dirty。 */
    private static void submitBatches(Map<Path, ServerLevel> levelByPath,
            Map<Path, List<SectionStorage.PendingWrite>> byFile,
            Map<Path, List<CleanupUnit>> unitsByFile, boolean cleanup) {
        for (Map.Entry<Path, List<SectionStorage.PendingWrite>> e : byFile.entrySet()) {
            Path path = e.getKey();
            List<SectionStorage.PendingWrite> batch = e.getValue();
            List<CleanupUnit> units = unitsByFile.get(path);
            SectionIO.submitWrite(levelByPath.get(path), path, batch, () -> {
                SectionStorage st = SectionIO.getOrOpen(path);
                for (SectionStorage.PendingWrite pw : batch) {
                    st.commitWrite(pw);
                }
                if (units != null) {
                    for (CleanupUnit u : units) {
                        if (cleanup) {
                            removeFromMemory(u.chunk(), u.sectionY());
                        } else {
                            ((WindowedChunk) u.chunk()).clearSectionDirty(u.sectionY());
                        }
                    }
                }
            });
        }
    }

    /** 诊断：encodeNow 失败计数（写盘静默失败盲区——重进消失 H1a 证据）。 */
    private static final AtomicInteger ENCODE_FAIL_COUNT = new AtomicInteger();
    private static final AtomicInteger ENCODE_FAIL_LOGGED = new AtomicInteger();

    /** 主线程现取并编码（等待期间的变化被捕捉；编码时刻与主线程写串行 → 无竞态）。 */
    private static byte[] encodeNow(EncodeUnit u) {
        try {
            LevelChunk lc = u.chunk();
            int sy = u.sectionY();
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
            return SectionSerializer.encode(section, bl, sl, stage, biomes, sy);
        } catch (Exception e) {
            // encode 失败静默 → 数据不写盘 → 丢（dirty 保留重试）
            int n = ENCODE_FAIL_COUNT.incrementAndGet();
            if (ENCODE_FAIL_LOGGED.getAndIncrement() < 20) {
                InfFarlands.LOGGER.info("ENCODE-FAIL chunk={},{} sy={} err={}",
                        u.chunk().getPos().x, u.chunk().getPos().z, u.sectionY(), e.toString());
            }
            return null;
        }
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
        if (windowSy.isEmpty()) {
            // 窗口未建立（重进瞬间 ranges 空）→ 标记延迟读回，窗口建立后 retryPendingReads
            // 重新触发；onDone 照常（enqueueChunk 的 collectSegments 窗口空 → 不生成，等待重试）
            pendingWindowRead.add(lc);
            SectionIO.unmarkReadingBatch(lc, windowSy);
            onDone.run();
            return;
        }
        pendingWindowRead.remove(lc); // 读回已发起（幂等，可能未标记过）
        SectionIO.markReadingBatch(lc, windowSy);

        Map<Path, List<SectionStorage.SlotRef>> byFile = new LinkedHashMap<>();
        Map<Path, ServerLevel> levelByPath = new HashMap<>();
        int refCount = 0;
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
                refCount++;
            }
        }
        // 诊断：读回收集（windowSy=0 → H2b 窗口未建立；refs=0 → H1 磁盘/offsets 无数据）
        InfFarlands.LOGGER.info("FSALOAD-R chunk={},{} windowSy={} files={} refs={}",
                cp.x, cp.z, windowSy.size(), byFile.size(), refCount);
        if (byFile.isEmpty()) {
            SectionIO.unmarkReadingBatch(lc, windowSy);
            onDone.run();
            return;
        }
        AtomicInteger pending = new AtomicInteger(byFile.size());
        for (Map.Entry<Path, List<SectionStorage.SlotRef>> e : byFile.entrySet()) {
            SectionIO.submitRead(levelByPath.get(e.getKey()), e.getKey(), e.getValue(), cp.x, cp.z,
                    decodedList -> {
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

    /** 每 tick（onServerTick）：重试"窗口未建立时加载"的 chunk 读回——窗口已建立 →
     * 重新 loadChunkSections（windowSy>0 → 读回窗口 section，含重进瞬间漏读的）；
     * 窗口仍空 → loadChunkSections 内重新标记（下 tick 再试）；已卸载 → 数据已落盘不再处理。 */
    public static void retryPendingReads(MinecraftServer server) {
        if (pendingWindowRead.isEmpty() || EntitySectionWindow.ranges().length == 0) {
            return; // 无 pending 或窗口未建立（Preparing/玩家未注册期）：零开销早退——
                    // 此前 ranges 空也全量重试 → 初次进入世界每 tick 巨量 stat 卡死（jstack 实测）
        }
        int budget = 32; // 每 tick 最多重试 32 个（防单 tick 巨量 Files.exists stat）
        for (LevelChunk lc : pendingWindowRead) {
            if (budget-- <= 0) {
                break; // 剩余留到下轮（pending 不减少，下轮继续）
            }
            pendingWindowRead.remove(lc); // 先移除（防重入）；windowSy 仍空会在 loadChunkSections 内重新标记
            if (lc.getLevel() instanceof ServerLevel) {
                loadChunkSections(lc, () -> GenQueue.enqueueChunk(lc));
            }
        }
    }

    /** 窗口滑入单 section 读回（主线程；完成后 onDone——可随后入生成队列）。 */
    public static void loadSection(LevelChunk lc, int sectionY, Runnable onDone) {
        SectionIO.markReading(lc, sectionY);
        ServerLevel level = (ServerLevel) lc.getLevel();
        ChunkPos cp = lc.getPos();
        Path path = SectionIO.filePath(level, cp.x, cp.z, sectionY);
        boolean exist = Files.exists(path);
        if (!exist) {
            SectionIO.unmarkReading(lc, sectionY);
            onDone.run();
            return;
        }
        SectionStorage st = SectionIO.getOrOpen(path);
        SectionStorage.SlotRef ref = st.getSlot(
                SectionStorage.slotIndex(cp.x & 31, cp.z & 31, sectionY & 31), sectionY);
        // 诊断：单 section 读回收集（H2b/H1 判定）
        InfFarlands.LOGGER.info("FSALOAD-S chunk={},{} sy={} exist={} slot={}",
                cp.x, cp.z, sectionY, exist, ref != null);
        if (ref == null) {
            SectionIO.unmarkReading(lc, sectionY);
            onDone.run();
            return;
        }
        SectionIO.submitRead(level, path, List.of(ref), cp.x, cp.z, decodedList -> {
            SectionIO.unmarkReading(lc, sectionY);
            for (SectionIO.DecodedWithSy d : decodedList) {
                applyDecoded(lc, d.sectionY(), d.decoded());
            }
            onDone.run();
        });
    }

    /** 读回结果应用（主线程）：数据 + 光照 + stage + §5 补发。读回不标脏（磁盘已有）。 */
    private static void applyDecoded(LevelChunk lc, int sy, SectionSerializer.DecodedSection decoded) {
        // 诊断：读回成功落地（H3 判定——decode ok 但此处未执行 = 回调丢失）
        InfFarlands.LOGGER.info("FSAPPLY chunk={},{} sy={} stage={}",
                lc.getPos().x, lc.getPos().z, sy, decoded.stage());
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
