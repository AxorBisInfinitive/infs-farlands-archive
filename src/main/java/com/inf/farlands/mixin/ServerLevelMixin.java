package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public class ServerLevelMixin {

    @Unique
    private static final Logger LOGGER = LogUtils.getLogger();

    @Unique
    private int diagCount;

    @Inject(
        method = "playSeededSound(Lnet/minecraft/world/entity/player/Player;DDDLnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V",
        at = @At("HEAD")
    )
    private void diagPlaySeededSound(
        Player player, double x, double y, double z,
        Holder<SoundEvent> sound, SoundSource category,
        float volume, float pitch, long seed, CallbackInfo ci
    ) {
        if (++this.diagCount % 20 == 1) {
            LOGGER.info("[FarLands] ServerLevel.playSeededSound #{}, x={}, z={}, src={}",
                this.diagCount, (long)x, (long)z, category);
        }
    }
}
