package com.inf.farlands.mixin.worldOverflowFix;

import com.inf.farlands.InfFarlands;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 诊断：ServerChunkCache.getChunk 请求远处 chunk（|x|,|z| > 12）→ 触发短路 enqueueChunk
 * 洪水级联。定位"谁在 getChunk 远处"（Beardifier 或其他），含调用栈。
 */
@Mixin(ServerChunkCache.class)
public class ServerChunkCacheGetChunkMixin {

    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("HEAD"))
    private void genLoopLog(int x, int z, ChunkStatus status, boolean require, CallbackInfoReturnable<ChunkAccess> cir) {
        if (Math.abs(x) > 12 || Math.abs(z) > 12) {
            if (InfFarlands.genLoopThrottle()) {
                InfFarlands.LOGGER.info("GENLOOP getChunk far chunk={},{} status={} require={}", x, z, status, require);
            }
        }
    }
}