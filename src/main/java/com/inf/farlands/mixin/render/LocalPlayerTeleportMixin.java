package com.inf.farlands.mixin.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public class LocalPlayerTeleportMixin {

    private double lastY = Double.NaN;

    @Inject(method = "tick", at = @At("HEAD"))
    private void detectYJump(CallbackInfo ci) {
        LocalPlayer self = (LocalPlayer)(Object)this;
        double y = self.getY();
        if (!Double.isNaN(this.lastY)) {
            double span = Math.abs(y - this.lastY);
            if (span > 256.0) {
                Minecraft.getInstance().levelRenderer.allChanged();
            }
        }
        this.lastY = y;
    }
}
