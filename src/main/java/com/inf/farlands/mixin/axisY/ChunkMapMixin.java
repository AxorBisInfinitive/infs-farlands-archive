package com.inf.farlands.mixin.axisY;

import com.inf.farlands.WindowedChunk;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkMap.class)
public class ChunkMapMixin {

    // 34-section window centered on the player's section Y.
    // floorDiv (not truncating /) so negative Y centers correctly:
    //   -1 / 16 = 0 (wrong section), floorDiv(-1, 16) = -1 (right section).
    @Inject(method = "markChunkPendingToSend(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/chunk/LevelChunk;)V",
            at = @At("HEAD"))
    private static void onMarkChunkPendingToSend(ServerPlayer player, LevelChunk chunk, CallbackInfo ci) {
        int sectionY = Mth.floorDiv(player.getBlockY(), 16);
        ((WindowedChunk) chunk).moveWindowTo(sectionY);
    }
}
