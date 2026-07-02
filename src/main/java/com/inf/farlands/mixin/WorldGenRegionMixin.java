package com.inf.farlands.mixin;

import java.lang.reflect.Field;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(WorldGenRegion.class)
public abstract class WorldGenRegionMixin {

    @Shadow
    @Final
    private ChunkAccess center;

    @Shadow
    private ServerLevel level;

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

    @Overwrite
    public ChunkAccess getChunk(int chunkX, int chunkZ) {
        if (
            chunkX > 1875000 ||
            chunkX < -1875000 ||
            chunkZ > 1875000 ||
            chunkZ < -1875000
        ) {
            try {
                java.lang.reflect.Field f =
                    WorldGenRegion.class.getDeclaredField("cache");
                f.setAccessible(true);
                Object cache = f.get(this);
                com.mojang.logging.LogUtils.getLogger().warn(
                    "[IF] getChunk2 x=" +
                        chunkX +
                        " z=" +
                        chunkZ +
                        " cache=" +
                        cache,
                    new Exception("getChunk2 stacktrace")
                );
            } catch (Exception ignored) {}
        }
        return ((WorldGenRegion) (Object) this).getChunk(
            chunkX,
            chunkZ,
            net.minecraft.world.level.chunk.status.ChunkStatus.EMPTY
        );
    }
}
