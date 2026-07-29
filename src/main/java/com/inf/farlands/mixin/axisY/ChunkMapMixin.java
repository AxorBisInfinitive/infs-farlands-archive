package com.inf.farlands.mixin.axisY;

import com.inf.farlands.InfFarlands;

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

    private static final Method M_BUILD_WINDOW;

    static {
        try {
            M_BUILD_WINDOW = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            M_BUILD_WINDOW.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static int logCount;

    @Inject(method = "markChunkPendingToSend(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/chunk/LevelChunk;)V", at = @At("HEAD"))
    private static void onMarkChunkPendingToSend(ServerPlayer player, LevelChunk chunk, CallbackInfo ci) {
        try {
            int sectionY = player.getBlockY() / 16;
            int minY = sectionY - 8;
            int maxY = sectionY + 8;
            if (logCount++ < 10) {
                InfFarlands.LOGGER.info("markChunkPendingToSend playerY={} sectionY={} window=[{},{}] chunk={}",
                        player.getBlockY(), sectionY, minY, maxY, chunk.getPos());
            }
            M_BUILD_WINDOW.invoke(chunk, minY, maxY);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
