package com.inf.farlands.terrain.pipeline;

import com.inf.farlands.Constants;
import com.inf.farlands.window.EntitySectionWindow;
import com.inf.farlands.InfFarlands;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * chunk 级生成任务，状态转换批：一个任务 = 一个 chunk，execute 时收集玩家窗口
 * 并集内该 chunk 未生成的 section，按连续段分组，每段一个 NoiseChunk 填充，
 * 批量 fill 的固定成本从 per-section ×34 降到每段 1 次。
 *
 * 瞬态：触发即建、执行即毁。持 LevelChunk 强引用以防 GC。fill 在途由
 * GenQueue.GEN_WORK_TICKET 保加载，ticketLevel 33 = FULL，chunk 不卸载，
 * light 播种对象始终正确，竞态根治，见 GenQueue 注释。
 *
 * 并发：同 chunk 至多一个任务在途，GenQueue.CHUNK_IN_FLIGHT CAS 去重，因此
 * fill 无并发写 heightmap，无需 synchronized(chunk)；不同 chunk 并行，4 worker。
 *
 * 执行后 GenQueue.completeTask 清在途 + 再检查窗口并集内未 NOISE，覆盖 execute 期间
 * 新入队的 section，保证窗口并集内未生成最终被清空。
 */
public final class GenTask {

    private final LevelChunk chunk;
    /** 预加载模式：指定 section 集合；null = 窗口模式，collectSegments 用玩家窗口并集。 */
    private final int[] preloadSections;
    /** 该 chunk 到最近玩家的 XZ Chebyshev 距离，来自入队快照，P2 玩家移动时 refreshPriority 重算。
     * GenQueue PriorityQueue 按此排序，近先生成。 */
    private int priority;
    /** 写段锁失败标记：surface/carvers/decorate 因相邻 chunk decorate 在途（DecorateTaskLock）
     * 而跳过——completeTask 需重新入队重试（fill 已 NOISE 不重跑）。 */
    private boolean lockFailed;

    /** GENTASK-EXEC 日志限频：chunkKey → 上次打印时间戳，≥5s 才再打。锁失败重试风暴下
     * 258 万次/42s 实证——每次 execute 都打会刷屏拖死主线程。 */
    private static final java.util.concurrent.ConcurrentHashMap<Long, Long> EXEC_LOG_TIMES =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final long EXEC_LOG_INTERVAL_MS = 5000;

    public GenTask(LevelChunk chunk) {
        this(chunk, null);
    }

    /** 预加载构造：指定 section 范围，出生点预加载用，绕过窗口/tracking view。 */
    public GenTask(LevelChunk chunk, int[] preloadSections) {
        this.chunk = chunk;
        this.preloadSections = preloadSections;
        this.priority = computePriority(chunk);
    }

    /** 距最近玩家距离：无玩家时返回 0，退化为 FIFO。 */
    int priority() {
        return this.priority;
    }

    /** P2：玩家位置变化时由 GenQueue.rebuildQueue 调用重算 priority，修复快照旧。 */
    void refreshPriority() {
        this.priority = computePriority(this.chunk);
    }

    private static int computePriority(LevelChunk chunk) {
        if (chunk.getLevel() instanceof ServerLevel sl) {
            ChunkPos cp = chunk.getPos();
            int best = Integer.MAX_VALUE;
            for (ServerPlayer p : sl.players()) {
                ChunkPos pp = p.chunkPosition();
                int d = Math.max(Math.abs(cp.x - pp.x), Math.abs(cp.z - pp.z));
                if (d < best) {
                    best = d;
                }
            }
            return best == Integer.MAX_VALUE ? 0 : best;
        }
        return 0;
    }

