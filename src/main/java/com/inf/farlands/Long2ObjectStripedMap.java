package com.inf.farlands;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.function.LongFunction;
import java.util.function.Predicate;

/**
 * 无装箱分段 map：fastutil Long2ObjectOpenHashMap × 64 段 + synchronized。
 *
 * 替代 ConcurrentHashMap&lt;Long, V&gt;——后者在传播热路径（每秒 ~2800 万次 get/put）
 * 的 Long key 自动装箱（JFR 134.5G）+ 桶树化 comparableClassFor 反射（已由 hashPos
 * 外层 fmix 消除）+ 扩容 Node 分配 ≈ 每秒 0.96G 垃圾 → young GC 风暴。
 *
 * 本实现：long key 直接进 fastutil 原始类型 map（零装箱）、线性探测（无 Node）、
 * 64 段锁（吞吐余量 7 倍：基准 192M ops/s vs 游戏需求 28M）。
 *
 * 并发：所有操作在段锁内（每段互斥，无数据竞争）；swap（双 map 窗口）在引用级。
 * putIfAbsent/computeIfAbsent 的原子性由段锁保证（fastutil 自身非线程安全）。
 */
public final class Long2ObjectStripedMap<V> {

    private static final int SEG_BITS = 6;
    private static final int SEG_COUNT = 1 << SEG_BITS;
    private static final int SEG_MASK = SEG_COUNT - 1;

    private final Long2ObjectOpenHashMap<V>[] segments;
    private final Object[] locks;

    /** expectedCapacity = 预期条目峰值（每段容量 = peak/64，预分配防扩容）。 */
    @SuppressWarnings("unchecked")
    public Long2ObjectStripedMap(int expectedCapacity) {
        int perSeg = Math.max(16, (expectedCapacity >> SEG_BITS) + 1);
        segments = new Long2ObjectOpenHashMap[SEG_COUNT];
        locks = new Object[SEG_COUNT];
        for (int i = 0; i < SEG_COUNT; i++) {
            segments[i] = new Long2ObjectOpenHashMap<>(perSeg);
            locks[i] = new Object();
        }
    }

    /** 分段：key 高/低位混合后取低 6 位（与 CHM spread 同思路，均匀）。 */
    private int seg(long key) {
        return (int) ((key ^ (key >>> 32)) & SEG_MASK);
    }

    public V get(long key) {
        synchronized (locks[seg(key)]) {
            return segments[seg(key)].get(key);
        }
    }

    public V put(long key, V val) {
        synchronized (locks[seg(key)]) {
            return segments[seg(key)].put(key, val);
        }
    }

    /** 返回被删旧值（null = 不存在）。 */
    public V remove(long key) {
        synchronized (locks[seg(key)]) {
            return segments[seg(key)].remove(key);
        }
    }

    /** 返回旧值（null = 首次）——语义与 CHM.putIfAbsent 一致（SeedDiag/logConflict 依赖）。 */
    public V putIfAbsent(long key, V val) {
        synchronized (locks[seg(key)]) {
            return segments[seg(key)].putIfAbsent(key, val);
        }
    }

    /** 已存在不重算（storage.getOrCreate / LightTaskLock 依赖）。 */
    public V computeIfAbsent(long key, LongFunction<V> mapping) {
        int s = seg(key);
        synchronized (locks[s]) {
            Long2ObjectOpenHashMap<V> m = segments[s];
            V v = m.get(key);
            if (v == null) {
                v = mapping.apply(key);
                m.put(key, v);
            }
            return v;
        }
    }

    public boolean containsKey(long key) {
        synchronized (locks[seg(key)]) {
            return segments[seg(key)].containsKey(key);
        }
    }

    /** 逐段锁内 removeIf（section/aquifer 的 lastAccess TTL 清理用）。 */
    public void removeIf(Predicate<V> predicate) {
        for (int i = 0; i < SEG_COUNT; i++) {
            synchronized (locks[i]) {
                segments[i].values().removeIf(predicate);
            }
        }
    }

    public int size() {
        int n = 0;
        for (int i = 0; i < SEG_COUNT; i++) {
            synchronized (locks[i]) {
                n += segments[i].size();
            }
        }
        return n;
    }

    public boolean isEmpty() {
        for (int i = 0; i < SEG_COUNT; i++) {
            synchronized (locks[i]) {
                if (!segments[i].isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }
}
