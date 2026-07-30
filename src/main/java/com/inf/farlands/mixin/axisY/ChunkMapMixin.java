package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Method;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkMap.class)
public class ChunkMapMixin {

    // 34-section window: [sectionY-17, sectionY+16].
    // 2×17 coverage eliminates the 1/17 blind spot from floorMod wrap.
    // (good1 design; cynicism5 inflated to 49; reverted to 34.)
    private static final int HALF_BELOW = 17;
    private static final int HALF_ABOVE = 16;

    private static final Method M_BUILD_WINDOW;
    private static final Method M_FILL_WINDOW;

    static {
        try {
            M_BUILD_WINDOW = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            M_BUILD_WINDOW.setAccessible(true);

            M_FILL_WINDOW = NoiseBasedChunkGenerator.class
                    .getDeclaredMethod("fillWindowSections",
                            ServerLevel.class, ChunkAccess.class, int.class, int.class);
            M_FILL_WINDOW.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Inject(method = "markChunkPendingToSend(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/chunk/LevelChunk;)V",
            at = @At("HEAD"))
    private static void onMarkChunkPendingToSend(ServerPlayer player, LevelChunk chunk, CallbackInfo ci) {
        tryRebuildWindow(player, chunk);
    }

    @Unique
    private static void tryRebuildWindow(ServerPlayer player, LevelChunk chunk) {
        try {
            int sectionY = player.getBlockY() / 16;
            int minY = sectionY - HALF_BELOW;
            int maxY = sectionY + HALF_ABOVE;

            M_BUILD_WINDOW.invoke(chunk, minY, maxY);

            NoiseBasedChunkGenerator gen =
                    (NoiseBasedChunkGenerator) player.serverLevel().getChunkSource().getGenerator();
            M_FILL_WINDOW.invoke(gen, player.serverLevel(), chunk, minY, maxY);
            M_BUILD_WINDOW.invoke(chunk, minY, maxY);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Called from InfFarlands.onServerTick when a player's sectionY
     * changes significantly.  Rebuilds the window for all
     * already-tracked chunks so fillWindowSections picks up any
     * sections that buildWindow just created in allSections.
     */
    @Unique
    public static void rebuildTrackedChunkWindows(ServerPlayer player) {
        int sectionY = player.getBlockY() / 16;
        ServerLevel level = player.serverLevel();
        NoiseBasedChunkGenerator gen =
                (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        int minY = sectionY - HALF_BELOW;
        int maxY = sectionY + HALF_ABOVE;
        int viewDist = level.getServer().getPlayerList().getViewDistance();
        net.minecraft.world.level.ChunkPos center = player.chunkPosition();
        for (int dx = -viewDist; dx <= viewDist; dx++) {
            for (int dz = -viewDist; dz <= viewDist; dz++) {
                net.minecraft.world.level.chunk.ChunkAccess ca = level.getChunkSource().getChunk(
                        center.x + dx, center.z + dz,
                        net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
                if (ca instanceof LevelChunk chunk) {
                    try {
                        M_BUILD_WINDOW.invoke(chunk, minY, maxY);
                        M_FILL_WINDOW.invoke(gen, level, chunk, minY, maxY);
                        M_BUILD_WINDOW.invoke(chunk, minY, maxY);
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }
}
