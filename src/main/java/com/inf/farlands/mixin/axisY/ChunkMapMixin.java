package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ChunkMap;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkMap.class)
public class ChunkMapMixin {

    /** Sections per side of the window; total window = 2*HALF + 1 = 49 sections */
    private static final int HALF_WINDOW_SECTIONS = 24;

    private static final Method M_BUILD_WINDOW;
    private static final Field F_ALL_SECTIONS;
    private static final Method M_FILL_WINDOW;

    static {
        try {
            M_BUILD_WINDOW = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            M_BUILD_WINDOW.setAccessible(true);

            F_ALL_SECTIONS = ChunkAccess.class.getDeclaredField("allSections");
            F_ALL_SECTIONS.setAccessible(true);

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
            // No position clamping — window follows player Y anywhere.
            // Size is fixed at 49 sections to prevent OOM.

            M_BUILD_WINDOW.invoke(chunk, minY, maxY);

            // Check for sections in the window that have no block data yet.
            @SuppressWarnings("unchecked")
            Map<Integer, LevelChunkSection> all =
                    (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(chunk);

            boolean hasGaps = false;
            for (int sy = minY; sy <= maxY; sy++) {
                LevelChunkSection s = all.get(sy);
                if (s == null || s.hasOnlyAir()) {
                    hasGaps = true;
                    break;
                }
            }

            if (hasGaps) {
                ServerLevel level = player.serverLevel();
                NoiseBasedChunkGenerator gen =
                        (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
                M_FILL_WINDOW.invoke(gen, level, chunk, minY, maxY);
                // Rebuild window — fillWindowSections populated allSections,
                // now we need those sections in windowSections for sending.
                M_BUILD_WINDOW.invoke(chunk, minY, maxY);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
