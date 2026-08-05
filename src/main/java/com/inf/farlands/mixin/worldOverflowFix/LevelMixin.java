package com.inf.farlands.mixin.worldOverflowFix;

import com.inf.farlands.Config;
import com.inf.farlands.InfFarlands;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
// import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public class LevelMixin {

    // @Overwrite
    // private static boolean isInWorldBoundsHorizontal(BlockPos pos) {
    //     return (pos.getX() > ~Config.borderAbsoluteMax &&
    //             pos.getZ() > ~Config.borderAbsoluteMax &&
    //             pos.getX() < Config.borderAbsoluteMax &&
    //             pos.getZ() < Config.borderAbsoluteMax);
    // }

    @Inject(method = "isInSpawnableBounds", at = @At("HEAD"), cancellable = true)
    private static void onIsInSpawnableBounds(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(true);
    }

    @ModifyConstant(method = "getHeight", constant = @Constant(intValue = -30000000))
    private int expandMinHeightCheck(int original) {
        return ~Config.borderAbsoluteMax;
    }

    @ModifyConstant(method = "getHeight", constant = @Constant(intValue = 30000000))
    private int expandMaxHeightCheck(int original) {
        return Config.borderAbsoluteMax;
    }

    // C2b 诊断（#22 追踪）：setBlock 4 参 RETURN——所有 setBlock 路径汇聚点
    // （含 setServerVerifiedBlockState 的 super.setBlock，invokespecial 直调本方法）。
    // 精确描述符防 3 参重载误匹配（defaultRequire=1 下签名不匹配会报错）。
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("RETURN"))
    private void diagSetBlock(BlockPos pos, BlockState state, int flags, int recursionLeft,
            CallbackInfoReturnable<Boolean> cir) {
        if (Math.abs(pos.getX()) > 100_000_000 || Math.abs(pos.getZ()) > 100_000_000
                || Math.abs(pos.getY()) > 100_000_000) {
            InfFarlands.LOGGER.info("C2b pos={},{},{} result={}",
                    pos.getX(), pos.getY(), pos.getZ(), cir.getReturnValue());
        }
    }
}
