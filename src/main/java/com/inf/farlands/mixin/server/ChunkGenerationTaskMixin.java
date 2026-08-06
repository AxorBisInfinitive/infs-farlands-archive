package com.inf.farlands.mixin.server;

import com.inf.farlands.InfFarlands;

import net.minecraft.server.level.ChunkGenerationTask;
import net.minecraft.server.level.GeneratingChunkMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TASKPOS 诊断（#26 CTD 追踪）：生成任务创建时的中心 chunk 坐标。
 * 验证崩溃任务中心 (-134217732, -134217743) 的来源：玩家旧位置 vs 解码污染
 * （28 位截断碰撞后 holder.pos 错误 → rescheduleChunkTask 以错 pos 建任务）。
 * 过滤：仅极端坐标（|x| 或 |z| > 1,000,000）打，正常坐标任务高频不打。
 */
@Mixin(ChunkGenerationTask.class)
public abstract class ChunkGenerationTaskMixin {

    @Inject(method = "create", at = @At("HEAD"))
    private static void diagTaskPos(GeneratingChunkMap chunkMap, ChunkStatus targetStatus, ChunkPos pos, CallbackInfoReturnable<ChunkGenerationTask> cir) {
        if (pos.x > 1_000_000 || pos.x < -1_000_000 || pos.z > 1_000_000 || pos.z < -1_000_000) {
            InfFarlands.LOGGER.info("TASKPOS x={} z={}", pos.x, pos.z);
        }
    }
}
