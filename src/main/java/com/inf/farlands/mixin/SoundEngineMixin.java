package com.inf.farlands.mixin;

import com.mojang.blaze3d.audio.Listener;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Makes sound source positions listener-relative before they reach OpenAL.
 * <p>
 * Without this, OpenAL receives absolute world coordinates as float values.
 * Beyond ~268M, float's 23-bit mantissa cannot distinguish adjacent sound
 * sources (spacing ≥32 blocks), causing all audio to go silent.
 * <p>
 * The fix subtracts the listener position <i>before</i> the double→float
 * cast inside {@code Channel.setSelfPosition}, keeping the offset within
 * the audible range where float precision is adequate.
 */
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {

    @Shadow
    private Listener listener;

    @Unique
    private Vec3 makeRelative(Vec3 absolute) {
        return absolute.subtract(this.listener.getTransform().position());
    }

    @ModifyVariable(
        method = "play",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/blaze3d/audio/Listener;getGain()F"
        )
    )
    private Vec3 makePlayRelative(Vec3 original) {
        return makeRelative(original);
    }

    @ModifyVariable(
        method = "tickNonPaused",
        at = @At(
            value = "INVOKE",
            target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;",
            ordinal = 0
        )
    )
    private Vec3 makeTickRelative(Vec3 original) {
        return makeRelative(original);
    }
}
