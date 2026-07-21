package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ViewArea.class)
public abstract class ViewAreaMixin {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int LOG_Y_MIN = 128;
    private static final int LOG_Y_MAX = 207;

    @Shadow
    protected int sectionGridSizeY;

    @Shadow
    protected net.minecraft.world.level.Level level;

    @Inject(method = "getRenderSectionAt", at = @At("RETURN"))
    private void onGetRenderSectionAt(BlockPos pos, CallbackInfoReturnable<SectionRenderDispatcher.RenderSection> cir) {
        if (cir.getReturnValue() != null) return;
        int y = pos.getY();
        if (y < LOG_Y_MIN || y > LOG_Y_MAX) return;
        int sectionIdx = Mth.floorDiv(y - this.level.getMinBuildHeight(), 16);
        LOGGER.warn("[FARLANDS-DEBUG] ViewArea.getRenderSectionAt -> null  reqY={}  sectionIdx={}  gridSizeY={}",
            y, sectionIdx, this.sectionGridSizeY);
    }
}
