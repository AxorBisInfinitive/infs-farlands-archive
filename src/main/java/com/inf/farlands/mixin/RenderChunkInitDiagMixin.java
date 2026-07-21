package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.renderer.chunk.RenderChunk")
public class RenderChunkInitDiagMixin {

    private static final Logger LOG = LogUtils.getLogger();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void logInit(LevelChunk wrapped, CallbackInfo ci) {
        int cx = wrapped.getPos().x;
        int cz = wrapped.getPos().z;
        if (cx < -1000 || cx > 1000000) {
            int airCount = 0;
            for (var s : wrapped.getSections()) {
                if (s == null || s.hasOnlyAir()) airCount++;
            }
            LOG.info("[FarLands] RenderChunk init ({},{}) sections={} air={}",
                cx, cz, wrapped.getSections().length, airCount);
        }
    }
}
