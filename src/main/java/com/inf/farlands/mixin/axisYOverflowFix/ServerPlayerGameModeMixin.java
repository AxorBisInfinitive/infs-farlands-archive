package com.inf.farlands.mixin.axisYOverflowFix;

import com.inf.farlands.InfFarlands;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * WS2 诊断日志（临时）：useItemOn 入口/返回，定位 runServer 极端坐标右键放置失败
 * （事件链 vs place 链的分界）。定位后删除。
 */
@Mixin(net.minecraft.server.level.ServerPlayerGameMode.class)
public class ServerPlayerGameModeMixin {

    @Shadow
    private GameType gameModeForPlayer;

    @Inject(method = "useItemOn", at = @At("HEAD"))
    private void ws2S2Head(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
            BlockHitResult hitResult, CallbackInfo ci) {
        InfFarlands.LOGGER.info("WS2-S2 head gameType={} pos={} item={}",
                gameModeForPlayer, hitResult.getBlockPos(), stack.getItem());
    }

    @Inject(method = "useItemOn", at = @At("RETURN"))
    private void ws2S2Ret(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
            BlockHitResult hitResult, CallbackInfoReturnable<InteractionResult> cir) {
        InfFarlands.LOGGER.info("WS2-S2 ret={}", cir.getReturnValue());
    }
}
