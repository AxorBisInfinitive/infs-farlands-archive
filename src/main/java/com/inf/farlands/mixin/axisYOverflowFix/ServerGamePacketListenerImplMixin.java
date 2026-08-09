package com.inf.farlands.mixin.axisYOverflowFix;

import com.inf.farlands.Config;
import com.inf.farlands.ExtremeLightHelper;
import com.inf.farlands.WindowedChunk;

import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public class ServerGamePacketListenerImplMixin {

    @Inject(method = "handleUseItemOn", at = @At("RETURN"))
    private void ensurePlacedSectionLight(
            net.minecraft.network.protocol.game.ServerboundUseItemOnPacket packet,
            CallbackInfo ci) {
        int sy = SectionPos.blockToSectionCoord(
                packet.getHitResult().getLocation().y);
        if (sy <= 20 && sy >= -5)
            return;
        ServerLevel level = ((ServerGamePacketListenerImpl) (Object) this).player.serverLevel();
        net.minecraft.core.BlockPos bpos = net.minecraft.core.BlockPos.containing(
                packet.getHitResult().getLocation());
        ChunkAccess ca = level.getChunkSource().getChunk(
                SectionPos.blockToSectionCoord(bpos.getX()),
                SectionPos.blockToSectionCoord(bpos.getZ()),
                ChunkStatus.FULL, false);
        if (ca instanceof LevelChunk lc) {
            ExtremeLightHelper.scheduleEnsure(level, lc, sy);
        }
    }

    @ModifyArg(method = "handlePlayerAction", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayerGameMode;handleBlockBreakAction(Lnet/minecraft/core/BlockPos;Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket$Action;Lnet/minecraft/core/Direction;II)V"), index = 3)
    private int fixBreakMaxBuildHeight(int maxBuildHeight) {
        return Math.max(maxBuildHeight, Config.worldGenMaxY);
    }

    @Redirect(method = "handleUseItemOn", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMaxBuildHeight()I"))
    private int fixPlaceMaxBuildHeight(Level level) {
        return Config.worldGenMaxY;
    }
}
