package com.inf.farlands.mixin.render;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.concurrent.Future;
import net.minecraft.client.renderer.SectionOcclusionGraph;

@Mixin(SectionOcclusionGraph.class)
public class SectionOcclusionGraphMixin {

    private static final Logger LOGGER = LoggerFactory.getLogger("inf_farlands.OcclusionGraph");

    @Shadow
    private Future<?> fullUpdateTask;

    @Inject(method = "invalidate", at = @At("HEAD"))
    private void onInvalidate(CallbackInfo ci) {
        LOGGER.info("invalidate called");
    }

    @Inject(method = "update", at = @At("TAIL"))
    private void waitForFullUpdate(CallbackInfo ci) {
        if (this.fullUpdateTask != null) {
            long start = System.nanoTime();
            try {
                this.fullUpdateTask.get();
            } catch (Exception ignored) {
            }
            long ms = (System.nanoTime() - start) / 1_000_000;
            LOGGER.info("fullUpdate waited {}ms", ms);
        }
    }
}
