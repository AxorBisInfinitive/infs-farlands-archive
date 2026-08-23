package com.inf.farlands.light;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongPriorityQueue;
import it.unimi.dsi.fastutil.longs.LongPriorityQueues;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Unit;
import net.minecraft.world.level.ChunkPos;

/**
 * 服务端光照传播任务队列（方案 1：per-chunk 并行）。
 *
 * 方块变化/section 变化/chunk 点亮按 chunk 合并为 {@link ChunkTasks}，主线程只入队，
 * 后台传播线程池按 chunk 取任务执行。{@code onComplete} 供生成管线/发送前等待。
 *
 * 线程安全：{@code chunkTasks} 用 ConcurrentHashMap（computeIfAbsent 原子创建），
 * 每个 ChunkTasks 的状态（isQueued/isExecuting）用该任务对象自身同步；
 * {@code dirtyPos} 用 fastutil synchronized 队列。入队/取可在任意线程。
 */
public final class FarLandsLightQueue {

    /** 任务期间保持 chunk 加载的 ticket（半径 0，只保加载不卸载，不强制生成）。 */
    public static final TicketType<Unit> CHUNK_WORK_TICKET =
            TicketType.create("inf_farlands_light", (a, b) -> 0, 0);

    /** chunk key → 未完成任务。任务执行时被 takeTask 移除；重新入队经 requeue 放回。 */
    private final ConcurrentHashMap<Long, ChunkTasks> chunkTasks = new ConcurrentHashMap<>();
    private final LongPriorityQueue dirtyPos = LongPriorityQueues.synchronize(new LongArrayFIFOQueue());
    /** chunk key → 未完成 light 任务引用计数（决定 ticket 生命周期，见 addWorkRef/removeWorkRef）。 */
    private final ConcurrentHashMap<Long, AtomicInteger> workRefs = new ConcurrentHashMap<>();

    public boolean isEmpty() {
        return chunkTasks.isEmpty();
    }

    public boolean hasWork() {
        return !dirtyPos.isEmpty();
    }

    // ==================== enqueue（任意线程，线程安全） ====================

