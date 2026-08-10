package com.inf.farlands.light;

import com.inf.farlands.WindowedChunk;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.lighting.LayerLightEventListener;

/**
 * FarLands replacement for {@link LevelLightEngine} and
 * {@code ThreadedLevelLightEngine}.
 *
 * <p>Wraps {@link FarLandsSkyLightEngine} and {@link FarLandsBlockLightEngine},
 * both backed by single-layer {@link DataLayerStorage}. Sky engine uses a
 * 256-block sub-region model; block engine is self-limiting by emission level.
 *
 * <p>Incremental propagation (block placement/removal) runs synchronously on
 * the server thread — no async window, no swap, no COW. Heavy initialization
 * ({@link #initializeLight}) goes to a background queue.
 */
public class FarLandsLightEngine extends LevelLightEngine {

    final FarLandsSkyLightEngine skyEngine;
    final FarLandsBlockLightEngine blockEngine;
    final LightChunkGetter chunkSource;
    private final boolean hasSkyLight;
    private final ConcurrentLinkedQueue<Runnable> asyncQueue = new ConcurrentLinkedQueue<>();
    private final Executor asyncExecutor = run -> new Thread(run, "FarLands-Light-Init").start();

    public FarLandsLightEngine(LightChunkGetter chunkSource, boolean hasSkyLight) {
        super(chunkSource, false, false); // don't create vanilla engines
        this.chunkSource = chunkSource;
        this.hasSkyLight = hasSkyLight;
        this.skyEngine = hasSkyLight ? new FarLandsSkyLightEngine(chunkSource) : null;
        this.blockEngine = new FarLandsBlockLightEngine(chunkSource);
    }

    // ==================== LightEventListener ====================

    @Override
    public void checkBlock(BlockPos pos) {
        blockEngine.checkBlock(pos);
        if (skyEngine != null) skyEngine.checkBlock(pos);
    }

    @Override
    public boolean hasLightWork() {
        return (skyEngine != null && skyEngine.hasLightWork())
                || blockEngine.hasLightWork()
                || !asyncQueue.isEmpty();
    }

    @Override
    public int runLightUpdates() {
        // Drain async queue first (light engine thread)
        Runnable task;
        while ((task = asyncQueue.poll()) != null) task.run();

        int i = 0;
        i += blockEngine.runLightUpdates();
        if (skyEngine != null) i += skyEngine.runLightUpdates();
        return i;
    }

    @Override
    public void updateSectionStatus(SectionPos pos, boolean isEmpty) {
        blockEngine.updateSectionStatus(pos, isEmpty);
        if (skyEngine != null) skyEngine.updateSectionStatus(pos, isEmpty);
    }

    @Override
    public void setLightEnabled(ChunkPos pos, boolean enabled) {
        blockEngine.setLightEnabled(pos, enabled);
        if (skyEngine != null) skyEngine.setLightEnabled(pos, enabled);
    }

    @Override
    public void propagateLightSources(ChunkPos pos) {
        blockEngine.propagateLightSources(pos);
        if (skyEngine != null) skyEngine.propagateLightSources(pos);
    }

    // ==================== LevelLightEngine overrides ====================

    @Override
    public int getRawBrightness(BlockPos pos, int skyDarken) {
        int sky = skyEngine == null ? 0 : skyEngine.getLightValue(pos) - skyDarken;
        int block = blockEngine.getLightValue(pos);
        return Math.max(block, sky);
    }

    @Override
    public LayerLightEventListener getLayerListener(LightLayer layer) {
        if (layer == LightLayer.BLOCK) return blockEngine;
        return skyEngine != null ? skyEngine : LayerLightEventListener.DummyLightLayerEventListener.INSTANCE;
    }

