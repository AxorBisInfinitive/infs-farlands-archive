package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerList.class)
public class PlayerListMixin {

    @Unique
    private static final Logger LOGGER = LogUtils.getLogger();

    @Unique
    private int diagCount;

    @Inject(
        method = "broadcast(Lnet/minecraft/world/entity/player/Player;DDDLnet/minecraft/resources/ResourceKey;Lnet/minecraft/network/protocol/Packet;)V",
        at = @At("HEAD")
    )
    private void diagBroadcast(
        Player except, double x, double y, double z,
        double radius, ResourceKey<Level> dimension, Packet<?> packet, CallbackInfo ci
    ) {
        if (++this.diagCount % 20 == 1) {
            String pktName = packet.getClass().getSimpleName();
            LOGGER.info("[FarLands] PlayerList.broadcast #{}, x={}, z={}, radius={}, pkt={}",
                this.diagCount, (long)x, (long)z, (long)radius, pktName);
        }
    }
}
