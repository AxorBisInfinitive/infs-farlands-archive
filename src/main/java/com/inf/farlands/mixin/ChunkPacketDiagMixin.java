package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ChunkPacketDiagMixin {

    private static final Logger LOG = LogUtils.getLogger();

    @Inject(method = "handleLevelChunkWithLight", at = @At("HEAD"))
    private void logChunkRx(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {
        int cx = packet.getX();
        int cz = packet.getZ();
        if (cx < -1000 || cx > 1000000) {
            LOG.info("[FarLands] RX chunk ({},{})", cx, cz);
        }
    }
}
