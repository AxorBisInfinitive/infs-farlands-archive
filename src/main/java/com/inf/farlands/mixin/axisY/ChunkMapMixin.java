package com.inf.farlands.mixin.axisY;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

@Mixin(ChunkMap.class)
public class ChunkMapMixin {

    private static final int MIN_WINDOW_Y = -8;
    private static final int MAX_WINDOW_Y = 24;
    private static final Method M_BUILD_WINDOW;

    static {
        try {
            M_BUILD_WINDOW = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            M_BUILD_WINDOW.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Inject(method = "markChunkPendingToSend(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/chunk/LevelChunk;)V", at = @At("HEAD"))
    private static void onMarkChunkPendingToSend(ServerPlayer player, LevelChunk chunk, CallbackInfo ci) {
        try {
            int sectionY = player.getBlockY() / 16;
            int minY = Math.max(sectionY - 17, MIN_WINDOW_Y);
            int maxY = Math.min(sectionY + 16, MAX_WINDOW_Y);
            if (minY <= maxY) {
                M_BUILD_WINDOW.invoke(chunk, minY, maxY);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
