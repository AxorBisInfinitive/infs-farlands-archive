package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelLightEngine.class)
public class LightEngineDiagMixin {

    private static final Logger LOG = LogUtils.getLogger();

    @Inject(method = "lightOnInSection", at = @At("RETURN"))
    private void logLightCheck(long packed, CallbackInfoReturnable<Boolean> cir) {
        int sx = SectionPos.x(packed);
        if (sx < -1000 || sx > 1000000) {
            LOG.info("[FarLands] lightOnInSection({},{},{}) -> {}",
                sx, SectionPos.y(packed), SectionPos.z(packed), cir.getReturnValue());
        }
    }
}
