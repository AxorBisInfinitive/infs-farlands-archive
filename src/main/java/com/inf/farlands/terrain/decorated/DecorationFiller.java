package com.inf.farlands.terrain.decorated;

import com.inf.farlands.Constants;
import com.inf.farlands.serialize.SectionIO;
import com.inf.farlands.terrain.DecorationSystem;
import com.inf.farlands.terrain.pipeline.FarLandsGenState;
import com.inf.farlands.terrain.pipeline.GenQueue;
import com.inf.farlands.terrain.system.DecorationSystemRegistry;
import com.inf.farlands.window.WindowedChunk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * DECORATED 阶段编排：何时跑（触发）/ 邻域依赖（严格等邻域）/ 状态推进（DECORATED 态）/
 * 按维度分派 DecorationSystem。
 *
 * <p>邻域依赖（决策 A）：目标 chunk 的 1 半径邻域（3×3）全 CARVERS 后才装饰——对齐
 * vanilla FEATURES step 的 {@code addRequirement(CARVERS, 1)}（ChunkPyramid L38）+ 蓝图
 * §11.2"写入范围 ⊂ 已生成范围"。未就绪 → 跳过，由补发双通道重试：
 * 1) onCarversDone：邻域 CARVERS 完成 → 遍历其 ±1 目标重新入队（GenTask 内调用，
 *    enqueueChunk 的 addGenTicket 需主线程 → runOnMainThread 包装）
 * 2) GenQueue.scanAndEnqueue：每 tick 查 hasDecoratePending → 入队 → GenTask decorate
 *    阶段重查 neighborsReady（覆盖读回/失败/挂起）
 *
 * <p>失败策略：applyDecorations 异常由 GenTask catch，不抛——section 停留 CARVERS 由补发
 * 通道重试；不触发光照——promoteAllGenToLighted 会把 CARVERS 升 LIGHTED，抹掉 DECORATED
 * 待处理标志（同 SurfaceFiller/CarverFiller）。
 */
public final class DecorationFiller {

    /** 邻域依赖半径（对齐 vanilla FEATURES 的 addRequirement(CARVERS, 1)）。 */
    private static final int NEIGHBOR_RADIUS = 1;

    private DecorationFiller() {
    }

    /** 该 chunk 是否已有 CARVERS 未 DECORATED 且非读回的 section（decorate 待处理）。
     * 全 chunk 检测（预加载场景窗口空也能触发）。供 GenQueue.scanAndEnqueue 补触发检查。 */
    public static boolean hasDecoratePending(LevelChunk chunk) {
        for (Integer sy : ((WindowedChunk) chunk).windowedAllSections().keySet()) {
            if (sy > Constants.MAX_CHUNK - 1 || sy < -Constants.MAX_CHUNK) {
                continue;
            }
            if (FarLandsGenState.isOrAfter(chunk, sy, FarLandsGenState.CARVERS)
                    && !FarLandsGenState.isOrAfter(chunk, sy, FarLandsGenState.DECORATED)
                    && !SectionIO.isReading(chunk.getPos().toLong(), sy)) {
                return true;
            }
        }
        return false;
    }

    /** 邻域就绪：目标 chunk ±NEIGHBOR_RADIUS 的 9 个 chunk 均已加载且窗口并集内已生成
     * section 全 ≥ CARVERS（vanilla"邻域 chunk 已 CARVERS"的 per-section 落地）。
     * 未加载/无生成 → 不 ready（等补发）。诊断：未就绪时打 NEIGHBOR 标记缺失邻域。 */
    public static boolean neighborsReady(LevelChunk chunk) {
        ServerLevel level = (ServerLevel) chunk.getLevel();
        ChunkPos cp = chunk.getPos();
        for (int dx = -NEIGHBOR_RADIUS; dx <= NEIGHBOR_RADIUS; dx++) {
            for (int dz = -NEIGHBOR_RADIUS; dz <= NEIGHBOR_RADIUS; dz++) {
                ChunkAccess ca = level.getChunk(cp.x + dx, cp.z + dz, ChunkStatus.FULL, false);
                if (!(ca instanceof LevelChunk neighbor)) {
                    com.inf.farlands.InfFarlands.LOGGER.info(
                            "NEIGHBOR chunk={},{} missing neighbor {},{},{}",
                            cp.x, cp.z, cp.x + dx, cp.z + dz, "not-loaded");
                    return false; // 未加载 → 等 ticket 驱动
                }
                if (!neighborCarversDone(neighbor)) {
                    com.inf.farlands.InfFarlands.LOGGER.info(
                            "NEIGHBOR chunk={},{} neighbor {},{},{} not-carvers",
                            cp.x, cp.z, cp.x + dx, cp.z + dz, "stage<CARVERS");
                    return false;
                }
            }
        }
        return true;
    }

