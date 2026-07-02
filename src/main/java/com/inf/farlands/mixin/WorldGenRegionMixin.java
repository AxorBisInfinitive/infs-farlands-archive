package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.util.Locale;
import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.ReportedException;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(WorldGenRegion.class)
public abstract class WorldGenRegionMixin {

    private static final Logger FARLANDS_LOG = LogUtils.getLogger();

    @Shadow
    @Final
    private ChunkAccess center;

    @Shadow
    private ServerLevel level;

    @Shadow
    @Final
    private StaticCache2D<?> cache;

    @Shadow
    @Final
    private ChunkStep generatingStep;

    private static final Field HAS_CHUNK_GS_FIELD;
    private static final java.lang.reflect.Method HAS_CHUNK_DEPS_METHOD;
    private static final java.lang.reflect.Method HAS_CHUNK_SIZE_METHOD;

    private static final java.lang.reflect.Method DIFF_METHOD;
    private static final java.lang.reflect.Method DAYTIME_METHOD;
    private static final java.lang.reflect.Method MOON_METHOD;

    static {
        try {
            HAS_CHUNK_GS_FIELD = WorldGenRegion.class.getDeclaredField(
                "generatingStep"
            );
            HAS_CHUNK_GS_FIELD.setAccessible(true);
            Class<?> gsType = HAS_CHUNK_GS_FIELD.getType();
            HAS_CHUNK_DEPS_METHOD = gsType.getMethod("directDependencies");
            HAS_CHUNK_SIZE_METHOD = java.util.List.class.getMethod("size");

            DIFF_METHOD = ServerLevel.class.getMethod("getDifficulty");
            DAYTIME_METHOD = ServerLevel.class.getMethod("getDayTime");
            MOON_METHOD = ServerLevel.class.getMethod("getMoonBrightness");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Overwrite
    public ChunkAccess getChunk(
        int x,
        int z,
        ChunkStatus chunkStatus,
        boolean requireChunk
    ) {
        int i = this.center.getPos().getChessboardDistance(x, z);
        ChunkStatus chunkstatus =
            i >= this.generatingStep.directDependencies().size()
                ? null
                : this.generatingStep.directDependencies().get(i);
        final Object generationchunkholder;
        if (chunkstatus != null) {
            Object holder;
            try {
                holder = this.cache.get(x, z);
                FARLANDS_LOG.warn(
                    "[InfFarlands] cache hit at ({}, {}) center=({}, {}), " +
                        "chunkStatus={}, chunkstatus={}",
                    x,
                    z,
                    this.center.getPos().x,
                    this.center.getPos().z,
                    chunkStatus,
                    chunkstatus
                );
            } catch (IllegalArgumentException e) {
                holder = (
                    (ServerChunkCache) this.level.getChunkSource()
                ).chunkMap.getVisibleChunkIfPresent(ChunkPos.asLong(x, z));
                FARLANDS_LOG.warn(
                    "[InfFarlands] cache miss at ({}, {}) center=({}, {}), " +
                        "visibleHolder={}, chunkStatus={}, chunkstatus={}",
                    x,
                    z,
                    this.center.getPos().x,
                    this.center.getPos().z,
                    holder != null ? "present" : "null",
                    chunkStatus,
                    chunkstatus
                );
                if (holder != null && chunkStatus.isOrBefore(chunkstatus)) {
                    ChunkAccess chunkaccess = (
                        (net.minecraft.server.level.GenerationChunkHolder) holder
                    ).getChunkIfPresentUnchecked(chunkstatus);
                    FARLANDS_LOG.warn(
                        "[InfFarlands] getChunkIfPresentUnchecked({}) → {}",
                        chunkstatus,
                        chunkaccess != null ? "found" : "null"
                    );
                    if (chunkaccess != null) {
                        return chunkaccess;
                    }
                }
            }
            if (holder != null) {
                if (chunkStatus.isOrBefore(chunkstatus)) {
                    ChunkAccess chunkaccess = (
                        (net.minecraft.server.level.GenerationChunkHolder) holder
                    ).getChunkIfPresentUnchecked(chunkstatus);
                    if (chunkaccess != null) {
                        return chunkaccess;
                    }
                    FARLANDS_LOG.warn(
                        "[InfFarlands] cache hit but getChunkIfPresentUnchecked({}) → null, " +
                            "holder persistedStatus={}",
                        chunkstatus,
                        (
                            (net.minecraft.server.level.GenerationChunkHolder) holder
                        ).getPersistedStatus()
                    );
                } else {
                    FARLANDS_LOG.warn(
                        "[InfFarlands] cache hit but chunkStatus={} isAfter chunkstatus={}",
                        chunkStatus,
                        chunkstatus
                    );
                }
            }
            generationchunkholder = holder;
        } else {
            generationchunkholder = null;
        }

        CrashReport crashreport = CrashReport.forThrowable(
            new IllegalStateException(
                "Requested chunk unavailable during world generation"
            ),
            "Exception generating new chunk"
        );
        CrashReportCategory crashreportcategory = crashreport.addCategory(
            "Chunk request details"
        );
        crashreportcategory.setDetail(
            "Requested chunk",
            String.format(Locale.ROOT, "%d, %d", x, z)
        );
        crashreportcategory.setDetail("Generating status", () ->
            this.generatingStep.targetStatus().getName()
        );
        crashreportcategory.setDetail("Requested status", chunkStatus::getName);
        final Object ghForReport = generationchunkholder;
        crashreportcategory.setDetail("Actual status", () ->
            ghForReport == null
                ? "[out of cache bounds]"
                : (
                      (net.minecraft.server.level.GenerationChunkHolder) ghForReport
                  )
                      .getPersistedStatus()
                      .getName()
        );
        crashreportcategory.setDetail("Maximum allowed status", () ->
            chunkstatus == null ? "null" : chunkstatus.getName()
        );
        crashreportcategory.setDetail(
            "Dependencies",
            this.generatingStep.directDependencies()::toString
        );
        crashreportcategory.setDetail("Requested distance", i);
        crashreportcategory.setDetail(
            "Generating chunk",
            this.center.getPos()::toString
        );
        throw new ReportedException(crashreport);
    }

    @Overwrite
    public boolean hasChunk(int chunkX, int chunkZ) {
        try {
            if (center == null) return false;
            long dist = (long) center
                .getPos()
                .getChessboardDistance(chunkX, chunkZ);
            Object generatingStep = HAS_CHUNK_GS_FIELD.get(this);
            Object deps = HAS_CHUNK_DEPS_METHOD.invoke(generatingStep);
            int size = (int) HAS_CHUNK_SIZE_METHOD.invoke(deps);
            return dist >= 0L && dist < (long) size;
        } catch (Exception e) {
            return true;
        }
    }

    @Overwrite
    public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) {
        try {
            Difficulty diff = (Difficulty) DIFF_METHOD.invoke(level);
            long time = (long) DAYTIME_METHOD.invoke(level);
            float moon = (float) MOON_METHOD.invoke(level);
            return new DifficultyInstance(diff, time, 0L, moon);
        } catch (Exception e) {
            return new DifficultyInstance(Difficulty.NORMAL, 0L, 0L, 0F);
        }
    }
}
