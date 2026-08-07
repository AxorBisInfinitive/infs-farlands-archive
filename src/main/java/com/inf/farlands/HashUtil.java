package com.inf.farlands;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.lang.reflect.Method;

import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;

public class HashUtil {
    public static long hashPos(long x, long y, long z) {
        // 定稿哈希（用户严格证明：无非平凡仿射恒等碰撞——proof.md）：
        // h(x,y,z) = P(y,z) ^ fmix(x)，P 无损拼接，fmix = MurmurHash3 finalizer 变体
        long xb = ((y & 0xFFFFFFFFL) << 32) | (z & 0xFFFFFFFFL);
        long ha = x & 0xFFFFFFFFL;
        ha ^= ha >>> 33;
        ha *= 0xFF51AFD7ED558CCDL;
        ha ^= ha >>> 33;
        ha *= 0xC4CEB9FE1A85EC53L;
        ha ^= ha >>> 33;
        return xb ^ ha;
    }

    // 双 Map

    private static volatile Map<Long, IntBlockPos> blockLookup = new ConcurrentHashMap<>();
    private static volatile Map<Long, IntBlockPos> oldBlockLookup;

    public static void putBlock(long key, IntBlockPos val) {
        IntBlockPos prev = blockLookup.putIfAbsent(key, val);
        if (prev != null && (prev.x != val.x || prev.y != val.y || prev.z != val.z)) {
            logConflict("block", key, prev.x, prev.y, prev.z, val.x, val.y, val.z);
        }
    }

    public static IntBlockPos getBlock(long key) {
        IntBlockPos bp = blockLookup.get(key);
        if (bp != null) return bp;
        Map<Long, IntBlockPos> old = oldBlockLookup;
        return old != null ? old.get(key) : null;
    }

    public static void swapBlockLookup() {
        oldBlockLookup = blockLookup;
        blockLookup = new ConcurrentHashMap<>();
    }

    // ------------------------------------------------------------

    public static long hashSection(long x, long y, long z) {
        return hashPos(x, y, z);
    }
// ------------------------------------------------------------

    public static final Map<Long, IntSectionPos> sectionLookup = new ConcurrentHashMap<>();

    public static void putSection(long key, IntSectionPos val) {
        IntSectionPos prev = sectionLookup.putIfAbsent(key, val);
        if (prev != null && (prev.x != val.x || prev.y != val.y || prev.z != val.z)) {
            logConflict("section", key, prev.x, prev.y, prev.z, val.x, val.y, val.z);
        }
    }

    public static IntSectionPos getSection(long key) {
        return sectionLookup.get(key);
    }

    // --------------------------------------------

    /** 哈希碰撞报警（随机碰撞兜底：同 key 异坐标，理论概率 ~n²/2⁶⁴，限频 1s） */
    private static volatile long lastConflictLog = 0;

    private static void logConflict(String kind, long key, int ox, int oy, int oz, int nx, int ny, int nz) {
        long now = System.currentTimeMillis();
        long last = lastConflictLog;
        if (now - last < 1000) {
            return;
        }
        lastConflictLog = now;
        InfFarlands.LOGGER.info("HASHCONFLICT {} key=0x{} old={},{},{} new={},{},{}",
                kind, Long.toHexString(key), ox, oy, oz, nx, ny, nz);
    }

    // --------------------------------------------
    public static volatile long diagSetStoredLevelCreate = 0;
    public static volatile long diagBlockPosMiss = 0;

    // --------------------------------------------

    public static void trimLookups(long currentTick) {
        long cutoff = currentTick - 600;
        swapBlockLookup();
        sectionLookup.values().removeIf(p -> p.lastAccess < cutoff);
    }

    // --------------------------------------------

    private static final Method GET_DATA_LAYER;
    private static final Method GET_DATA_LAYER_TO_WRITE;

    static {
        try {
            GET_DATA_LAYER = LayerLightSectionStorage.class.getDeclaredMethod("getDataLayer", long.class, boolean.class);
            GET_DATA_LAYER.setAccessible(true);
            GET_DATA_LAYER_TO_WRITE = LayerLightSectionStorage.class
                    .getDeclaredMethod("getDataLayerToWrite", long.class);
            GET_DATA_LAYER_TO_WRITE.setAccessible(true);
        } catch (Exception error) {
            throw new RuntimeException(error);
        }
    }

    public static DataLayer callGetDataLayer(Object storage, long key, boolean cached) {
        try {
            return (DataLayer) GET_DATA_LAYER.invoke(storage, key, cached);
        } catch (Exception error) {
            return null;
        }
    }

    public static DataLayer callGetDataLayerToWrite(Object storage, long key) {
        try {
            return (DataLayer) GET_DATA_LAYER_TO_WRITE.invoke(storage, key);
        } catch (Exception error) {
            return null;
        }
    }
}
