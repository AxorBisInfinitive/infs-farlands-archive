package com.inf.farlands.mixin.worldOverflowFix;

import com.inf.farlands.InfFarlands;
import com.inf.farlands.terrain.pipeline.GenQueue;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.portal.DimensionTransition;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 传送门目标区域预加载：进门前预加载 + 传送前等待生成 + prime 最终 heightmap。
 *
 * 背景：PortalForcer.createPortal 在未生成 chunk（短路空壳）上运行时 heightmap 为空 →
 * 位置搜索失败 → fallback y≥70 空中门，或与 GenTask fill 赛跑被覆盖。本 mixin 保证
 * createPortal 执行时目标区域地形已生成、MOTION_BLOCKING 已 prime。
 *
 * 注入点 1：entityInside HEAD——玩家踏入传送门瞬间即预加载目标维度 7×7×7
 * （GenQueue.preloadPortalArea 幂等），提前 portalTime 积累期（80 tick ≈ 4s）开始生成。
 * 注入点 2：getExitPortal HEAD——目标区域未生成完 → 主线程短阻塞等待（30s 上限，
 * 仿 MinecraftServerMixin.preloadSpawnArea 的 sleep 轮询模式，fill 在 genPool 线程
 * 异步推进不依赖主线程）；等待结束后 prime MOTION_BLOCKING 等 4 种最终 heightmap
 * （fill 只更新 WORLD_SURFACE_WG/OCEAN_FLOOR_WG，createPortal 的 getHeight(MOTION_BLOCKING)
 * 恒错 → 空中门）。**不返回 null**：超时兜底继续原逻辑（可能位置错但能传送），
 * 避免"返回 null → handlePortal 已设 300 tick 冷却 → 冷却被 setAsInsidePortal 每 tick
 * 刷新 → portalProcess 过期 → 永不重试"的死锁。
 */
@Mixin(NetherPortalBlock.class)
public abstract class NetherPortalBlockMixin {

    /** 诊断（PORTAL-ENTER）：entityInside 提前触发调用计数，降频日志用。 */
    @Unique
    private static int portalEnterCalls;

    /** 实体踏入传送门方块：立即预加载目标维度区域（幂等，portalTime 积累期 4s 提前生成）。 */
    @Inject(method = "entityInside", at = @At("HEAD"))
    private void farlands$preloadPortalAreaOnEnter(
            BlockState state, Level level, BlockPos pos, Entity entity, CallbackInfo ci) {
        // 诊断（ENTER-FIRST）：无条件首次调用即打印——主世界 A 门提前触发是否发生，
        // 降频会漏掉 80 tick 内的主世界触发（上一轮 ENTER 只在 fallback 后下界方向出现）。
        // 打印当前维度（levelDim）而非 target，判定 D1。
        if (++portalEnterCalls == 1) {
            InfFarlands.LOGGER.info("ENTER-FIRST levelDim={} entity={} canUsePortal={}",
                    level.dimension().location(), entity.getType().getDescriptionId(),
                    entity.canUsePortal(false));
        }
        if (!(level instanceof ServerLevel serverLevel) || !entity.canUsePortal(false)) {
            return;
        }
        ResourceKey<Level> target = level.dimension() == Level.NETHER ? Level.OVERWORLD : Level.NETHER;
        ServerLevel targetLevel = level.getServer().getLevel(target);
        if (targetLevel == null) {
            return;
        }
        // 复刻 NetherPortalBlock.getPortalDestination L131-139：d0 = 维度坐标缩放比值，
        // exitPos.y 不缩放，clamp 到目标世界边界。
        double d0 = DimensionType.getTeleportationScale(level.dimensionType(), targetLevel.dimensionType());
        BlockPos exitPos = targetLevel.getWorldBorder().clampToBounds(
                entity.getX() * d0, entity.getY(), entity.getZ() * d0);
        boolean ret = GenQueue.preloadPortalArea(targetLevel, exitPos);
        // 诊断（PORTAL-ENTER）：确认提前触发路径与目标区域坐标。entityInside 每 tick
        // 触发（站门内 ~80 tick），降频每 10 次打一条。
        if (portalEnterCalls % 10 == 0) {
            InfFarlands.LOGGER.info("PORTAL-ENTER levelDim={} exitPos={},{},{} ret={}",
                    level.dimension().location(), exitPos.getX(), exitPos.getY(), exitPos.getZ(), ret);
        }
    }