    @Override
    public void queueSectionData(LightLayer layer, SectionPos pos, DataLayer data) {
        if (layer == LightLayer.BLOCK) {
            if (data != null) blockEngine.setDataLayer(pos.asLong(), data);
            else blockEngine.updateSectionStatus(pos, true);
        } else if (skyEngine != null) {
            if (data != null) skyEngine.setDataLayer(pos.asLong(), data);
            else skyEngine.updateSectionStatus(pos, true);
        }
    }

    @Override
    public boolean lightOnInSection(SectionPos pos) {
        long key = pos.asLong();
        return blockEngine.getDataLayer(key) != null
                || (skyEngine != null && skyEngine.getDataLayer(key) != null);
    }

    @Override
    public void retainData(ChunkPos pos, boolean retain) {
        // no-op — single-layer storage has no retention concept
    }

    // ==================== new public API ====================

    /** Direct access for persistence (§5 packets, ChunkSerializer). */
    public DataLayer getSkyDataLayer(SectionPos pos) {
        return skyEngine == null ? null : skyEngine.getDataLayer(pos.asLong());
    }

    /** Direct access for persistence (§5 packets, ChunkSerializer). */
    public DataLayer getBlockDataLayer(SectionPos pos) {
        return blockEngine.getDataLayer(pos.asLong());
    }

    /**
     * Update active sub-regions based on player section Y.
     * Called from {@code InfFarlands.onServerTick}.
     */
    public void updateActiveSubRegions(int playerSectionY) {
        if (skyEngine == null) return;
        int center = playerSectionY >> 4;
        skyEngine.setActiveRange(center - 1, center + 1);
    }

    // ==================== initializeLight (async) ====================

    /**
     * Initialize light DataLayers for a chunk. Async — runs on background
     * thread, returns immediately. Caller should NOT wait for the future
     * (data will be ready after next {@link #runLightUpdates}).
     */
    public CompletableFuture<ChunkAccess> initializeLight(ChunkAccess chunk, boolean lightEnabled) {
        return CompletableFuture.supplyAsync(() -> {
            if (chunk instanceof WindowedChunk wc) {
                for (var e : wc.windowedAllSections().entrySet()) {
                    LevelChunkSection s = e.getValue();
                    if (s == null || s.hasOnlyAir()) continue;
                    int sy = e.getKey();
                    SectionPos sp = SectionPos.of(chunk.getPos(), sy);
                    blockEngine.updateSectionStatus(sp, false);
                    if (skyEngine != null) skyEngine.updateSectionStatus(sp, false);
                }
            }
            setLightEnabled(chunk.getPos(), lightEnabled);
            retainData(chunk.getPos(), false);
            return chunk;
        }, asyncExecutor);
    }

    public FarLandsLightPacketData buildLightPacket(ChunkPos pos) {
        var sky = new Int2ObjectOpenHashMap<byte[]>();
        var block = new Int2ObjectOpenHashMap<byte[]>();
        var lc = chunkSource.getChunkForLighting(pos.x, pos.z);
        if (!(lc instanceof WindowedChunk wc)) return new FarLandsLightPacketData(sky, block);
        for (var e : wc.windowedAllSections().entrySet()) {
            int sy = e.getKey();
            LevelChunkSection sec = e.getValue();
            if (sec == null || sec.hasOnlyAir()) continue;
            SectionPos sp = SectionPos.of(pos, sy);
            if (skyEngine != null) {
                DataLayer sl = skyEngine.getDataLayer(sp.asLong());
                if (sl != null && !sl.isEmpty()) sky.put(sy, sl.copy().getData());
            }
            DataLayer bl = blockEngine.getDataLayer(sp.asLong());
            if (bl != null && !bl.isEmpty()) block.put(sy, bl.copy().getData());
        }
        return new FarLandsLightPacketData(sky, block);
    }

    // ==================== ChunkMap compatibility ====================

    public void tryScheduleUpdate() {
        // no-op — synchronous propagation, no separate light thread
    }

    public CompletableFuture<?> waitForPendingTasks(int x, int z) {
        return CompletableFuture.completedFuture(null);
    }
}
