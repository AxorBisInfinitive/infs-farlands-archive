package com.inf.farlands.mixin;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OreFeature.class)
public class OreFeatureMixin {

    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void skipInFarlands(
        FeaturePlaceContext<OreConfiguration> context,
        CallbackInfoReturnable<Boolean> cir
    ) {
        if (context.level() instanceof WorldGenRegion reg) {
            if (
                Math.abs((long) reg.getCenter().x) > 33_554_432 ||
                Math.abs((long) reg.getCenter().z) > 33_554_432
            ) {
                cir.setReturnValue(false);
            }
        }
    }
}
