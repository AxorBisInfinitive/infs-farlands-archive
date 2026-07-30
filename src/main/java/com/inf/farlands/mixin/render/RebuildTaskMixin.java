package com.inf.farlands.mixin.render;

import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Fix: when async section compile is cancelled (hasAllNeighbors fails,
 * external cancelTasks, etc.), set dirty=true so compileSections retries
 * next frame instead of leaving the section permanently EMPTY.
 *
 * <p>cancel() calls RenderSection.setDirty(false) which prevents retry.
 * We redirect this to setDirty(true). In the normal cancelTasks()→
 * new-task flow, setNotDirty() in the new cycle restores dirty=false.
 */
@Mixin(targets = "net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection$RebuildTask")
public abstract class RebuildTaskMixin {

    @Redirect(method = "cancel",
            at = @At(value = "INVOKE",
                     target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;setDirty(Z)V"))
    private void keepDirtyOnCancel(SectionRenderDispatcher.RenderSection section, boolean dirty) {
        section.setDirty(true);
    }
}
