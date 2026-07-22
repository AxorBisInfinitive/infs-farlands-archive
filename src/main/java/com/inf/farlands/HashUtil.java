package com.inf.farlands;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.reflect.Method;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;

public class HashUtil {

    public static long hashPos(long x, long y, long z) {
        long h = x * 0x9E3779B97F4A7C15L;
        h ^= Long.rotateLeft(y * 0x9E3779B97F4A7C15L, 31);
        h ^= Long.rotateLeft(z * 0x9E3779B97F4A7C15L, 33);
        return h;
    }

    public static long hashSection(long x, long y, long z) {
        long h = x * 0x9E3779B97F4A7C15L;
        h ^= Long.rotateLeft(z * 0x9E3779B97F4A7C15L, 21);
        h ^= Long.rotateLeft(y * 0x9E3779B97F4A7C15L, 42);
        return h;
    }

    // --- FastUtil tables + volatile swap (A+D: no ConcurrentHashMap, no Long boxing) ---
    public static volatile Long2ObjectOpenHashMap<IntBlockPos> blockLookup = new Long2ObjectOpenHashMap<>();
    public static volatile Long2ObjectOpenHashMap<IntSectionPos> sectionLookup = new Long2ObjectOpenHashMap<>();

    public static synchronized void putBlock(long key, IntBlockPos val) {
        synchronized (blockLookup) { blockLookup.put(key, val); }
    }
    public static IntBlockPos getBlock(long key) {
        Long2ObjectOpenHashMap<IntBlockPos> tbl = blockLookup;
        synchronized (tbl) { return tbl.get(key); }
    }
    public static synchronized void putSection(long key, IntSectionPos val) {
        synchronized (sectionLookup) { sectionLookup.put(key, val); }
    }
    public static IntSectionPos getSection(long key) {
        Long2ObjectOpenHashMap<IntSectionPos> tbl = sectionLookup;
        synchronized (tbl) { return tbl.get(key); }
    }

    public static void trimLookups(long currentTick) {
        long cutoff = currentTick - 600;
        Long2ObjectOpenHashMap<IntBlockPos> oldBlock = blockLookup;
        blockLookup = new Long2ObjectOpenHashMap<>();
        Long2ObjectOpenHashMap<IntSectionPos> oldSection = sectionLookup;
        Long2ObjectOpenHashMap<IntSectionPos> next = new Long2ObjectOpenHashMap<>();
        synchronized (oldSection) {
            for (IntSectionPos p : oldSection.values()) {
                if (p.lastAccess >= cutoff) next.put(hashSection(p.x, p.y, p.z), p);
            }
        }
        sectionLookup = next;
    }

    // ---- Reflection-based access to LayerLightSectionStorage protected methods ----
    private static final Method GET_DATA_LAYER;
    private static final Method GET_DATA_LAYER_TO_WRITE;
    static {
        try {
            GET_DATA_LAYER = LayerLightSectionStorage.class.getDeclaredMethod("getDataLayer", long.class, boolean.class);
            GET_DATA_LAYER.setAccessible(true);
            GET_DATA_LAYER_TO_WRITE = LayerLightSectionStorage.class.getDeclaredMethod("getDataLayerToWrite", long.class);
            GET_DATA_LAYER_TO_WRITE.setAccessible(true);
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    public static DataLayer callGetDataLayer(Object storage, long key, boolean cached) {
        try { return (DataLayer) GET_DATA_LAYER.invoke(storage, key, cached); }
        catch (Exception e) { return null; }
    }
    public static DataLayer callGetDataLayerToWrite(Object storage, long key) {
        try { return (DataLayer) GET_DATA_LAYER_TO_WRITE.invoke(storage, key); }
        catch (Exception e) { return null; }
    }
}
