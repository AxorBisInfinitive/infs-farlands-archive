package com.inf.farlands.mixin;

import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes float precision loss in the entity-to-sound position chain.
 * <p>
 * {@code EntityBoundSoundInstance} stores position as
 * {@code (double)((float)entity.getX())}, which loses mantissa bits
 * at coordinates above ~16M.  This replaces the degraded values with
 * the raw {@code double} from the entity, both in the constructor
 * and in {@code tick()}.
 */
@Mixin(EntityBoundSoundInstance.class)
public abstract class EntityBoundSoundInstanceMixin {

    @Shadow
    private Entity entity;

    @Shadow
    double x;

    @Shadow
    double y;

    @Shadow
    double z;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void fixPrecision(CallbackInfo ci) {
        this.x = this.entity.getX();
        this.y = this.entity.getY();
        this.z = this.entity.getZ();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void fixPrecisionTick(CallbackInfo ci) {
        if (!this.entity.isRemoved()) {
            this.x = this.entity.getX();
            this.y = this.entity.getY();
            this.z = this.entity.getZ();
        }
    }
}
