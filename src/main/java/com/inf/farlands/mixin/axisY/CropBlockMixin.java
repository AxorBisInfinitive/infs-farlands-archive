package com.inf.farlands.mixin.axisY;

import com.inf.farlands.InfFarlands;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 调试日志（2026-08-05 极端 Y 小麦不生长排查）：HEAD 打调用与关键值，
 * @Redirect setBlock 打返回值。验证完即删（连同 mixins.json 注册）。
 */
@Mixin(CropBlock.class)
public abstract class CropBlockMixin {

    @Inject(method = "randomTick", at = @At("HEAD"), require = 1)
    private void debugRandomTickHead(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        InfFarlands.LOGGER.info("[CROP-DEBUG] tick pos=({},{},{}) age={} bright={} loaded={}",
                pos.getX(), pos.getY(), pos.getZ(),
                ((CropBlock) (Object) this).getAge(state),
                level.getRawBrightness(pos, 0),
                level.isAreaLoaded(pos, 1));
    }

    @Redirect(method = "randomTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"), require = 1)
    private boolean debugSetBlock(Level level, BlockPos pos, BlockState state, int flags) {
        boolean result = level.setBlock(pos, state, flags);
        InfFarlands.LOGGER.info("[CROP-DEBUG] setBlock pos=({},{},{}) state={} result={}",
                pos.getX(), pos.getY(), pos.getZ(), state, result);
        return result;
    }
}