    /** 邻域 chunk 是否"已生成且全 ≥ CARVERS"：窗口并集内有 section（已生成）且全部 ≥ CARVERS。
     * 诊断：判定 false 时打 NCDONE（neighbor 坐标 + keySet 全量 sy + 各 stage + 失败分支）——
     * 区分"allSections 被清空"（keys 缺 section / keySet-empty）与"stage 未升 CARVERS"
     * （stages 有值 < 4）。仅无玩家时打（预加载场景专用，防玩家生成期刷屏）。 */
    private static boolean neighborCarversDone(LevelChunk neighbor) {
        boolean any = false;
        boolean noPlayer = neighbor.getLevel() instanceof ServerLevel sl && sl.players().isEmpty();
        for (Integer sy : ((WindowedChunk) neighbor).windowedAllSections().keySet()) {
            if (sy > Constants.MAX_CHUNK - 1 || sy < -Constants.MAX_CHUNK) {
                continue;
            }
            int stage = FarLandsGenState.getStage(neighbor, sy);
            if (stage < FarLandsGenState.NOISE) {
                continue; // 未生成（懒创建空 section，stage=UNPROCESSED/BIOMES）——不是 decorate
                          // 的依赖：feature placement 目标检查失败天然不写入，跳过
            }
            if (stage < FarLandsGenState.CARVERS) {
                if (noPlayer) {
                    com.inf.farlands.InfFarlands.LOGGER.info(
                            "NCDONE neighbor={},{} fail=stage<CARVERS keys={} stages={}",
                            neighbor.getPos().x, neighbor.getPos().z,
                            neighborKeys(neighbor), neighborStages(neighbor));
                }
                return false;
            }
            any = true;
        }
        if (!any && noPlayer) {
            com.inf.farlands.InfFarlands.LOGGER.info(
                    "NCDONE neighbor={},{} fail=keySet-empty keys={} stages={}",
                    neighbor.getPos().x, neighbor.getPos().z,
                    neighborKeys(neighbor), neighborStages(neighbor));
        }
        return any;
    }

    /** 诊断：allSections keySet 的 sy 列表（升序）。 */
    private static String neighborKeys(LevelChunk neighbor) {
        List<Integer> list = new ArrayList<>(((WindowedChunk) neighbor).windowedAllSections().keySet());
        Collections.sort(list);
        return list.toString();
    }

    /** 诊断：各 sy 的 stage（与 neighborKeys 同序）。 */
    private static String neighborStages(LevelChunk neighbor) {
        StringBuilder sb = new StringBuilder("[");
        List<Integer> list = new ArrayList<>(((WindowedChunk) neighbor).windowedAllSections().keySet());
        Collections.sort(list);
        boolean first = true;
        for (Integer sy : list) {
            if (!first) {
                sb.append(',');
            }
            sb.append(FarLandsGenState.getStage(neighbor, sy));
            first = false;
        }
        return sb.append(']').toString();
    }

