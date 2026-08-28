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
import net.minecraft.world.level.chunk.LevelChunkSection;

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
 * 执行后 GenQueue.completeTask 清在途 + 再检查窗口并集内未 GEN，覆盖 execute 期间
 * 新入队的 section，保证窗口并集内未生成最终被清空。
 */
public final class GenTask {

    private final LevelChunk chunk;
    /** 预加载模式：指定 section 集合；null = 窗口模式，collectSegments 用玩家窗口并集。 */
    private final int[] preloadSections;
    /** 该 chunk 到最近玩家的 XZ Chebyshev 距离，来自入队快照，P2 玩家移动时 refreshPriority 重算。
     * GenQueue PriorityQueue 按此排序，近先生成。 */
    private int priority;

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
        // 诊断（EXEC-ENTER）：execute 第一行无条件早打——GENTASK-START 在 collectSegments
        // 之后，若 execute 卡在 collectSegments（窗口遍历/fill 前）则无 START 日志但占 worker；
        // EXEC-ENTER 有 + START 无 = 卡在收集段（B 方向 worker 被占）；EXEC-ENTER 无 =
        // execute 从未开始（drainGen 未 poll 到，A 方向）。
        com.inf.farlands.InfFarlands.LOGGER.info(
                "EXEC-ENTER chunk={},{} preload={} id={}",
                chunk.getPos().x, chunk.getPos().z, preloadSections != null,
                System.identityHashCode(chunk));
        try {
            Level level = chunk.getLevel();
            if (!(level instanceof ServerLevel serverLevel)) {
                return;
            }
            List<int[]> segments = collectSegments();
            if (!segments.isEmpty()) {
                for (int[] seg : segments) {
                    // 诊断（GENTASK-START）：无条件打印每段 fill 入口——预加载区无传送门时
                    // PORTAL-DBG 不输出，无法判断 fill 是否被消费执行；本标记区分
                    // "preload 未入队" vs "入队但 GenQueue 未消费" vs "fill 已执行"。
                    // 目标区附加对象 id + 目标 stage 快照——判定 fill 的对象与 WAIT 查询对象
                    // 是否同一（对象替换），fill 后 stage 是否真实写入。
                    com.inf.farlands.InfFarlands.LOGGER.info(
                            "GENTASK-START chunk={},{} seg=[{},{}] preload={} id={}",
                            chunk.getPos().x, chunk.getPos().z, seg[0], seg[1],
                            preloadSections != null, System.identityHashCode(chunk));
                    // 诊断（PORTAL-DBG）：fill 前后检查该段 section 是否含 NETHER_PORTAL——
                    // 玩家传送进未生成 chunk 时 PortalForcer 先放传送门，GenTask fill 后到覆盖。
                    for (int sy = seg[0]; sy <= seg[1]; sy++) {
                        LevelChunkSection s = ((com.inf.farlands.window.WindowedChunk) chunk)
                                .windowedAllSections().get(sy);
                        if (s != null && s.maybeHas(state -> state.is(net.minecraft.world.level.block.Blocks.NETHER_PORTAL))) {
                            com.inf.farlands.InfFarlands.LOGGER.info(
                                    "PORTAL-DBG FILL-BEFORE chunk={},{} sy={} portal=true",
                                    chunk.getPos().x, chunk.getPos().z, sy);
                        }
                    }
                    try {
                        GenQueue.filler(serverLevel).fill(serverLevel, chunk, seg[0], seg[1]);
                    } catch (Exception e) {
                        // 诊断：fill 异常会被 FutureTask 静默吞掉 → completeTask 反复入队 → 生成持续
                        com.inf.farlands.InfFarlands.LOGGER.error(
                                "GENTASK fill ex chunk={},{} {}", chunk.getPos().x, chunk.getPos().z, e.toString());
                        throw e;
                    }
                    for (int sy = seg[0]; sy <= seg[1]; sy++) {
                        LevelChunkSection s = ((com.inf.farlands.window.WindowedChunk) chunk)
                                .windowedAllSections().get(sy);
                        if (s != null && s.maybeHas(state -> state.is(net.minecraft.world.level.block.Blocks.NETHER_PORTAL))) {
                            com.inf.farlands.InfFarlands.LOGGER.info(
                                    "PORTAL-DBG FILL-AFTER chunk={},{} sy={} portal=true",
                                    chunk.getPos().x, chunk.getPos().z, sy);
                        }
                    }
                    for (int sy = seg[0]; sy <= seg[1]; sy++) {
                        FarLandsGenState.setStage(chunk, sy, FarLandsGenState.GEN);
                        // fsa 脏标记：fill 在 genPool 线程写 section 内容，CHM 安全
                        ((com.inf.farlands.window.WindowedChunk) chunk).markSectionDirty(sy);
                    }
                    // 诊断（GENTASK-DONE）：fill 完成 + setStage 执行后打印，与 GENTASK-START
                    // 配对——START 有 DONE 无 → fill 卡死/抛异常；配对数量不等 → 任务未走完。
                    // 目标区附加 fill 后 stage 快照——确认 fill 是否真的把 seg 内 section 置 GEN。
                    if (com.inf.farlands.terrain.pipeline.GenQueue.inPortalArea(
                            chunk.getPos().x, chunk.getPos().z)) {
                        StringBuilder st = new StringBuilder();
                        for (int sy = seg[0]; sy <= seg[1]; sy++) {
                            st.append(sy).append(':')
                                    .append(com.inf.farlands.terrain.pipeline.FarLandsGenState.getStage(chunk, sy))
                                    .append(' ');
                        }
                        com.inf.farlands.InfFarlands.LOGGER.info(
                                "GENTASK-DONE chunk={},{} seg=[{},{}] id={} stages={}",
                                chunk.getPos().x, chunk.getPos().z, seg[0], seg[1],
                                System.identityHashCode(chunk), st.toString().trim());
                    } else {
                        com.inf.farlands.InfFarlands.LOGGER.info(
                                "GENTASK-DONE chunk={},{} seg=[{},{}]",
                                chunk.getPos().x, chunk.getPos().z, seg[0], seg[1]);
                    }
                }
                GenQueue.notifyGenerated(chunk); // 光照触发：chunk 级去重，LIGHT_IN_FLIGHT 置位，见 GenQueue
                for (int[] seg : segments) {
                    for (int sy = seg[0]; sy <= seg[1]; sy++) {
                        // fill 直接写 section 无 vanilla 广播 → 补入发送队列，下 tick flush 发 §5 包。
                        // 移到 notifyGenerated 后：flush 检查 LIGHT_IN_FLIGHT 必 true → 留队列等光照
                        // 完成 → §5 带正确光照：方块+光照同到，防客户端 0 层黑。
                        InfFarlands.enqueueSectionSend(chunk, sy);
                    }
                }
            }
        } finally {
            // fill 异常也清理：try-finally 中清在途 + 释放 fill ticket。
            // 既有 CHUNK_IN_FLIGHT 泄漏修复：异常路径此前 completeTask 不执行 → 标志残留 → 加 ticket 后放大为 chunk 永不卸载
            GenQueue.completeTask(chunk);
        }
    }

    /** 收集该 chunk 的待生成 section 连续段，来源为窗口并集或预加载指定集合。
     * 过滤已生成 isOrAfter GEN 的 section 与可玩范围，clamp 段顶防 cellStartBlockY 溢出。
     * 窗口模式额外跳过读回在途 isReading 的 section，读回完成回调会入队。
     * 预加载模式不跳，isOrAfter 兜底加 applyDecoded 幂等覆盖，语义安全。 */
    private List<int[]> collectSegments() {
        List<int[]> segments = new ArrayList<>();
        int[] curMin = {0};
        int[] curMax = {-1};
        boolean[] open = {false};
        // 诊断（SKIP）：统计问题区域（x∈[-10,-4], z∈[-2,4]）chunk 被跳过的 section 及原因——
        // 窗口任务 seg gap 1..7 的根因：isReading（fsa 读回在途）/ isOrAfter（状态已 GEN）/
        // clamp（超范围）。
        int[] skipClamp = {0};
        int[] skipGen = {0};
        int[] skipReading = {0};
        java.util.function.IntConsumer consider = sy -> {
            if (sy > Constants.MAX_CHUNK - 1 || sy < -Constants.MAX_CHUNK) {
                skipClamp[0]++;
                return;
            }
            if (FarLandsGenState.isOrAfter(chunk, sy, FarLandsGenState.GEN)) {
                skipGen[0]++;
                return;
            }
            if (preloadSections == null
                    && com.inf.farlands.serialize.SectionIO.isReading(chunk.getPos().toLong(), sy)) {
                skipReading[0]++;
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
        // 诊断（SKIP）：只打印当前传送门目标区域 + 有跳过（非全跳过 = 正常路径）
        int cx = chunk.getPos().x;
        int cz = chunk.getPos().z;
        if (com.inf.farlands.terrain.pipeline.GenQueue.inPortalArea(cx, cz)
                && (skipClamp[0] > 0 || skipGen[0] > 0 || skipReading[0] > 0)) {
            com.inf.farlands.InfFarlands.LOGGER.info(
                    "SKIP chunk={},{} clamp={} gen={} reading={}",
                    cx, cz, skipClamp[0], skipGen[0], skipReading[0]);
        }
        if (open[0]) {
            segments.add(new int[]{curMin[0], curMax[0]});
        }
        return segments;
    }
}