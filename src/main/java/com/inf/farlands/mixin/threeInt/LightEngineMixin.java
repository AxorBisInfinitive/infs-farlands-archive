package com.inf.farlands.mixin.threeInt;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.lighting.LightEngine;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightEngine.class)
public abstract class LightEngineMixin {

    @Inject(method = "updateSectionStatus", at = @At("HEAD"))
    private void refreshSectionLastAccess(SectionPos pos, boolean isQueueEmpty, CallbackInfo ci) {
        // 在方法开头刷新 TTL
        SectionPos.x(pos.asLong());
    }
}
