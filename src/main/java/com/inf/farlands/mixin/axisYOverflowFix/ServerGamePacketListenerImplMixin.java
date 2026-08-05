package com.inf.farlands.mixin.axisYOverflowFix;

import com.inf.farlands.Config;
import com.inf.farlands.InfFarlands;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.Vec3;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public class ServerGamePacketListenerImplMixin {

    @Shadow
    private Vec3 awaitingPositionFromClient;

    @ModifyArg(method = "handlePlayerAction",
            at = @At(value = "INVOKE",
                     target = "Lnet/minecraft/server/level/ServerPlayerGameMode;handleBlockBreakAction(Lnet/minecraft/core/BlockPos;Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket$Action;Lnet/minecraft/core/Direction;II)V"),
            index = 3)
    private int fixBreakMaxBuildHeight(int maxBuildHeight) {
        return Math.max(maxBuildHeight, Config.worldGenMaxY);
    }

    @Redirect(method = "handleUseItemOn",
            at = @At(value = "INVOKE",
                     target = "Lnet/minecraft/world/level/Level;getMaxBuildHeight()I"))
    private int fixPlaceMaxBuildHeight(Level level) {
        return Config.worldGenMaxY;
    }

    // ---------------- WS2 诊断日志（临时，定位 runServer 极端坐标右键放置失败） ----------------

    @Inject(method = "handleUseItemOn", at = @At("HEAD"))
    private void ws2S1a(ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        InfFarlands.LOGGER.info("WS2-S1a await={} pos={}", awaitingPositionFromClient != null, packet.getHitResult().getBlockPos());
    }

    @Redirect(method = "handleUseItemOn",
              at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;mayInteract(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean ws2S1b(ServerLevel level, Player player, BlockPos pos) {
        boolean r = level.mayInteract(player, pos);
        WorldBorder wb = level.getWorldBorder();
        InfFarlands.LOGGER.info("WS2-S1b mayInteract={} inBounds={} minX={} maxX={} minZ={} maxZ={} size={} centerX={} centerZ={}",
                r, wb.isWithinBounds(pos), wb.getMinX(), wb.getMaxX(), wb.getMinZ(), wb.getMaxZ(),
                wb.getSize(), wb.getCenterX(), wb.getCenterZ());
        return r;
    }
}
