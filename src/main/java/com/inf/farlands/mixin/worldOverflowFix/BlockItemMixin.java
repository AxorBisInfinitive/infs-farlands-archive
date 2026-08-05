package com.inf.farlands.mixin.worldOverflowFix;

import com.inf.farlands.InfFarlands;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * WS2 诊断日志（临时）：place 链各 FAIL 点（canPlace / getPlacementState / placeBlock），
 * 定位 runServer 极端坐标右键放置失败。定位后删除。
 */
@Mixin(BlockItem.class)
public class BlockItemMixin {

    @Shadow
    protected BlockState getPlacementState(BlockPlaceContext context) {
        return null;
    }

    @Shadow
    protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
        return false;
    }

    @Redirect(method = "place",
              at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/context/BlockPlaceContext;canPlace()Z"))
    private boolean ws2S3CanPlace(BlockPlaceContext context) {
        boolean r = context.canPlace();
        BlockState st = context.getLevel().getBlockState(context.getClickedPos());
        InfFarlands.LOGGER.info("WS2-S3 canPlace={} replaceClicked={} clickedState={}",
                r, context.replacingClickedOnBlock(), st);
        return r;
    }

    @Redirect(method = "place",
              at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/BlockItem;getPlacementState(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState ws2S3PlacementState(BlockItem instance, BlockPlaceContext context) {
        BlockState s = this.getPlacementState(context);
        InfFarlands.LOGGER.info("WS2-S3 placementState={}", s);
        return s;
    }

    @Redirect(method = "place",
              at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/BlockItem;placeBlock(Lnet/minecraft/world/item/context/BlockPlaceContext;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean ws2S3PlaceBlock(BlockItem instance, BlockPlaceContext context, BlockState state) {
        boolean r = this.placeBlock(context, state);
        InfFarlands.LOGGER.info("WS2-S3 placeBlock={}", r);
        return r;
    }

    @Inject(method = "place", at = @At("RETURN"))
    private void ws2S3Ret(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
        InfFarlands.LOGGER.info("WS2-S3 place={}", cir.getReturnValue());
    }
}
