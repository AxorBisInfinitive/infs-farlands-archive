package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Queue;

@Mixin(SectionOcclusionGraph.class)
public abstract class SectionOcclusionGraphMixin {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int LOG_Y_MIN = 128;
    private static final int LOG_Y_MAX = 207;
    private static final int FRUSTUM_LOG_INTERVAL = 200;

    @Shadow
    @Nullable
    private ViewArea viewArea;

    private int frustumLogCounter;

    @SuppressWarnings("rawtypes")
    @Inject(method = "initializeQueueForFullUpdate", at = @At("HEAD"))
    private void onInitQueue(Camera camera, Queue queue, CallbackInfo ci) {
        if (this.viewArea == null) return;
        BlockPos bp = camera.getBlockPosition();
        LOGGER.warn("[FARLANDS-DEBUG] SectionOcclusionGraph fullUpdate start  camBlock=({},{},{})  viewDist={}",
            bp.getX(), bp.getY(), bp.getZ(), this.viewArea.getViewDistance());
    }

    @Inject(method = "getRelativeFrom", at = @At("RETURN"))
    private void onGetRelativeFrom(BlockPos pos, SectionRenderDispatcher.RenderSection section,
                                    Direction direction,
                                    CallbackInfoReturnable<SectionRenderDispatcher.RenderSection> cir) {
        if (cir.getReturnValue() != null) return;
        if (this.viewArea == null) return;
        BlockPos neighbor = section.getRelativeOrigin(direction);
        int neighborY = neighbor.getY();
        if (neighborY < LOG_Y_MIN || neighborY > LOG_Y_MAX) return;
        BlockPos sectionOrigin = section.getOrigin();
        int viewDist = this.viewArea.getViewDistance();
        LOGGER.warn("[FARLANDS-DEBUG] getRelativeFrom -> null  camY={}  curOrigin=({},{},{})  dir={}  neighborOriginY={}  viewDist={}",
            pos.getY(), sectionOrigin.getX(), sectionOrigin.getY(), sectionOrigin.getZ(),
            direction, neighborY, viewDist);
    }

    @Inject(method = "addSectionsInFrustum", at = @At("RETURN"))
    private void afterAddSectionsInFrustum(Frustum frustum, List<SectionRenderDispatcher.RenderSection> sections, CallbackInfo ci) {
        if (++this.frustumLogCounter % FRUSTUM_LOG_INTERVAL != 0) return;
        int count = 0;
        int total = sections.size();
        for (SectionRenderDispatcher.RenderSection s : sections) {
            int originY = s.getOrigin().getY();
            if (originY >= LOG_Y_MIN && originY <= LOG_Y_MAX) count++;
        }
        LOGGER.warn("[FARLANDS-DEBUG] addSectionsInFrustum  total={}  inY[{},{}]={}",
            total, LOG_Y_MIN, LOG_Y_MAX, count);
    }
}
