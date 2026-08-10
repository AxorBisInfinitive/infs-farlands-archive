package com.inf.farlands.light;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;

/**
 * Single-layer light storage replacing vanilla's queued/updating/visible
 * triple-buffer + swap + COW. One {@code Long2ObjectOpenHashMap<DataLayer>}
 * per engine. All methods are synchronized because the async
 * {@code initializeLight} path runs on a background thread while propagation
 * and reads run on the server thread.
 */
public class DataLayerStorage {
    private final Long2ObjectOpenHashMap<DataLayer> map = new Long2ObjectOpenHashMap<>();

    public synchronized DataLayer get(long key) {
        return map.get(key);
    }

    public synchronized DataLayer getOrCreate(long key) {
        DataLayer dl = map.get(key);
        if (dl == null) {
            dl = new DataLayer();
            map.put(key, dl);
        }
        return dl;
    }

    public synchronized void put(long key, DataLayer layer) {
        map.put(key, layer);
    }

    public synchronized DataLayer remove(long key) {
        return map.remove(key);
    }

    public synchronized boolean containsKey(long key) {
        return map.containsKey(key);
    }
}
