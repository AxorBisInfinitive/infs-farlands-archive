package com.inf.farlands.mixin.threeInt;

import net.minecraft.core.SectionPos;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerPlayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.inf.farlands.HashUtil;

@Mixin(DistanceManager.class)
public class DistanceManagerMixin {

    @Inject(method = "addPlayer(Lnet/minecraft/core/SectionPos;Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("HEAD"))
    private void onAddPlayer(SectionPos sectionPos, ServerPlayer player, CallbackInfo ci) {
        HashUtil.updateChunkYRange(sectionPos.chunk().toLong(), sectionPos.y());
    }
}
