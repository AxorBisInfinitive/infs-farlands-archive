package com.inf.farlands.mixin.worldBorder;

import com.inf.farlands.InfFarlands;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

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

    // 方法：
    // public void absMoveTo(double x, double y, double z) {
    //     double d0 = Mth.clamp(x, -3.0E7, 3.0E7);
    //     double d1 = Mth.clamp(z, -3.0E7, 3.0E7);
    //     this.xo = d0;
    //     this.yo = y;
    //     this.zo = d1;
    //     this.setPos(d0, y, d1);
    // }

    @Overwrite
    public void absMoveTo(double x, double y, double z) {
        this.xo = x;
        this.yo = y;
        this.zo = z;
        this.setPos(x, y, z);
    }

    // 方法：
    // this.setPosRaw(
    //   Mth.clamp(listtag.getDouble(0),-3.0000512E7,3.0000512E7),
    //   Mth.clamp(listtag.getDouble(1),-2.0E7,2.0E7),
    //   Mth.clamp(listtag.getDouble(2),-3.0000512E7,3.0000512E7));


    @Redirect(method = "load", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(DDD)D", ordinal = 0))
    private double skipXClampOnLoad(double value, double min, double max) {
        return value;
    }

    @Redirect(method = "load", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(DDD)D", ordinal = 1))
    private double skipYClampOnLoad(double value, double min, double max) {
        return value;
    }

    @Redirect(method = "load", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(DDD)D", ordinal = 2))
    private double skipZClampOnLoad(double value, double min, double max) {
        return value;
    }

    // CB 诊断（冻结追踪）：checkInsideBlocks 入口 aabb 快照（仅极端坐标）。
    // 冻结时 CPU 100% 在 L1036 循环内——入口日志在循环之前，冻结时刻已打出。
    @Inject(method = "checkInsideBlocks()V", at = @At("HEAD"))
    private void diagCheckInsideBlocks(CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        AABB aabb = self.getBoundingBox();
        if (Math.abs(aabb.minX) > 100_000_000.0 || Math.abs(aabb.maxX) > 100_000_000.0
                || Math.abs(aabb.minY) > 100_000_000.0 || Math.abs(aabb.maxY) > 100_000_000.0
                || Math.abs(aabb.minZ) > 100_000_000.0 || Math.abs(aabb.maxZ) > 100_000_000.0) {
            InfFarlands.LOGGER.info("CB pos={},{},{} aabb=[{},{},{},{},{},{}]",
                    self.getX(), self.getY(), self.getZ(),
                    aabb.minX, aabb.minY, aabb.minZ, aabb.maxX, aabb.maxY, aabb.maxZ);
        }
    }
}
