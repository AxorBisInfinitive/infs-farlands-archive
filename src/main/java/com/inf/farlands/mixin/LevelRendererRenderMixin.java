package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererRenderMixin {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int LOG_INTERVAL = 100;
    private int frameCounter;

    @Shadow
    private it.unimi.dsi.fastutil.objects.ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;

    @Inject(method = "renderSectionLayer", at = @At("HEAD"))
    private void onRenderSectionLayerHead(RenderType type, double camX, double camY, double camZ,
                                           com.mojang.math.Matrix4f pose, com.mojang.math.Matrix4f proj, CallbackInfo ci) {
        frameCounter++;
        if (frameCounter % LOG_INTERVAL != 0) return;
        int count = 0;
        for (SectionRenderDispatcher.RenderSection s : this.visibleSections) {
            if (s.getCompiled() != null && !s.getCompiled().isEmpty(type)) count++;
        }
        LOGGER.warn("[FARLANDS-DEBUG] renderSectionLayer {}  nonEmpty={}", type, count);
    }
}
