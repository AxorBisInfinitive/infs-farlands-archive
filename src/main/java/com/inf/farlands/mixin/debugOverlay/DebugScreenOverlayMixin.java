package com.inf.farlands.mixin.debugOverlay;

import com.inf.farlands.InfFarlands;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * 诊断（F3L）：F3 面板读数源头记录——与面板同源（getCameraEntity().blockPosition()）
 * 的 blockpos + sky/block 值（限频 500ms）。零采样竞争——看 F3 即落日志。
 * 客户端类（服务端不加载 DebugScreenOverlay，mixin 不应用）。
 */
@Mixin(DebugScreenOverlay.class)
public abstract class DebugScreenOverlayMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Unique
    private static volatile long lastF3Log = 0;

    @Inject(method = "getGameInformation", at = @At("RETURN"))
    private void diagF3(CallbackInfoReturnable<List<String>> cir) {
        long now = System.currentTimeMillis();
        long last = lastF3Log;
        if (now - last < 500) {
            return;
        }
        lastF3Log = now;
        try {
            if (this.minecraft.level == null || this.minecraft.getCameraEntity() == null) {
                return;
            }
            BlockPos blockpos = this.minecraft.getCameraEntity().blockPosition();
            int sky = this.minecraft.level.getBrightness(LightLayer.SKY, blockpos);
            int block = this.minecraft.level.getBrightness(LightLayer.BLOCK, blockpos);
            int skyDirect = this.minecraft.level.getLightEngine()
                    .getLayerListener(LightLayer.SKY).getLightValue(blockpos);
            InfFarlands.LOGGER.info("F3L pos={},{},{} sky={} block={} skyDirect={}",
                    blockpos.getX(), blockpos.getY(), blockpos.getZ(), sky, block, skyDirect);
        } catch (Exception e) {
            InfFarlands.LOGGER.error("F3L err", e);
        }
    }
}
