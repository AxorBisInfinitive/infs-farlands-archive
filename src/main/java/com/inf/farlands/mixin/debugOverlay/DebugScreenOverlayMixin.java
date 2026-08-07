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

    @Unique
    private static volatile long lastEnterCountProbe = 0;

    @Unique
    private static volatile long lastLeEnter = 0;

    @Unique
    private static volatile long lastLeProbe = 0;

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
            com.inf.farlands.LightDiag.probeX = blockpos.getX();
            com.inf.farlands.LightDiag.probeY = blockpos.getY();
            com.inf.farlands.LightDiag.probeZ = blockpos.getZ();
            int sky = this.minecraft.level.getBrightness(LightLayer.SKY, blockpos);
            int block = this.minecraft.level.getBrightness(LightLayer.BLOCK, blockpos);
            int skyDirect = this.minecraft.level.getLightEngine()
                    .getLayerListener(LightLayer.SKY).getLightValue(blockpos);
            // visible 纯层 vs queued 优先层（反射两跳：skyEngine.storage.getDataLayer）
            int vis = -1;
            int queued = -1;
            int storageDirect = -1;
            int glvBool = -1;
            String listenerClass = "?";
            String storageClass = "?";
            try {
                net.minecraft.world.level.lighting.LevelLightEngine le = this.minecraft.level.getLightEngine();
                Object skyEngine = le.getLayerListener(LightLayer.SKY);
                java.lang.reflect.Field fStorage = net.minecraft.world.level.lighting.LightEngine.class
                        .getDeclaredField("storage");
                fStorage.setAccessible(true);
                Object storage = fStorage.get(skyEngine);
                listenerClass = skyEngine.getClass().getName();
                storageClass = storage.getClass().getName();
                java.lang.reflect.Method mGetDL = net.minecraft.world.level.lighting.LayerLightSectionStorage.class
                        .getDeclaredMethod("getDataLayer", long.class, boolean.class);
                mGetDL.setAccessible(true);
                net.minecraft.core.SectionPos sec = net.minecraft.core.SectionPos.of(blockpos);
                net.minecraft.world.level.chunk.DataLayer v = (net.minecraft.world.level.chunk.DataLayer) mGetDL
                        .invoke(storage, sec.asLong(), false);
                if (v != null) {
                    vis = v.get(blockpos.getX() & 15, blockpos.getY() & 15, blockpos.getZ() & 15) & 0xFF;
                }
                net.minecraft.world.level.chunk.DataLayer q = le.getLayerListener(LightLayer.SKY)
                        .getDataLayerData(sec);
                if (q != null) {
                    queued = q.get(blockpos.getX() & 15, blockpos.getY() & 15, blockpos.getZ() & 15) & 0xFF;
                }
                // storageDirect：反射 L22 链（storage.getLightValue(long)）——必进覆写
                java.lang.reflect.Method mGlv = net.minecraft.world.level.lighting.LayerLightSectionStorage.class
                        .getDeclaredMethod("getLightValue", long.class);
                mGlv.setAccessible(true);
                storageDirect = (int) mGlv.invoke(storage, blockpos.asLong());
                // glvBool：反射双参链（SkyLightSectionStorage.getLightValue(long,boolean)）——若覆写应用必进
                java.lang.reflect.Method mGlvBool = net.minecraft.world.level.lighting.SkyLightSectionStorage.class
                        .getDeclaredMethod("getLightValue", long.class, boolean.class);
                mGlvBool.setAccessible(true);
                glvBool = (int) mGlvBool.invoke(storage, blockpos.asLong(), false);
            } catch (Exception e) {
                InfFarlands.LOGGER.error("F3L reflect err", e);
            }
            long ecp = com.inf.farlands.LightDiag.enterCountProbe;
            long lee = com.inf.farlands.LightDiag.leEnterCount;
            long lep = com.inf.farlands.LightDiag.leProbeCount;
            long dEcp = ecp - lastEnterCountProbe;
            long dLee = lee - lastLeEnter;
            long dLep = lep - lastLeProbe;
            lastEnterCountProbe = ecp;
            lastLeEnter = lee;
            lastLeProbe = lep;
            InfFarlands.LOGGER.info("F3L pos={},{},{} sky={} block={} skyDirect={} storageDirect={} glvBool={} vis={} queued={} listener={} storage={} enter={} leIn={} leProbe={}",
                    blockpos.getX(), blockpos.getY(), blockpos.getZ(), sky, block, skyDirect, storageDirect, glvBool,
                    vis, queued, listenerClass, storageClass, dEcp, dLee, dLep);
        } catch (Exception e) {
            InfFarlands.LOGGER.error("F3L err", e);
        }
    }
}