    /** 编排：自身 pending + 邻域就绪才跑（维度系统应用 + 升 DECORATED + 标脏）。
     * 返回本次升 DECORATED 的 sectionY 数组。 */
    public static int[] applyDecorationsIfNeeded(ServerLevel level, LevelChunk chunk) {
        boolean pending = hasDecoratePending(chunk);
        boolean ready = pending && neighborsReady(chunk);
        com.inf.farlands.InfFarlands.LOGGER.info("DECORATE chunk={},{} pending={} neighborsReady={}",
                chunk.getPos().x, chunk.getPos().z, pending, ready);
        if (!pending) {
            return new int[0];
        }
        if (!ready) {
            return new int[0]; // 邻域未就绪 → 跳过（补发通道重试）
        }
        // 邻域保加载：neighborsReady=true 与 applyDecorations 执行之间有时窗，decorate 慢
        // （秒级）期间玩家加入后 PRELOAD_TICKET 移除 → 范围外邻居被卸载 → FarLandsGenRegion
        // getChunk 返回 null → getHeight NPE（17:00:19 实证）。±1 邻居加 DECORATE_NEIGHBOR
        // ticket（引用计数），try-finally 对称释放。
        com.inf.farlands.terrain.pipeline.GenQueue.addDecorateNeighborTickets(level, chunk.getPos().x, chunk.getPos().z);
        try {
            systemFor(level).applyDecorations(level, chunk);
        } finally {
            com.inf.farlands.terrain.pipeline.GenQueue.removeDecorateNeighborTickets(level, chunk.getPos().x, chunk.getPos().z);
        }
        // 状态推进 + 标脏：feature 写方块（树/矿/花），必须标脏（读回 section 未标脏，
        // 不标则写盘丢地物；fill/surface/carvers 已标脏的重复标无害）。
        List<Integer> list = new ArrayList<>();
        for (Integer sy : ((WindowedChunk) chunk).windowedAllSections().keySet()) {
            if (FarLandsGenState.isOrAfter(chunk, sy, FarLandsGenState.CARVERS)
                    && !FarLandsGenState.isOrAfter(chunk, sy, FarLandsGenState.DECORATED)) {
                list.add(sy);
            }
        }
        int[] decorated = new int[list.size()];
        for (int i = 0; i < list.size(); i++) {
            int sy = list.get(i);
            decorated[i] = sy;
            FarLandsGenState.setStage(chunk, sy, FarLandsGenState.DECORATED);
            ((WindowedChunk) chunk).markSectionDirty(sy);
        }
        return decorated;
    }

    /** 补发通道 1：该 chunk CARVERS 完成（GenTask carved>0 时调）→ 遍历其 ±1 的 8 个邻域
     * 目标，有 decorate 待处理 → 重新入队（GenTask decorate 阶段重查邻域）。enqueueChunk
     * 的 addGenTicket 需主线程（非线程安全），genPool 线程经 runOnMainThread 包装。 */
    public static void onCarversDone(ServerLevel level, LevelChunk chunk) {
        ChunkPos cp = chunk.getPos();
        int targets = 0;
        for (int dx = -NEIGHBOR_RADIUS; dx <= NEIGHBOR_RADIUS; dx++) {
            for (int dz = -NEIGHBOR_RADIUS; dz <= NEIGHBOR_RADIUS; dz++) {
                if (dx == 0 && dz == 0) {
                    continue; // 自身由当前 GenTask 的 decorate 阶段处理
                }
                int tx = cp.x + dx;
                int tz = cp.z + dz;
                ChunkAccess ca = level.getChunk(tx, tz, ChunkStatus.FULL, false);
                if (ca instanceof LevelChunk target && hasDecoratePending(target)) {
                    targets++;
                    if (level.players().isEmpty()) {
                        com.inf.farlands.InfFarlands.LOGGER.info(
                                "ONC-SUBMIT target={},{}", tx, tz);
                    }
                    // 用无条件入队（enqueueChunk 的 isNearPlayer 在预加载无玩家时恒 false →
                    // 补发断链 → decorate 永不重试 → 光照不触发 → 预加载卡 0%）
                    SectionIO.runOnMainThread(() -> GenQueue.enqueueChunkUnfiltered(target), level);
                }
            }
        }
        com.inf.farlands.InfFarlands.LOGGER.info("ONCARVERS chunk={},{} targets={}",
                cp.x, cp.z, targets);
    }

    /** 按 vanilla 维度 id 分派（Level.NETHER/END 是 ResourceKey 非枚举，不能用 switch）。 */
    private static DecorationSystem systemFor(ServerLevel level) {
        if (level.dimension() == Level.NETHER) {
            return DecorationSystemRegistry.getTheNether();
        }
        if (level.dimension() == Level.END) {
            return DecorationSystemRegistry.getTheEnd();
        }
        return DecorationSystemRegistry.getOverworld();
    }
}
