package com.inf.farlands;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.BlockLightEngine;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.lighting.SkyLightEngine;

/**
 * Light Engine 窗口化（light_engine.md）。
 *
 * scheduleEnsure 在 server thread 同步建层 + 写 queued（getDataLayerData 立即可读），
 * 耗时种子扫描 + enqueue 异步走 PRE_UPDATE。TTL 清理在 trimExtremeLayers。
 */
public final class ExtremeLightHelper {
    private ExtremeLightHelper() {
    }

    // ---- TTL ----
    private static final Map<Long, Long> layerLastAccess = new ConcurrentHashMap<>();
    private static final int TTL_TICKS = 600;

    private static boolean hasRelevantBlocks(LevelChunk chunk, int sectionY) {
        LevelChunkSection s = ((WindowedChunk) chunk).windowedAllSections().get(sectionY);
        return s != null && !s.hasOnlyAir();
    }

    // ---------- schedule ----------

    public static void scheduleEnsure(ServerLevel level, LevelChunk chunk, int sectionY) {
        if (sectionY >= -5 && sectionY <= 20)
            return;
        if (!hasRelevantBlocks(chunk, sectionY))
            return;
        LevelLightEngine lle = level.getChunkSource().getLightEngine();
        Object listener = lle.getLayerListener(LightLayer.SKY);
        if (listener == null || !(lle instanceof ThreadedLevelLightEngine tle))
            return;

        long secKey = SectionPos.asLong(chunk.getPos().x, sectionY, chunk.getPos().z);
        SkyLightEngine sky = (SkyLightEngine) lle.getLayerListener(LightLayer.SKY);
        BlockLightEngine block = (BlockLightEngine) lle.getLayerListener(LightLayer.BLOCK);
        Object skyStorage = HashUtil.skyStorage(sky);
        Object blStorage = HashUtil.blockStorage(block);

        // 幂等：updating 有层 → 只刷新 TTL
        DataLayer existing = HashUtil.callGetDataLayer(skyStorage, secKey, true);
        if (existing != null && !existing.isEmpty()) {
            layerLastAccess.put(secKey, InfFarlands.getServerTickCount());
            return;
        }

        // 同步建层（server thread——createDataLayer + queueSectionData，不依赖 light engine 线程）
        int[] buildSections = { sectionY - 1, sectionY, sectionY + 1 };
        for (int sy : buildSections) {
            long key = SectionPos.asLong(chunk.getPos().x, sy, chunk.getPos().z);
            DataLayer sl = HashUtil.callCreateDataLayer(skyStorage, key);
            if (sl != null && !sl.isEmpty())
                HashUtil.callQueueSectionData(skyStorage, key, sl.copy());
            DataLayer bl = HashUtil.callCreateDataLayer(blStorage, key);
            if (bl != null && !bl.isEmpty())
                HashUtil.callQueueSectionData(blStorage, key, bl.copy());
        }

        // TTL 刷新
        long now = InfFarlands.getServerTickCount();
        for (int sy : buildSections)
            layerLastAccess.put(SectionPos.asLong(chunk.getPos().x, sy, chunk.getPos().z), now);

        // 异步：种子扫描 + enqueue（耗时，走 PRE_UPDATE）
        HashUtil.enqueuePreUpdateTask(tle, chunk.getPos().x, chunk.getPos().z,
                () -> executeSeedAndEnqueue(level, chunk, sectionY, sky, block));
    }

    // ---------- 异步部分（light task 内）----------

