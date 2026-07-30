package com.inf.farlands.mixin.render;

import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fix: when async section compile fails because neighbor chunks aren't
 * loaded yet (hasAllNeighbors returns false), re-mark the section as dirty
 * so compileSections retries next frame. Without this, the cancel() call
 * clears dirty and the section stays EMPTY forever after a large-Y
 * teleport.
 *
 * <p>The inject point is after cancel() in doTask's hasAllNeighbors failure
 * branch. This is the only cancel() call site in doTask—the isCancelled
 * check at the top returns directly without invoking cancel.
 */
@Mixin(targets = "net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection$RebuildTask")
public abstract class RebuildTaskMixin {

    @Shadow
    @Final
    private SectionRenderDispatcher.RenderSection this$0;

    @Inject(method = "doTask",
            at = @At(value = "INVOKE",
                     target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection$RebuildTask;cancel()V",
                     shift = At.Shift.AFTER))
    private void retryOnNeighborFail(SectionBufferBuilderPack pack, CallbackInfoReturnable<?> cir) {
        this$0.setDirty(true);
    }
}