    public void execute() {
        try {
            Level level = chunk.getLevel();
            if (!(level instanceof ServerLevel serverLevel)) {
                return;
            }
            // 诊断：任务执行入口——区分"任务未被 worker 消费"（无本日志）vs"执行但 decorate 前
            // 异常退出"（有本日志无 DECORATE）。仅无玩家时打（预加载场景，防玩家生成期刷屏），
            // 且每 chunk 限频 5s——锁失败重试风暴下每次执行都打会刷屏（258 万次/42s 实证）。
            if (serverLevel.players().isEmpty()) {
                long now = System.currentTimeMillis();
                long key0 = chunk.getPos().toLong();
                Long last = EXEC_LOG_TIMES.get(key0);
                if (last == null || now - last >= EXEC_LOG_INTERVAL_MS) {
                    EXEC_LOG_TIMES.put(key0, now);
                    com.inf.farlands.InfFarlands.LOGGER.info(
                            "GENTASK-EXEC chunk={},{} mode={}",
                            chunk.getPos().x, chunk.getPos().z,
                            preloadSections != null ? "preload" : "window");
                }
            }
            List<int[]> segments = collectSegments();
            if (preloadSections != null) {
                com.inf.farlands.InfFarlands.LOGGER.info("GENTASK-RUN preload chunk={},{} segments={}",
                        chunk.getPos().x, chunk.getPos().z, segments.size());
            }
            if (!segments.isEmpty()) {
                for (int[] seg : segments) {
                    try {
                        GenQueue.filler(serverLevel).fill(serverLevel, chunk, seg[0], seg[1]);
                    } catch (Exception e) {
                        // 诊断：fill 异常会被 FutureTask 静默吞掉 → completeTask 反复入队 → 生成持续
                        com.inf.farlands.InfFarlands.LOGGER.error(
                                "GENTASK fill ex chunk={},{} {}", chunk.getPos().x, chunk.getPos().z, e.toString());
                        throw e;
                    }
                    for (int sy = seg[0]; sy <= seg[1]; sy++) {
                        FarLandsGenState.setStage(chunk, sy, FarLandsGenState.NOISE);
                        // fsa 脏标记：fill 在 genPool 线程写 section 内容，CHM 安全
                        ((com.inf.farlands.window.WindowedChunk) chunk).markSectionDirty(sy);
                    }
                }
            }
            // ---- 写段锁（DecorateTaskLock）：decorate 的 OreFeature 经 BulkSectionAccess
            // 跨界 acquire 邻居 chunk section（FarLandsGenRegion WRITE_RADIUS=1），相邻 chunk
            // 的 decorate 任务并行 → 双 acquire 同一 PalettedContainer → ThreadingDetector
            // "Accessing PalettedContainer from multiple threads"（持有者 release 侧崩）。
            // surface/carvers 也 acquire（LevelChunkSection.setBlockState 4 参 useLocks=true
            // → getAndSet）且不跨界，但会被邻居 decorate 的跨界写波及——三段共持一把半径 1
            // 锁（9 chunk），写范围相交 ⟺ 锁范围相交，精确互斥。锁失败：跳过写段，
            // completeTask(retry=true) 重新入队重试（fill 已 NOISE 不重跑；补发双通道也覆盖）。
            if (!com.inf.farlands.terrain.decorated.DecorateTaskLock.tryLock(
                    chunk.getPos().x, chunk.getPos().z)) {
                this.lockFailed = true;
                return; // finally 里 completeTask(chunk, lockFailed) 重新入队
            }
            try {
                // SURFACE 阶段独立于 segments（补触发/失败重试入口）：fill 后紧跟（heightmap 依赖，
                // 同 chunk 串行），也覆盖读回 stage=NOISE 与 surface 失败残留。失败不抛——section
                // 停留 NOISE 由 scanAndEnqueue 补触发重试；不触发光照——promoteAllGenToLighted
                // 会把 NOISE 升 LIGHTED，抹掉 surface 待处理标志。
                try {
                    // 返回值不消费：surface 升段已含在后续 carvers 升段（fill→surface→carvers 链），
                    // 光照/发送只依赖 carved
                    com.inf.farlands.terrain.surfaceFiller.SurfaceFiller.applySurfaceIfNeeded(
                            serverLevel, chunk);
                } catch (Exception e) {
                    // 诊断：surface 失败静默保留 NOISE 态，由补触发重试
                    com.inf.farlands.InfFarlands.LOGGER.error(
                            "GENTASK surface ex chunk={},{} {}", chunk.getPos().x, chunk.getPos().z, e.toString());
                }
                // CARVERS 阶段独立于 segments/surface（补触发/失败重试入口）：surface 后紧跟
                // （carver 只替换 fill 产物方块），17×17 起点网格不依赖邻居生成状态。失败不抛——
                // section 停留 SURFACE 由 scanAndEnqueue 补触发重试；不触发光照——
                // promoteAllGenToLighted 会把 SURFACE 升 LIGHTED，抹掉 carvers 待处理标志。
                int[] carved = new int[0];
                try {
                    carved = com.inf.farlands.terrain.carverFiller.CarverFiller.applyCarversIfNeeded(
                            serverLevel, chunk);
                } catch (Exception e) {
                    // 诊断：carvers 失败静默保留 SURFACE 态，由补触发重试
                    com.inf.farlands.InfFarlands.LOGGER.error(
                            "GENTASK carvers ex chunk={},{} {}", chunk.getPos().x, chunk.getPos().z, e.toString());
                }
                // CARVERS 完成 → 补发通道 1：以本 chunk 为邻域的目标（±1）有 decorate 待处理的
                // 重新入队——本 chunk 的 decorate 由其邻域 CARVERS 完成时补发，自身由下方阶段处理
                if (carved.length > 0) {
                    com.inf.farlands.terrain.decorated.DecorationFiller.onCarversDone(serverLevel, chunk);
                }
                // DECORATED 阶段：严格等邻域（±1 全 CARVERS，对齐 vanilla FEATURES 依赖）——
                // 未就绪跳过（补发双通道重试：onCarversDone + scanAndEnqueue）。失败不抛——
                // section 停留 CARVERS 由补发重试；不触发光照——promoteAllGenToLighted 会把
                // CARVERS 升 LIGHTED，抹掉 DECORATED 待处理标志。
                int[] decorated = new int[0];
                try {
                    decorated = com.inf.farlands.terrain.decorated.DecorationFiller.applyDecorationsIfNeeded(
                            serverLevel, chunk);
                } catch (Exception e) {
                    // 诊断：decorate 失败静默保留 CARVERS 态，由补发重试；打完整栈定位
                    // PalettedContainer acquire 来源（2A 直写后仍跨线程）
                    com.inf.farlands.InfFarlands.LOGGER.error(
                            "GENTASK decorate ex chunk={},{}", chunk.getPos().x, chunk.getPos().z, e);
                }
                // 光照触发条件 = decorate 完成（decorate 是光照前最后阶段——feature 方块在光照
                // 播种前就位，vanilla FEATURES 在 LIGHT 前）：decorated 覆盖新 fill 的 section
                // （fill→surface→carvers→decorate 升段链），发送/光照都只依赖 decorated。
                if (preloadSections != null) {
                    com.inf.farlands.InfFarlands.LOGGER.info(
                            "GENTASK-RUN preload chunk={},{} surfaced={} carved={} decorated={}",
                            chunk.getPos().x, chunk.getPos().z, 0, carved.length, decorated.length);
                }
                if (decorated.length > 0) {
                    GenQueue.notifyGenerated(chunk); // 光照触发：chunk 级去重，LIGHT_IN_FLIGHT 置位，见 GenQueue
                    for (int sy : decorated) {
                        // fill/surface/carvers/decorate 直接写 section 无 vanilla 广播 → 补入发送队列，
                        // 下 tick flush 发 §5 包。移到 notifyGenerated 后：flush 检查 LIGHT_IN_FLIGHT
                        // 必 true → 留队列等光照完成 → §5 带正确光照：方块+光照同到，防客户端 0 层黑。
                        InfFarlands.enqueueSectionSend(chunk, sy);
                    }
                }
            } finally {
                com.inf.farlands.terrain.decorated.DecorateTaskLock.unlock(
                        chunk.getPos().x, chunk.getPos().z);
            }
        } finally {
            // fill 异常也清理：try-finally 中清在途 + 释放 fill ticket。
            // 既有 CHUNK_IN_FLIGHT 泄漏修复：异常路径此前 completeTask 不执行 → 标志残留 → 加 ticket 后放大为 chunk 永不卸载
            GenQueue.completeTask(chunk, lockFailed);
        }
    }