    @Inject(method = "getExitPortal", at = @At("HEAD"))
    private void farlands$ensurePortalAreaGenerated(
            ServerLevel level, Entity entity, BlockPos pos, BlockPos exitPos,
            boolean isNether, WorldBorder worldBorder,
            CallbackInfoReturnable<DimensionTransition> cir) {
        if (GenQueue.preloadPortalArea(level, exitPos)) {
            // 主线程短阻塞等待生成完成（fill 在 genPool 线程异步推进，不依赖主线程）。
            // 超时 30s 兜底：继续原逻辑（createPortal 可能位置错但能传送），不返回 null。
            long start = System.currentTimeMillis();
            long deadline = start + 30_000;
            long lastReport = start;
            // 诊断（PORTAL-WAIT start）：进入等待。
            InfFarlands.LOGGER.info("PORTAL-WAIT start exitPos={},{},{}",
                    exitPos.getX(), exitPos.getY(), exitPos.getZ());
            // 诊断（WAIT-START）：等待第一行的瞬时 consumer/queue——判定 preload 的
            // wakeConsumer CAS 结果（active 已 1 = 前一个 drainGen 未结束无新唤醒）。
            InfFarlands.LOGGER.info("WAIT-START active={} queue={}",
                    com.inf.farlands.terrain.pipeline.GenQueue.consumerActiveState(),
                    GenQueue.queueSize());
            // 诊断（WAIT-PRE）：进入等待时目标中心 chunk 的对象 identity + 目标 section 范围
            // stage——判定 WAIT 前目标区是否已 fill（对象替换：fill 的对象 A 已不在，
            // 查询对象 B 无 stage）。sy 范围 = exitPos.y 的 centerSy±3（此前写死 sy4/sy5 是
            // 硬编码错误——exitPos y 变化时查错 section）。
            int waitPreCx = exitPos.getX() >> 4;
            int waitPreCz = exitPos.getZ() >> 4;
            int waitPreCenterSy = exitPos.getY() >> 4;
            var waitPreCa = level.getChunk(waitPreCx, waitPreCz, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
            if (waitPreCa instanceof net.minecraft.world.level.chunk.LevelChunk waitPreLc) {
                StringBuilder stageInfo = new StringBuilder();
                for (int sy = Math.max(waitPreCenterSy - 3, -134217727);
                        sy <= Math.min(waitPreCenterSy + 3, 134217726); sy++) {
                    stageInfo.append(sy).append(':')
                            .append(com.inf.farlands.terrain.pipeline.FarLandsGenState.getStage(waitPreLc, sy))
                            .append(' ');
                }
                InfFarlands.LOGGER.info("WAIT-PRE chunk={},{} id={} centerSy={} stages={}",
                        waitPreCx, waitPreCz, System.identityHashCode(waitPreLc),
                        waitPreCenterSy, stageInfo.toString().trim());
            } else {
                InfFarlands.LOGGER.info("WAIT-PRE chunk={},{} null", waitPreCx, waitPreCz);
            }
            while (System.currentTimeMillis() < deadline && GenQueue.portalAreaPending(level, exitPos)) {
                // 诊断（PORTAL-WAIT t=）：每 2s 打就绪度分布，定位 pending 原因
                // （chunkNull=未加载 / unGen=未 GEN / gen=已 GEN）。
                long now = System.currentTimeMillis();
                if (now - lastReport >= 2000) {
                    lastReport = now;
                    int[] s = GenQueue.portalAreaStats(level, exitPos);
                    InfFarlands.LOGGER.info("PORTAL-WAIT t={}ms chunkNull={} unGen={} gen={} {} {}",
                            now - start, s[0], s[1], s[2], GenQueue.consumerState(),
                            GenQueue.poolState());
                }
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            long waited = System.currentTimeMillis() - start;
            // 诊断（PORTAL-WAIT end）：退出时总等待时长与是否超时。
            InfFarlands.LOGGER.info("PORTAL-WAIT end waitedMs={} timedOut={}",
                    waited, waited >= 30_000);
        }
        // prime 最终 heightmap：createPortal 的 getHeight(MOTION_BLOCKING) 依赖，
        // fill 只更新 WG 系 heightmap。已有门路径（findClosestPortalPosition 命中）
        // 也 prime——幂等无害，createPortal 只在无门时执行。
        GenQueue.primePortalArea(level, exitPos);
    }
}