    public ChunkTasks queueBlockChange(BlockPos pos) {
        return enqueueImpl(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4),
                tasks -> tasks.changedPositions.add(pos.immutable()));
    }

    public ChunkTasks queueSectionChange(SectionPos pos, boolean isEmpty) {
        return enqueueImpl(ChunkPos.asLong(pos.x(), pos.z()), tasks -> {
            if (tasks.changedSectionSet == null) {
                tasks.changedSectionSet = new HashMap<>();
            }
            tasks.changedSectionSet.put(pos.y(), isEmpty);
        });
    }

    public ChunkTasks queueChunkLighting(ChunkPos pos, Runnable lightTask) {
        return enqueueImpl(ChunkPos.asLong(pos.x, pos.z), tasks -> {
            if (tasks.lightTasks == null) {
                tasks.lightTasks = new ArrayList<>();
            }
            tasks.lightTasks.add(lightTask);
        });
    }

    public ChunkTasks queueChunkUnload(ChunkPos pos) {
        return enqueueImpl(ChunkPos.asLong(pos.x, pos.z), tasks -> tasks.isUnload = true);
    }

    /**
     * 合并入队：同 chunk 已存在任务则并入。正在执行的任务已被 takeTask 移除，
     * computeIfAbsent 会新建——retry 循环不冲突（旧任务 isExecuting 时重试取到新任务）。
     */
    private ChunkTasks enqueueImpl(long key, Consumer<ChunkTasks> action) {
        while (true) {
            ChunkTasks tasks = chunkTasks.computeIfAbsent(key, ChunkTasks::new);
            synchronized (tasks) {
                if (tasks.isExecuting) {
                    continue;
                }
                action.accept(tasks);
                if (!tasks.isQueued) {
                    tasks.isQueued = true;
                    dirtyPos.enqueue(key);
                }
                return tasks;
            }
        }
    }

    // ==================== consume（调度，主线程串行） ====================

    /** 取下一个有任务的 chunk key；无则 Long.MIN_VALUE。 */
    public long nextDirty() {
        synchronized (dirtyPos) {
            return dirtyPos.isEmpty() ? Long.MIN_VALUE : dirtyPos.dequeueLong();
        }
    }

    /** 从 map 取走任务并标记执行中。 */
    public ChunkTasks takeTask(long key) {
        ChunkTasks tasks = chunkTasks.remove(key);
        if (tasks == null) {
            return null;
        }
        synchronized (tasks) {
            tasks.isExecuting = true;
        }
        return tasks;
    }

    /** 锁冲突时放回队列（下轮重试）。若执行期间已有同 chunk 新任务，合并内容，不覆盖。 */
    public void requeue(ChunkTasks tasks) {
        synchronized (tasks) {
            tasks.isExecuting = false;
            tasks.isQueued = true;
        }
        ChunkTasks existing = chunkTasks.putIfAbsent(tasks.chunkCoordinate, tasks);
        if (existing != null) {
            synchronized (existing) {
                existing.changedPositions.addAll(tasks.changedPositions);
                if (tasks.changedSectionSet != null) {
                    if (existing.changedSectionSet == null) {
                        existing.changedSectionSet = new HashMap<>();
                    }
                    existing.changedSectionSet.putAll(tasks.changedSectionSet);
                }
                if (tasks.lightTasks != null) {
                    if (existing.lightTasks == null) {
                        existing.lightTasks = new ArrayList<>();
                    }
                    existing.lightTasks.addAll(tasks.lightTasks);
                }
                existing.isUnload |= tasks.isUnload;
                if (!existing.isQueued) {
                    existing.isQueued = true;
                    dirtyPos.enqueue(existing.chunkCoordinate);
                }
            }
        } else {
            dirtyPos.enqueue(tasks.chunkCoordinate);
        }
    }

    /** 按 chunk 查询未完成任务（发送前等待光照完成用）。 */
    public CompletableFuture<Void> getChunkSyncFuture(int chunkX, int chunkZ) {
        ChunkTasks tasks = chunkTasks.get(ChunkPos.asLong(chunkX, chunkZ));
        return tasks == null ? CompletableFuture.completedFuture(null) : tasks.onComplete;
    }

    // ==================== ticket 引用计数 ====================

    /** 任务入队后 +1，返回新计数（==1 表示首个任务，应加 ticket）。 */
    public int addWorkRef(long key) {
        return workRefs.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
    }

    /** 任务完成后 -1，返回新计数（<=0 表示无剩余任务，应移除 ticket）。 */
    public int removeWorkRef(long key) {
        AtomicInteger refs = workRefs.get(key);
        if (refs == null) {
            return 0;
        }
        int v = refs.decrementAndGet();
        if (v <= 0) {
            workRefs.remove(key);
        }
        return v;
    }

    // ==================== ChunkTasks ====================

    public static final class ChunkTasks {
        public final long chunkCoordinate;
        public final Set<BlockPos> changedPositions = new ObjectOpenHashSet<>();
        /** 绝对 sectionY → 是否空。null = 无变化。 */
        public Map<Integer, Boolean> changedSectionSet;
        public List<Runnable> lightTasks;
        public boolean isUnload;
        public boolean isQueued;
        public boolean isExecuting;
        public boolean isTicketAdded;
        public final CompletableFuture<Void> onComplete = new CompletableFuture<>();

        public ChunkTasks(long chunkCoordinate) {
            this.chunkCoordinate = chunkCoordinate;
        }

        public int chunkX() {
            return ChunkPos.getX(this.chunkCoordinate);
        }

        public int chunkZ() {
            return ChunkPos.getZ(this.chunkCoordinate);
        }
    }
}