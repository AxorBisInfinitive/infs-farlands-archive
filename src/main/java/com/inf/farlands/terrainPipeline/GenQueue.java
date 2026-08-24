package com.inf.farlands.terrainPipeline;

import com.inf.farlands.Config;
import com.inf.farlands.EntitySectionWindow;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import net.minecraft.world.level.chunk.LevelChunk;

/**
 * 地形管线生成任务队列（静态）。per-section 瞬态任务，全局并发队列，4 worker
 * 异步消费（drainGen 仿光照 drainLight 的 consumerActive CAS 单例调度）。
 *
 * 每次唤醒消费 ≤ {@link Config#maxGenTasksPerTick}（宽松防风暴，非严格每 tick 计数）：
 * 唤醒源 = onServerTick（tick()）+ 入队（enqueue）。消费完不自动重检（避免连锁
 * 消费超限），剩余留待下轮唤醒。
 *
 * 线程：入队/唤醒在主线程（触发）；drainGen 在 worker 线程。任务执行只操作
 * CHM（状态 attachment）+ getSection 懒创建（数组越界保护），多 worker 安全。
 */
public final class GenQueue {

    private static final ConcurrentLinkedQueue<GenTask> QUEUE = new ConcurrentLinkedQueue<>();

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "farlands-gen");
        t.setDaemon(true);
        return t;
    });

    private static final AtomicBoolean consumerActive = new AtomicBoolean();

    private GenQueue() {
    }

    /** Y 触发：单 section 入队（主线程）。幂等：已生成不入队。 */
    public static void enqueue(LevelChunk chunk, int sectionY) {
        if (FarLandsGenState.isOrAfter(chunk, sectionY, FarLandsGenState.GEN)) {
            return;
        }
        QUEUE.add(new GenTask(chunk, sectionY));
        wakeConsumer();
    }

    /** XZ 触发：chunk 短路完成（主线程）→ 收集玩家窗口并集内未生成的 section 入队。 */
    public static void enqueueChunk(LevelChunk chunk) {
        EntitySectionWindow.forEachSectionInAnyWindow(sy -> {
            if (!FarLandsGenState.isOrAfter(chunk, sy, FarLandsGenState.GEN)) {
                QUEUE.add(new GenTask(chunk, sy));
            }
        });
        wakeConsumer();
    }

    /** onServerTick 每 tick 唤醒（消费一批）。 */
    public static void tick() {
        wakeConsumer();
    }

    private static void wakeConsumer() {
        if (consumerActive.compareAndSet(false, true)) {
            try {
                POOL.submit(GenQueue::drainGen);
            } catch (RejectedExecutionException e) {
                consumerActive.set(false); // 池已关闭，回滚激活标志
            }
        }
    }

    private static void drainGen() {
        try {
            int budget = Config.maxGenTasksPerTick;
            for (int i = 0; i < budget; i++) {
                GenTask task = QUEUE.poll();
                if (task == null) {
                    break;
                }
                task.execute();
            }
        } finally {
            consumerActive.set(false);
        }
    }
}