package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Diagnostic: logs chunk loads to find why negative-side chunks
 * show "waiting chunk" on the client.
 */
@Mixin(ServerLevel.class)
public class ChunkLoadDiagnosticMixin {

    private static final Logger LOG = LogUtils.getLogger();

    @Inject(method = "getChunk", at = @At("RETURN"))
    private void logChunkLoad(int cx, int cz, net.minecraft.world.level.chunk.ChunkStatus status, boolean require,
                              CallbackInfoReturnable<LevelChunk> cir) {
        LevelChunk chunk = cir.getReturnValue();
        if (cx < 0 || cz < 0) {
            LOG.info("[FarLands] getChunk({},{}) status={} require={} -> {}",
                cx, cz, status, require,
                chunk != null ? "LOADED sections=" + chunk.getSections().length : "NULL");
        }
    }
}
