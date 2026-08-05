package com.inf.farlands.mixin.worldOverflowFix;

import com.inf.farlands.InfFarlands;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * C2a 诊断（#22 追踪）：服务端方块确认的预测检查。
 *
 * updateKnownServerState 返回 true = 客户端有该 pos 的预测记录（预测吞掉，
 * 不 setBlock，等 ack 后 syncBlockState 纠正）；false = 无预测，走
 * super.setBlock 应用。区分"预测吞掉"vs"正常应用"是 #22 候选之一。
 * 全量打印（低频：每个服务端方块确认包一次）。
 */
@Mixin(BlockStatePredictionHandler.class)
public class BlockStatePredictionHandlerMixin {

    @Inject(method = "updateKnownServerState(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z", at = @At("RETURN"))
    private void diagUpdateKnownServerState(BlockPos pos, BlockState state,
            CallbackInfoReturnable<Boolean> cir) {
        InfFarlands.LOGGER.info("C2a pos={},{},{} predicted={}",
                pos.getX(), pos.getY(), pos.getZ(), cir.getReturnValue());
    }
}
