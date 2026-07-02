package com.inf.farlands.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityMixin {

    @Shadow
    public double xo;

    @Shadow
    public double yo;

    @Shadow
    public double zo;

    @Shadow
    public abstract void setPos(double x, double y, double z);

    @Inject(method = "checkInsideBlocks", at = @At("HEAD"), cancellable = true)
    private void skipCheckInsideBlocksInFarlands(CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        if (
            Math.abs(self.getX()) > 536_870_912 ||
            Math.abs(self.getZ()) > 536_870_912
        ) {
            ci.cancel();
        }
    }

    @Overwrite
    public void absMoveTo(double x, double y, double z) {
        this.xo = x;
        this.yo = y;
        this.zo = z;
        this.setPos(x, y, z);
    }
}
