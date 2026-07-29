package com.inf.farlands.mixin.axisYOverflowFix;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(net.minecraft.client.renderer.chunk.RenderRegionCache.class)
public class RenderRegionCacheMixin {

    private static final Logger LOGGER = LoggerFactory.getLogger("inf_farlands.RegionCache");
    private static final ThreadLocal<Boolean> insideRedirect = ThreadLocal.withInitial(() -> false);

    @Inject(method = "createRegion(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/SectionPos;Z)Lnet/minecraft/client/renderer/chunk/RenderChunkRegion;",
            at = @At("HEAD"), cancellable = true)
    private void forceRegionForEmpty(Level level, SectionPos sectionPos, boolean nullForEmpty,
            CallbackInfoReturnable<Object> cir) {
        if (!nullForEmpty || Boolean.TRUE.equals(insideRedirect.get())) return;
        if (sectionPos.y() >= -5 && sectionPos.y() <= 21) return; // skip vanilla
        insideRedirect.set(true);
        try {
            Object region = ((net.minecraft.client.renderer.chunk.RenderRegionCache) (Object) this)
                    .createRegion(level, sectionPos, false);
            LOGGER.info("regionOverride: sectionY={} region={}", sectionPos.y(), region != null ? "non-null" : "NULL");
            cir.setReturnValue(region);
        } finally {
            insideRedirect.set(false);
        }
    }
}