    private static void executeSeedAndEnqueue(ServerLevel level, LevelChunk chunk, int sectionY,
            SkyLightEngine sky, BlockLightEngine block) {

        long secKey = SectionPos.asLong(chunk.getPos().x, sectionY, chunk.getPos().z);

        // 3x3 chunk 扫描 lowestSourceY
        int lowestSourceY = Integer.MAX_VALUE;
        int[] nbrOffsets = { -1, 0, 1 };
        for (int dx : nbrOffsets) {
            for (int dz : nbrOffsets) {
                LevelChunk nc = level.getChunk(chunk.getPos().x + dx, chunk.getPos().z + dz);
                if (nc == null)
                    continue;
                Map<Integer, LevelChunkSection> all = ((WindowedChunk) nc).windowedAllSections();
                if (all == null)
                    continue;
                for (Map.Entry<Integer, LevelChunkSection> e : all.entrySet()) {
                    int nsy = e.getKey();
                    if (nsy < sectionY - 2 || nsy > sectionY + 2)
                        continue;
                    LevelChunkSection sec = e.getValue();
                    if (sec == null || sec.hasOnlyAir())
                        continue;
                    int blockYBase = nsy << 4;
                    for (int x = 0; x < 16; x++) {
                        for (int z = 0; z < 16; z++) {
                            for (int y = 15; y >= 0; y--) {
                                if (!sec.getBlockState(x, y, z).isAir()) {
                                    int blockY = blockYBase + y;
                                    if (blockY < lowestSourceY)
                                        lowestSourceY = blockY;
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        }

        // 种子写入
        Object skyStorage = HashUtil.skyStorage(sky);
        if (lowestSourceY != Integer.MAX_VALUE) {
            DataLayer skyLayer = HashUtil.callGetDataLayerToWrite(skyStorage, secKey);
            if (skyLayer != null) {
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        for (int y = 15; y >= 0; y--) {
                            int blockY = (sectionY << 4) + y;
                            skyLayer.set(x, y, z, blockY > lowestSourceY ? 15 : 0);
                        }
                    }
                }
            }
        }

        // sky enqueue
        if (lowestSourceY != Integer.MAX_VALUE) {
            int sourceY = Math.max(lowestSourceY + 1, sectionY << 4);
            int sourceRelY = sourceY - (sectionY << 4);
            if (sourceRelY >= 0 && sourceRelY < 16) {
                DataLayer skyLayer = HashUtil.callGetDataLayer(skyStorage, secKey, true);
                if (skyLayer != null) {
                    for (int x = 0; x < 16; x++) {
                        for (int z = 0; z < 16; z++) {
                            if (skyLayer.get(x, sourceRelY, z) == 0)
                                continue;
                            int bx = (chunk.getPos().x << 4) + x;
                            int bz = (chunk.getPos().z << 4) + z;
                            long pos = HashUtil.hashPos((long) bx, (long) sourceY, (long) bz);
                            HashUtil.putBlock(pos, new IntBlockPos(bx, sourceY, bz));
                            HashUtil.skyEnqueueInc(sky, pos, HashUtil.skyAddSourceEntry());
                        }
                    }
                }
            }
        }

        // block 光源扫描
        int[] buildSections = { sectionY - 1, sectionY, sectionY + 1 };
        for (int sy : buildSections) {
            LevelChunk nc = level.getChunk(chunk.getPos().x, chunk.getPos().z);
            if (nc == null)
                continue;
            LevelChunkSection sec = ((WindowedChunk) nc).windowedAllSections().get(sy);
            if (sec == null)
                continue;
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = 0; y < 16; y++) {
                        int emission = sec.getBlockState(x, y, z).getLightEmission();
                        if (emission <= 0)
                            continue;
                        int bx = (nc.getPos().x << 4) + x;
                        int by = (sy << 4) + y;
                        int bz = (nc.getPos().z << 4) + z;
                        long pos = HashUtil.hashPos((long) bx, (long) by, (long) bz);
                        HashUtil.putBlock(pos, new IntBlockPos(bx, by, bz));
                        long entry = net.minecraft.world.level.lighting.LightEngine.QueueEntry
                                .increaseLightFromEmission(emission, false);
                        HashUtil.blockEnqueueInc(block, pos, entry);
                    }
                }
            }
        }
    }

    // ---------- TTL 清理 ----------

    public static void trimExtremeLayers(ServerLevel level, long currentTick) {
        long cutoff = currentTick - TTL_TICKS;
        LevelLightEngine lle = level.getChunkSource().getLightEngine();
        if (lle.getLayerListener(LightLayer.SKY) instanceof SkyLightEngine sky
                && lle.getLayerListener(LightLayer.BLOCK) instanceof BlockLightEngine block) {
            Object skyStorage = HashUtil.skyStorage(sky);
            Object blStorage = HashUtil.blockStorage(block);
            layerLastAccess.entrySet().removeIf(e -> {
                if (e.getValue() >= cutoff)
                    return false;
                IntSectionPos sp = IntSectionPos.getSectionPos(e.getKey());
                if (EntitySectionWindow.inAnyWindow(sp.y))
                    return false;
                HashUtil.callUpdateSectionStatus(skyStorage, e.getKey(), true);
                HashUtil.callUpdateSectionStatus(blStorage, e.getKey(), true);
                return true;
            });
        }
    }
}
