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
        // 触发目标区预加载（幂等：已生成/已在途则跳过）。不阻塞等待——
        // 就绪门控在 PortalProcessorMixin（processPortalTeleportation RETURN 改 false），
        // 保证 fill 完成前不会到 createPortal；此处仅兜底触发 + prime heightmap。
        GenQueue.preloadPortalArea(level, exitPos);
        // prime 最终 heightmap：createPortal 的 getHeight(MOTION_BLOCKING) 依赖，
        // fill 只更新 WG 系 heightmap。已有门路径（findClosestPortalPosition 命中）
        // 也 prime——幂等无害，createPortal 只在无门时执行。
        GenQueue.primePortalArea(level, exitPos);
    }
}
