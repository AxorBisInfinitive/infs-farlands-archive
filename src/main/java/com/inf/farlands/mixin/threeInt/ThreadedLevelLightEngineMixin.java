package com.inf.farlands.mixin.threeInt;

import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ThreadedLevelLightEngine.class)
public class ThreadedLevelLightEngineMixin {

    @Redirect(
        method = "initializeLight",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;hasOnlyAir()Z")
    )
    private boolean redirectHasOnlyAir(LevelChunkSection section) {
        return section != null && section.hasOnlyAir();
    }
}
