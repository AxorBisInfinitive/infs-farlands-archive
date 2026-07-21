package com.inf.farlands.mixin;

import com.mojang.blaze3d.audio.Listener;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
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
 * cast inside {@code Channel.setSelfPosition}, and sets
 * {@code AL_SOURCE_RELATIVE = true} so OpenAL interprets the result as
 * a listener-relative offset.
 */
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {

    @Shadow
    private Listener listener;

    @Unique
    private boolean playSoundWasRelative;

    @Unique
    private boolean tickSoundWasRelative;

    @Unique
    private Vec3 makeRelative(Vec3 absolute) {
        return absolute.subtract(this.listener.getTransform().position());
    }

    // ---- play() ----

    @ModifyVariable(
        method = "play",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/blaze3d/audio/Listener;getGain()F"
        ),
        ordinal = 0
    )
    private boolean capturePlayFlag(boolean flag) {
        this.playSoundWasRelative = flag;
        return true;
    }

    @ModifyVariable(
        method = "play",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/blaze3d/audio/Listener;getGain()F"
        )
    )
    private Vec3 makePlayRelative(Vec3 original) {
        if (this.playSoundWasRelative) {
            return original;
        }
        return makeRelative(original);
    }

    // ---- tickNonPaused() ----

    @ModifyVariable(
        method = "tickNonPaused",
        at = @At(
            value = "INVOKE",
            target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;",
            ordinal = 0
        ),
        ordinal = 0
    )
    private TickableSoundInstance captureTickFlag(TickableSoundInstance tsi) {
        this.tickSoundWasRelative = tsi.isRelative();
        return tsi;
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
        if (this.tickSoundWasRelative) {
            return original;
        }
        return makeRelative(original);
    }
}
