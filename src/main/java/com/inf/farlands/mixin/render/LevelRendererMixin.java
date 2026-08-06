package com.inf.farlands.mixin.render;

import com.inf.farlands.InfFarlands;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * T3 诊断（冻结追踪）：getLightColor 耗时（超 100ms 才打）。
 *
 * renderSnowAndRain 441 次迭代中 getLightColor 链
 * （getBrightness → 光照引擎 getLightValue）的慢路径定位。
 * 注入 2 参重载（L3624，renderSnowAndRain L341/L384 的直接调用目标）；
 * 方法为 static → handler 与字段必须 static。精确描述符防 3 参重载误匹配。
 */
@Mixin(LevelRenderer.class)
public class LevelRendererMixin {

    @Unique
    private static long diagGetLightColorStart;

    @Inject(method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I", at = @At("HEAD"))
    private static void diagGetLightColorHead(BlockAndTintGetter level, BlockPos pos,
            CallbackInfoReturnable<Integer> cir) {
        diagGetLightColorStart = System.nanoTime();
    }

    @Inject(method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I", at = @At("RETURN"))
    private static void diagGetLightColorReturn(BlockAndTintGetter level, BlockPos pos,
            CallbackInfoReturnable<Integer> cir) {
        long t = System.nanoTime() - diagGetLightColorStart;
        if (t > 5_000_000L) {
            InfFarlands.LOGGER.info("T3 getLightColor x={} y={} z={} t={}ms",
                    pos.getX(), pos.getY(), pos.getZ(), t / 1_000_000L);
        }
    }

    // T4 诊断（冻结追踪）：renderSnowAndRain 整体耗时（超 500ms 才打）——
    // 确认每帧 441 次迭代的累积耗时；配合 T1/T2/T3 细分定位慢调用。
    // HEAD 限频打印相机坐标：死循环时 RETURN 永不执行，HEAD 是唯一出口。
    @Unique
    private long diagSnowRainStart;

    @Unique
    private static long lastSnowRainHeadLog = 0;

    @Inject(method = "renderSnowAndRain(Lnet/minecraft/client/renderer/LightTexture;FDDD)V", at = @At("HEAD"))
    private void diagSnowRainHead(LightTexture lightTexture, float partialTick,
            double camX, double camY, double camZ, CallbackInfo ci) {
        this.diagSnowRainStart = System.nanoTime();
        long now = System.currentTimeMillis();
        long last = lastSnowRainHeadLog;
        if (now - last >= 5000) {
            lastSnowRainHeadLog = now;
            InfFarlands.LOGGER.info("T4H camX={} camY={} camZ={}", camX, camY, camZ);
        }
    }

    @Inject(method = "renderSnowAndRain(Lnet/minecraft/client/renderer/LightTexture;FDDD)V", at = @At("RETURN"))
    private void diagSnowRainReturn(LightTexture lightTexture, float partialTick,
            double camX, double camY, double camZ, CallbackInfo ci) {
        long t = System.nanoTime() - this.diagSnowRainStart;
        if (t > 500_000_000L) {
            InfFarlands.LOGGER.info("T4 renderSnowAndRain camX={} camY={} camZ={} t={}ms",
                    camX, camY, camZ, t / 1_000_000L);
        }
    }
}
