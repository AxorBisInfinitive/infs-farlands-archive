package com.inf.farlands.terrainPipeline;

import com.inf.farlands.Constants;
import com.inf.farlands.EntitySectionWindow;
import com.inf.farlands.InfFarlands;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * chunk 级生成任务（状态转换批）：一个任务 = 一个 chunk，execute 时收集玩家窗口
 * 并集内该 chunk 未生成的 section，按连续段分组，每段一个 NoiseChunk 填充（批量
 * fill——固定成本从 per-section ×34 降到 per-段 1 次）。
 *
 * 瞬态：触发即建、执行即毁。持 LevelChunk 强引用（防 GC；chunk 卸载后执行写入
 * 已卸载数据区，无害）。
 *
 * 并发：同 chunk 至多一个任务在途（GenQueue.CHUNK_IN_FLIGHT CAS 去重）——因此
 * fill 无并发写 heightmap，无需 synchronized(chunk)；不同 chunk 并行（4 worker）。
 *
 * 执行后 GenQueue.completeTask 清在途 + 再检查窗口并集内未 GEN（覆盖 execute 期间
 * 新入队的 section），保证窗口并集内未生成最终被清空。
 */
public final class GenTask {

    private final LevelChunk chunk;
    /** 该 chunk 到最近玩家的 XZ Chebyshev 距离（入队快照）——GenQueue PriorityQueue 排序，近先生成。 */
    private final int priority;

    public GenTask(LevelChunk chunk) {
        this.chunk = chunk;
        this.priority = computePriority(chunk);
    }

    /** 距最近玩家距离（无玩家 → 0，退化为 FIFO）。 */
    int priority() {
        return this.priority;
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
        Level level = chunk.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) {
            GenQueue.completeTask(chunk);
            return;
        }
        List<int[]> segments = collectSegments();
        if (!segments.isEmpty()) {
            for (int[] seg : segments) {
                GenQueue.filler(serverLevel).fill(serverLevel, chunk, seg[0], seg[1]);
                // 诊断：fill 实际执行范围（累计 → 生成 chunk 数，区分 H-生成 vs H-地形 vs H-序列化）
                InfFarlands.LOGGER.info("GENFILL chunk={},{} seg=[{},{}] secCount={}",
                        chunk.getPos().x, chunk.getPos().z, seg[0], seg[1], seg[1] - seg[0] + 1);
                for (int sy = seg[0]; sy <= seg[1]; sy++) {
                    FarLandsGenState.setStage(chunk, sy, FarLandsGenState.GEN);
                    // fsa 脏标记：fill 写 section 内容（genPool 线程，CHM 安全）
                    ((com.inf.farlands.WindowedChunk) chunk).markSectionDirty(sy);
                }
                // 诊断：fill+标脏后立即检查"非空未标脏"（标脏覆盖是否完整——H-A）
                int missed = 0;
                for (var e : ((com.inf.farlands.WindowedChunk) chunk).windowedAllSections().entrySet()) {
                    if (e.getValue() != null && !e.getValue().hasOnlyAir()
                            && !((com.inf.farlands.WindowedChunk) chunk).isSectionDirty(e.getKey())) {
                        if (missed < 3) {
                            InfFarlands.LOGGER.info("GENFILL-MISSED chunk={},{} sy={}",
                                    chunk.getPos().x, chunk.getPos().z, e.getKey());
                        }
                        missed++;
                    }
                }
                if (missed > 0) {
                    InfFarlands.LOGGER.info("GENFILL-MISSED chunk={},{} missed={}",
                            chunk.getPos().x, chunk.getPos().z, missed);
                }
            }
            GenQueue.notifyGenerated(chunk); // 光照触发（chunk 级去重，见 GenQueue）——LIGHT_IN_FLIGHT 置位
            for (int[] seg : segments) {
                for (int sy = seg[0]; sy <= seg[1]; sy++) {
                    // fill 直接写 section 无 vanilla 广播 → 补入发送队列（下 tick flush 发 §5 包）。
                    // 移到 notifyGenerated 后：flush 检查 LIGHT_IN_FLIGHT 必 true → 留队列等光照
                    // 完成 → §5 带正确光照（方块+光照同到，防客户端 0 层黑）。
                    InfFarlands.enqueueSectionSend(chunk, sy);
                }
            }
        }
        GenQueue.completeTask(chunk);
    }

    /** 收集该 chunk 在窗口并集内、未 GEN、可玩范围（clamp 段顶防 cellStartBlockY 溢出）的连续段。 */
    private List<int[]> collectSegments() {
        List<int[]> segments = new ArrayList<>();
        int[] curMin = {0};
        int[] curMax = {-1};
        boolean[] open = {false};
        EntitySectionWindow.forEachSectionInAnyWindow(sy -> {
            if (sy > Constants.MAX_CHUNK - 1 || sy < -Constants.MAX_CHUNK) {
                return;
            }
            if (FarLandsGenState.isOrAfter(chunk, sy, FarLandsGenState.GEN)) {
                return;
            }
            // fsa 读回在途：跳过（读回完成回调会单 section 入队，stage 恢复后不再生成）
            if (com.inf.farlands.serialize.SectionIO.isReading(chunk.getPos().toLong(), sy)) {
                return;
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
        });
        if (open[0]) {
            segments.add(new int[]{curMin[0], curMax[0]});
        }
        return segments;
    }
}