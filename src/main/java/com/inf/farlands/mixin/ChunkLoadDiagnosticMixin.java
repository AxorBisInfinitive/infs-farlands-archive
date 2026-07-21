package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerChunkCache.class)
public class ChunkLoadDiagnosticMixin {

    private static final Logger LOG = LogUtils.getLogger();

    @Inject(method = "getChunk", at = @At("RETURN"))
    private void logChunkLoad(int cx, int cz, ChunkStatus status, boolean require,
                              CallbackInfoReturnable<net.minecraft.world.level.chunk.ChunkAccess> cir) {
        var chunk = cir.getReturnValue();
        int absX = cx < 0 ? -cx : cx;
        int absZ = cz < 0 ? -cz : cz;
        if (absX > 1000000 || absZ > 1000000 || cx < -1000 || cz < -1000) {
            LOG.info("[FarLands] getChunk({},{}) status={} require={} -> {}",
                cx, cz, status, require,
                chunk != null ? "LOADED sections=" + chunk.getSections().length : "NULL");
        }
    }
}
