package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {

    @Unique
    private static final Logger LOGGER = LogUtils.getLogger();

    @Unique
    private int soundEntityCount;

    @Inject(method = "handleBlockUpdate", at = @At("HEAD"), cancellable = true)
    private void filterBlockUpdate(ClientboundBlockUpdatePacket packet, CallbackInfo ci) {
        BlockPos pos = packet.getPos();
        int x = pos.getX();
        int z = pos.getZ();
        if (x >= Integer.MAX_VALUE - 1 || x <= Integer.MIN_VALUE + 1 ||
            z >= Integer.MAX_VALUE - 1 || z <= Integer.MIN_VALUE + 1) {
            ci.cancel();
        }
    }

    @Inject(method = "handleSoundEntityEvent", at = @At("HEAD"))
    private void diagSoundEntityEvent(ClientboundSoundEntityPacket packet, CallbackInfo ci) {
        if (++this.soundEntityCount % 20 == 1) {
            LOGGER.info("[FarLands] handleSoundEntityEvent #{}, entityId={}, source={}",
                this.soundEntityCount, packet.getId(), packet.getSource());
        }
    }
}
