package com.inf.farlands.mixin.server;

import com.inf.farlands.InfFarlands;

import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.LightLayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 诊断（OLU）：ServerChunkCache.onLightUpdate——光照更新是否到达 chunk 源。
 * filter 链 F2：swapSectionMap → chunkSource.onLightUpdate（本点）
 * → mainThreadProcessor.execute → getVisibleChunkIfPresent → sectionLightChanged。
 */
@Mixin(ServerChunkCache.class)
public class ServerChunkCacheMixin {

    @Inject(method = "onLightUpdate", at = @At("HEAD"))
    private void diagOnLightUpdate(LightLayer type, SectionPos pos, CallbackInfo ci) {
        InfFarlands.LOGGER.info("OLU layer={} secX={} secY={} secZ={}",
                type.name(), pos.x(), pos.y(), pos.z());
    }
}
