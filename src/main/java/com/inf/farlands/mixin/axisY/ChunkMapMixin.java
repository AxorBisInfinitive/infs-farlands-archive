package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Method;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkMap.class)
public class ChunkMapMixin {

    /** Sections per side of the window; total = 2*HALF + 1 = 49 sections */
    private static final int HALF_WINDOW_SECTIONS = 24;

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
        try {
            int sectionY = player.getBlockY() / 16;
            int minY = sectionY - HALF_WINDOW_SECTIONS;
            int maxY = sectionY + HALF_WINDOW_SECTIONS;

            M_BUILD_WINDOW.invoke(chunk, minY, maxY);

            // Only fill if the window overlaps the noise settings range.
            // At extreme Y (e.g. 2.14B) the window has no reachable terrain.
            NoiseBasedChunkGenerator gen =
                    (NoiseBasedChunkGenerator) player.serverLevel().getChunkSource().getGenerator();
            M_FILL_WINDOW.invoke(gen, player.serverLevel(), chunk, minY, maxY);
            M_BUILD_WINDOW.invoke(chunk, minY, maxY);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
