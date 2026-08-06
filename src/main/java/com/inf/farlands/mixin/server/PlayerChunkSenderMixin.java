package com.inf.farlands.mixin.server;

import com.inf.farlands.InfFarlands;
import com.inf.farlands.WindowSendState;
import com.inf.farlands.WindowedChunk;

import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 发送时刻的玩家窗口（取代 mark 时快照）。
 *
 * sendChunk 是 private static，每 chunk 调用一次（PlayerChunkSender
 * 按玩家独立持有队列）——HEAD 设置该玩家的窗口 minY，RETURN 清除。
 * extractChunkData 读 ThreadLocal 决定发送范围：多玩家各自窗口，
 * 且窗口 = 发送时刻的玩家 Y（比 mark 快照更实时）。
 */
@Mixin(PlayerChunkSender.class)
public class PlayerChunkSenderMixin {

    @Inject(method = "sendChunk", at = @At("HEAD"))
    private static void captureWindow(ServerGamePacketListenerImpl packetListener, ServerLevel level, LevelChunk chunk,
            CallbackInfo ci) {
        ServerPlayer player = packetListener.player;
        int centerY = Mth.floorDiv(player.getBlockY(), 16);
        WindowSendState.setWindowMinY(centerY - WindowedChunk.WINDOW_HALF_BELOW);
    }

    /** 诊断（SENDCHUNK）：发送时刻的服务端 sky 数据层值（= 首包内容）——限频 500ms */
    @Unique
    private static volatile long lastSendChunkLog = 0;

    @Unique
    private static void logSendChunk(ServerLevel level, LevelChunk chunk) {
        long now = System.currentTimeMillis();
        long last = lastSendChunkLog;
        if (now - last < 500) {
            return;
        }
        lastSendChunkLog = now;
        try {
            StringBuilder sb = new StringBuilder();
            LevelLightEngine le = level.getChunkSource().getLightEngine();
            for (Integer secY : ((WindowedChunk) chunk).windowedAllSections().keySet()) {
                DataLayer dl = le.getLayerListener(LightLayer.SKY)
                        .getDataLayerData(SectionPos.of(chunk.getPos(), secY));
                int v;
                if (dl == null) {
                    v = -1;
                } else if (dl.isEmpty()) {
                    v = -2;
                } else {
                    // SEND2：5 点采样（顶面 4 角 ry=15 + 中心）——顶面最接近露天，暗区可见
                    int a = dl.get(0, 15, 0) & 0xFF;
                    int b = dl.get(0, 15, 15) & 0xFF;
                    int c = dl.get(15, 15, 0) & 0xFF;
                    int d = dl.get(15, 15, 15) & 0xFF;
                    int e = dl.get(8, 8, 8) & 0xFF;
                    sb.append(secY).append('=').append(a).append(',').append(b).append(',')
                            .append(c).append(',').append(d).append(',').append(e).append(' ');
                    continue;
                }
                sb.append(secY).append('=').append(v).append(' ');
            }
            InfFarlands.LOGGER.info("SENDCHUNK chunk={},{} sky[{}]",
                    chunk.getPos().x, chunk.getPos().z, sb);
        } catch (Exception e) {
            InfFarlands.LOGGER.info("SENDCHUNK chunk={},{} err", chunk.getPos().x, chunk.getPos().z);
        }
    }

    @Inject(method = "sendChunk", at = @At("RETURN"))
    private static void clearWindow(ServerGamePacketListenerImpl packetListener, ServerLevel level, LevelChunk chunk,
            CallbackInfo ci) {
        WindowSendState.clear();
        logSendChunk(level, chunk);
    }
}
