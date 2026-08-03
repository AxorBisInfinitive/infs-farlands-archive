package com.inf.farlands.mixin.axisY;

import com.inf.farlands.WindowedChunk;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.PlayerMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mixin(ChunkMap.class)
public class ChunkMapMixin {

    private static final Logger LOGGER = LoggerFactory.getLogger(ChunkMapMixin.class);

    @Shadow
    private PlayerMap playerMap;

    @Shadow
    private static void markChunkPendingToSend(ServerPlayer player, LevelChunk chunk) {
    }

    @Shadow
    public LevelChunk getChunkToSend(long chunkPos) {
        return null;
    }

    // 玩家 sectionY 相对上次触发点移动 ≥ 窗口半径（17 section = 272 格）时，
    // 触发全视距重发：窗口重定位（markChunkPendingToSend HEAD 注入的
    // moveWindowTo 玩家当前 Y）+ 新 Y 数据送达。零冗余：窗口内不触发。
    @Unique
    private final Map<ServerPlayer, Integer> lastPlayerSectionY = new ConcurrentHashMap<>();

    @Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At("HEAD"))
    private void onTick(BooleanSupplier hasMoreTime, CallbackInfo ci) {
        for (ServerPlayer player : this.playerMap.getAllPlayers()) {
            int secY = Mth.floorDiv(player.getBlockY(), 16);
            Integer last = this.lastPlayerSectionY.get(player);
            if (last == null) {
                this.lastPlayerSectionY.put(player, secY);
            } else if (Math.abs(secY - last) >= WindowedChunk.WINDOW_HALF_BELOW) {
                LOGGER.info("[YR] trigger player={} secY={} last={}",
                        player.getName().getString(), secY, last);
                if (player.getChunkTrackingView() instanceof ChunkTrackingView.Positioned pv) {
                    ChunkPos.rangeClosed(pv.center(), pv.viewDistance()).forEach(pos -> {
                        LevelChunk chunk = this.getChunkToSend(pos.toLong());
                        if (chunk != null) {
                            markChunkPendingToSend(player, chunk);
                        }
                    });
                }
                this.lastPlayerSectionY.put(player, secY);
            }
        }
        this.lastPlayerSectionY.keySet().removeIf(p -> !this.playerMap.getAllPlayers().contains(p));
    }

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
