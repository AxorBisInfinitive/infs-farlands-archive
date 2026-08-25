package com.inf.farlands.terrainPipeline;

import com.inf.farlands.Constants;
import com.inf.farlands.EntitySectionWindow;
import com.inf.farlands.InfFarlands;
import com.inf.farlands.light.FarLandsLightEngine;
import com.inf.farlands.light.LightTaskLock;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.concurrent.locks.LockSupport;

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
 * 光照互斥：fill + initializeLightSources 写本 chunk 方块/天空光源，光照播种
 * （lightChunk，lightPool）读本 chunk + 邻居 ChunkSkyLightSources——fill 拿
 * LightTaskLock 半径 0 锁（仅自身 chunk），与光照任务（半径 2）通过交集互斥：
 * 任何读 B 的光照任务锁集必含 B，fill B 的 {B} 与之冲突 → 播种读到就绪的 B。
 * 锁冲突 → GenQueue.requeue（放回队列重试，CHUNK_IN_FLIGHT 保持）。
 *
 * 执行后 GenQueue.completeTask 清在途 + 再检查窗口并集内未 GEN（覆盖 execute 期间
 * 新入队的 section），保证窗口并集内未生成最终被清空。
 */
public final class GenTask {

    private final LevelChunk chunk;

    public GenTask(LevelChunk chunk) {
        this.chunk = chunk;
    }

    public void execute() {
        Level level = chunk.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) {
            GenQueue.completeTask(chunk);
            return;
        }
        ChunkPos pos = chunk.getPos();
        LightTaskLock taskLock = null;
        if (serverLevel.getChunkSource().getLightEngine() instanceof FarLandsLightEngine fle) {
            taskLock = fle.getTaskLock();
            // 等待获取锁：光照播种任务（持锁有限，finally 必放）占用本 chunk 时 park
            // 退避等待，而非 requeue——requeue 会立即被 drainGen 重新 poll 再 execute
            // → 忙循环占满 genPool（4 worker 全空转，其他 chunk fill 饿死）。
            while (!taskLock.tryLock(pos.x, pos.z, 0)) {
                LockSupport.parkNanos(1_000_000L); // 1ms 退避，防忙循环
            }
        }
        try {
            List<int[]> segments = collectSegments();
            if (!segments.isEmpty()) {
                for (int[] seg : segments) {
                    GenQueue.filler(serverLevel).fill(serverLevel, chunk, seg[0], seg[1]);
                    for (int sy = seg[0]; sy <= seg[1]; sy++) {
                        FarLandsGenState.setStage(chunk, sy, FarLandsGenState.GEN);
                        // fill 直接写 section 无 vanilla 广播 → 补入发送队列（下 tick flush 发 §5 包）
                        InfFarlands.enqueueSectionSend(chunk, sy);
                    }
                }
                // 光照触发（chunk 级去重，见 GenQueue）——含 initializeLightSources，
                // 必须在持锁内：光照播种读本 chunk 天空光源前必须已 fillFrom
                GenQueue.notifyGenerated(chunk);
            }
        } finally {
            if (taskLock != null) {
                taskLock.unlock(pos.x, pos.z, 0);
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