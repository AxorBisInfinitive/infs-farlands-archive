package com.inf.farlands.mixin.render;

import com.inf.farlands.InfFarlands;
import net.minecraft.client.renderer.LevelRenderer;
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
    private static void diagGetLightColorHead(BlockAndTintGetter level, BlockPos pos, CallbackInfo ci) {
        diagGetLightColorStart = System.nanoTime();
    }

    @Inject(method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I", at = @At("RETURN"))
    private static void diagGetLightColorReturn(BlockAndTintGetter level, BlockPos pos,
            CallbackInfoReturnable<Integer> cir) {
        long t = System.nanoTime() - diagGetLightColorStart;
        if (t > 100_000_000L) {
            InfFarlands.LOGGER.info("T3 getLightColor x={} y={} z={} t={}ms",
                    pos.getX(), pos.getY(), pos.getZ(), t / 1_000_000L);
        }
    }
}
