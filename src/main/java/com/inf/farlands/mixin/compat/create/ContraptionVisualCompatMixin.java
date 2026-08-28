package com.inf.farlands.mixin.compat.create;

import com.inf.farlands.InfFarlands;
import com.simibubi.create.content.contraptions.render.ClientContraption;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Create 6.0.10 版本绑定，升级即碎。诊断日志（CV-*）验证后删除。
 *
 * <p>setupStructure 只在 contraption 非 null 时被 ContraptionVisual 构造调用——
 * 若日志缺失 = visual 空建（contraption 时序）→ 无渲染。列车隐形判定用。
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.contraptions.render.ContraptionVisual")
public abstract class ContraptionVisualCompatMixin {

    @Inject(method = "setupStructure", at = @At("RETURN"))
    private void compatSetupStructure(ClientContraption clientContraption, CallbackInfo ci) {
        InfFarlands.LOGGER.info("CV-SETUP structureVersion={} renderedBE={}",
                clientContraption.structureVersion(),
                clientContraption.renderedBlockEntityView.size());
    }
}
