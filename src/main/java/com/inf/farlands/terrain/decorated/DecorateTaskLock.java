package com.inf.farlands.terrain.decorated;

import com.inf.farlands.util.Long2ObjectStripedMap;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import net.minecraft.world.level.ChunkPos;

/**
 * decorate 写段锁，半径 1（3×3 = 9 chunk），仿 {@code LightTaskLock} 模式。
 *
 * <p>背景：OreFeature 的 BulkSectionAccess 经 FarLandsGenRegion（WRITE_RADIUS=1）跨界
 * acquire 邻居 chunk 的 section——两个相邻 chunk 的 decorate 任务并行时双 acquire 同一
 * PalettedContainer → ThreadingDetector 抛 "Accessing PalettedContainer from multiple
 * threads"（持有者线程的 release 侧）。surface/carvers 也 acquire（LevelChunkSection
 * setBlockState 4 参 useLocks=true → getAndSet）且不跨界，但会被邻居 decorate 的跨界写
 * 波及——因此 GenTask 的 surface→carvers→decorate 三段共持一把锁，半径 1 精确覆盖全部
 * 写冲突组合（写范围 {C±1} 相交 ⟺ 中心距离 ≤2 ⟺ 锁范围 {C±1} 相交）。
 *
 * <p>获取按 chunk key 排序防死锁；任一失败回滚已获锁并返回 false——调用方跳过写段，
 * 由 GenTask.completeTask 的 retry 重新入队（fill 已完成的 section 不重跑）；无阻塞。
 *
 * <p>线程安全：StripedMap CAS；与光照 LightTaskLock 互不相关（不同 StripedMap，光照只写
 * DataLayer 不 acquire PalettedContainer）。
 */
public final class DecorateTaskLock {

    public static final int RADIUS = 1;
    private static final int KEY_COUNT = (RADIUS * 2 + 1) * (RADIUS * 2 + 1); // 9

    private static final Long2ObjectStripedMap<AtomicBoolean> LOCKS =
            new Long2ObjectStripedMap<>(1 << 8);

    /** 锁失败时间戳：chunkKey → 最近一次 tryLock 失败的 System.currentTimeMillis()。
     * 补发通道（completeTask retry / preload / scanChunk）据此冷却——锁被邻居持续持有时
     * 重试必失败，立即重试形成风暴（GENTASK-EXEC 258 万次/42s 实证）。条目有界（预加载
     * 81 chunk + 玩家视距），isOnCooldown 顺带清过期条目防无界增长。 */
    private static final ConcurrentHashMap<Long, Long> LAST_FAIL = new ConcurrentHashMap<>();

    /**
     * key 缓冲 ThreadLocal 复用：tryLock 在多个 genPool worker 并发调用（每任务一线程），
     * 不能像 LightTaskLock 那样用实例字段。消除每次 tryLock 的 new long[9]。
     */
    private static final ThreadLocal<long[]> KEY_BUF = ThreadLocal.withInitial(() -> new long[KEY_COUNT]);

    private DecorateTaskLock() {
    }

    /** 尝试获取中心 chunk 半径 {@link #RADIUS} 内全部锁；任一失败回滚并返回 false。 */
    public static boolean tryLock(int chunkX, int chunkZ) {
        long[] keys = KEY_BUF.get();
        int n = 0;
        for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                keys[n++] = ChunkPos.asLong(chunkX + dx, chunkZ + dz);
            }
        }
        Arrays.sort(keys, 0, n);
        int acquired = 0;
        for (int i = 0; i < n; i++) {
            AtomicBoolean lock = LOCKS.computeIfAbsent(keys[i], k -> new AtomicBoolean());
            if (lock.compareAndSet(false, true)) {
                acquired++;
            } else {
                // 回滚已获取的锁
                for (int j = 0; j < acquired; j++) {
                    AtomicBoolean held = LOCKS.get(keys[j]);
                    if (held != null) {
                        held.set(false);
                    }
                }
                LAST_FAIL.put(ChunkPos.asLong(chunkX, chunkZ), System.currentTimeMillis());
                return false;
            }
        }
        return true;
    }

    /** 该 chunk 是否处于锁失败冷却期（距上次 tryLock 失败 &lt; cooldownMs）。 */
    public static boolean isOnCooldown(int chunkX, int chunkZ, long cooldownMs) {
        Long t = LAST_FAIL.get(ChunkPos.asLong(chunkX, chunkZ));
        if (t == null) {
            return false;
        }
        if (System.currentTimeMillis() - t >= cooldownMs) {
            LAST_FAIL.remove(ChunkPos.asLong(chunkX, chunkZ)); // 过期清理，防条目无界增长
            return false;
        }
        return true;
    }

    /** 释放中心 chunk 半径内全部锁。 */
    public static void unlock(int chunkX, int chunkZ) {
        for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                long key = ChunkPos.asLong(chunkX + dx, chunkZ + dz);
                AtomicBoolean lock = LOCKS.get(key);
                if (lock != null) {
                    lock.set(false);
                }
            }
        }
    }
}
