package com.inf.farlands.mixin.axisY;

import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ThreadedLevelLightEngine.class)
public class ThreadedLevelLightEngineMixin {

    @Redirect(
        method = "initializeLight",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getSectionsCount()I")
    )
    private int redirectGetSectionsCount(net.minecraft.world.level.chunk.ChunkAccess chunk) {
        return chunk.getSections().length;
    }
}
