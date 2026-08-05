package com.inf.farlands.mixin.worldOverflowFix;

import com.inf.farlands.InfFarlands;
import net.minecraft.client.multiplayer.ClientChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VC 诊断（#22 追踪）：viewCenter 更新记录——center 包到达时刻与值。
 *
 * 拉正循环（ViewAreaMixin.repositionCamera）依赖 getChunk 的
 * inRange(viewCenter) 判定——viewCenter 与玩家位置不匹配时拉正全部
 * 跳过（窗口保持构造默认 [-4,-4]）。本点记录 viewCenter 何时更新、
 * 更新成什么值。全量打印（低频：center 包到达时）。
 */
@Mixin(ClientChunkCache.class)
public class ClientChunkCacheMixin {

    @Inject(method = "updateViewCenter(II)V", at = @At("RETURN"))
    private void diagViewCenter(int x, int z, CallbackInfo ci) {
        InfFarlands.LOGGER.info("VC x={} z={}", x, z);
    }
}
