package com.inf.farlands.mixin.light;

import com.inf.farlands.light.FarLandsLightEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 将 ClientChunkCache 构造中的 {@code new LevelLightEngine}
 * 替换为 {@link FarLandsLightEngine}。ClientChunkCache 仅客户端使用，
 * 本 mixin 在专用服务器上静默跳过。
 *
 * <p>{@code onLightUpdate} 是 LightChunkGetter 的 default 方法：客户端本地传播
 * LevelRenderer 每帧 runLightUpdates 后的 affected-section 通知 → 标记渲染
 * 重编译——修复"光照数据已更新但视觉不刷新"的跨 section/chunk 人工光视觉暗
 * 问题。服务端走 ServerChunkCache.onLightUpdate，即 vanilla 路径。
 */
@Mixin(ClientChunkCache.class)
public class ClientChunkCacheLightEngineMixin {

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "net/minecraft/world/level/lighting/LevelLightEngine"))
    private LevelLightEngine redirectNewLightEngine(LightChunkGetter chunkSource, boolean blockLight, boolean skyLight) {
        return new FarLandsLightEngine(chunkSource, skyLight);
    }

    @Overwrite
    public void onLightUpdate(LightLayer layer, SectionPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.levelRenderer != null) {
            mc.levelRenderer.setSectionDirty(pos.x(), pos.y(), pos.z());
        }
    }
}