    /** 收集该 chunk 的待生成 section 连续段，来源为窗口并集或预加载指定集合。
     * 过滤已生成 isOrAfter NOISE 的 section 与可玩范围，clamp 段顶防 cellStartBlockY 溢出。
     * 窗口模式额外跳过读回在途 isReading 的 section，读回完成回调会入队。
     * 预加载模式不跳，isOrAfter 兜底加 applyDecoded 幂等覆盖，语义安全。 */
    private List<int[]> collectSegments() {
        List<int[]> segments = new ArrayList<>();
        int[] curMin = {0};
        int[] curMax = {-1};
        boolean[] open = {false};
        java.util.function.IntConsumer consider = sy -> {
            if (sy > Constants.MAX_CHUNK - 1 || sy < -Constants.MAX_CHUNK) {
                return;
            }
            if (FarLandsGenState.isOrAfter(chunk, sy, FarLandsGenState.NOISE)) {
                return;
            }
            if (preloadSections == null
                    && com.inf.farlands.serialize.SectionIO.isReading(chunk.getPos().toLong(), sy)) {
                return; // 窗口模式：读回在途跳过；预加载模式不跳，isOrAfter 兜底
            }
            if (open[0] && sy == curMax[0] + 1) {
                curMax[0] = sy;
            } else {
                if (open[0]) {
                    segments.add(new int[]{curMin[0], curMax[0]});
                }
                curMin[0] = sy;
                curMax[0] = sy;
                open[0] = true;
            }
        };
        if (preloadSections != null) {
            for (int sy : preloadSections) {
                consider.accept(sy);
            }
        } else {
            EntitySectionWindow.forEachSectionInAnyWindow(consider);
        }
        if (open[0]) {
            segments.add(new int[]{curMin[0], curMax[0]});
        }
        return segments;
    }
}