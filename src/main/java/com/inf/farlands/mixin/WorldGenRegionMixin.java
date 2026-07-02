package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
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
    private static final AtomicLong NULL_CHUNKSTATUS_COUNT = new AtomicLong();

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
        if (chunkstatus == null) {
            long count = NULL_CHUNKSTATUS_COUNT.incrementAndGet();
            long cx = this.center.getPos().x;
            if ((cx > 10_000_000 || cx < -10_000_000) && count % 10_000 == 1) {
                FARLANDS_LOG.warn(
                    "[InfFarlands] chunkstatus=null #{}: requested=({},{}), center=({},{}), " +
                        "status={}, dist={}",
                    count,
                    x,
                    z,
                    cx,
                    this.center.getPos().z,
                    this.generatingStep.targetStatus(),
                    i
                );
            }
            return this.center;
        }
        Object holder;
        try {
            holder = this.cache.get(x, z);
        } catch (IllegalArgumentException e) {
            holder = (
                (ServerChunkCache) this.level.getChunkSource()
            ).chunkMap.getVisibleChunkIfPresent(ChunkPos.asLong(x, z));
            if (holder != null && chunkStatus.isOrBefore(chunkstatus)) {
                ChunkAccess chunkaccess = (
                    (net.minecraft.server.level.GenerationChunkHolder) holder
                ).getChunkIfPresentUnchecked(chunkstatus);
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
            }
        }
        generationchunkholder = holder;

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
        long cx = this.center.getPos().x;
        long cz = this.center.getPos().z;
        if (
            cx > 10_000_000 ||
            cx < -10_000_000 ||
            cz > 10_000_000 ||
            cz < -10_000_000
        ) {
            FARLANDS_LOG.warn(
                "[InfFarlands] about to crash in getChunk: " +
                    "requested=({},{}), center=({},{}), chunkStatus={}, chunkstatus={}, " +
                    "gh={}, dist={}, generatingStatus={}",
                x,
                z,
                cx,
                cz,
                chunkStatus,
                chunkstatus,
                ghForReport == null
                    ? "null"
                    : (
                          (net.minecraft.server.level.GenerationChunkHolder) ghForReport
                      ).getPersistedStatus(),
                i,
                this.generatingStep.targetStatus()
            );
        }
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
