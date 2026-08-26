package com.inf.farlands.mixin.worldBorder;

import com.inf.farlands.Config;

import it.unimi.dsi.fastutil.longs.LongIterator;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraft.world.level.Level;

import net.neoforged.neoforge.common.world.chunk.ForcedChunkManager;

import org.slf4j.Logger;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(MinecraftServer.class)
public class MinecraftServerMixin {

    // 方法：
    // public int getAbsoluteMaxWorldSize() {
    // return 29999984;
    // }

    @Overwrite
    public int getAbsoluteMaxWorldSize() {
        return Config.borderAbsoluteMax - 16; // chunk
    }

    // ---- fsa：禁用 spawn chunk 预生成等待（A）----
    // 原版 prepareLevels 用 while (getTickingGenerated() < j) 阻塞等待出生点 spawn chunk
    // 预生成完成。跳过等待：地形由 GenQueue 按需驱动；forced chunks 恢复保留。

    @Shadow
    private static Logger LOGGER;

    @Shadow
    private final Map<ResourceKey<Level>, ServerLevel> levels = null;

    @Shadow
    protected long nextTickTimeNanos;

    @Shadow
    private static long PREPARE_LEVELS_DEFAULT_DELAY_NANOS;

    @Shadow
    protected void waitUntilNextTick() {
    }

    @Shadow
    public final ServerLevel overworld() {
        return null;
    }

    @Shadow
    private void updateMobSpawningFlags() {
    }

    @Overwrite
    private void prepareLevels(ChunkProgressListener listener) {
        ServerLevel serverlevel = this.overworld();
        LOGGER.info("Preparing start region for dimension {}", serverlevel.dimension().location());
        BlockPos blockpos = serverlevel.getSharedSpawnPos();
        listener.updateSpawnPos(new ChunkPos(blockpos));
        ServerChunkCache serverchunkcache = serverlevel.getChunkSource();
        this.nextTickTimeNanos = Util.getNanos();
        serverlevel.setDefaultSpawnPos(blockpos, serverlevel.getSharedSpawnAngle());
        // fsa：跳过 spawn chunk 预生成等待（原版 while getTickingGenerated < j 阻塞）——
        // 地形由 GenQueue 按需生成。forced chunks 恢复保留。
        for (ServerLevel serverlevel1 : this.levels.values()) {
            ForcedChunksSavedData forcedchunkssaveddata = serverlevel1.getDataStorage()
                    .get(ForcedChunksSavedData.factory(), "chunks");
            if (forcedchunkssaveddata != null) {
                LongIterator longiterator = forcedchunkssaveddata.getChunks().iterator();
                while (longiterator.hasNext()) {
                    long k = longiterator.nextLong();
                    ChunkPos chunkpos = new ChunkPos(k);
                    serverlevel1.getChunkSource().updateChunkForced(chunkpos, true);
                }
                ForcedChunkManager.reinstatePersistentChunks(serverlevel1, forcedchunkssaveddata);
            }
        }
        this.nextTickTimeNanos = Util.getNanos() + PREPARE_LEVELS_DEFAULT_DELAY_NANOS;
        this.waitUntilNextTick();
        listener.stop();
        this.updateMobSpawningFlags();
    }
}
