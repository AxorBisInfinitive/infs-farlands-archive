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
 * 传送门目标区域预加载（尽力而为）：进门前预加载 + 传送时 prime 最终 heightmap。
 *
 * 背景：PortalForcer.createPortal 在未生成 chunk（短路空壳）上运行时 heightmap 为空 →
 * 位置搜索失败 → fallback y≥70 空中门，或与 GenTask fill 赛跑被覆盖。本 mixin 尽量保证
 * createPortal 执行时目标区域地形已生成。
 *
 * 注入点 1：entityInside HEAD——玩家踏入传送门瞬间即预加载目标维度 7×7×7
 * （GenQueue.preloadPortalArea 幂等），提前 portalTime 积累期（80 tick ≈ 4s）开始生成。
 * 注入点 2：getExitPortal HEAD——幂等触发 preloadPortalArea + prime MOTION_BLOCKING 等
 * 4 种最终 heightmap（fill 只更新 WORLD_SURFACE_WG/OCEAN_FLOOR_WG，createPortal 的
 * getHeight(MOTION_BLOCKING) 恒错 → 空中门）。
 *
 * 设计：不 sleep（主线程冻结 → fill 依赖主线程卡死 → 30s fallback 死锁）、不门控
 * （portalAreaPending 受 GenQueue 调度影响 → 可能永不放行）。玩家站门 4s（vanilla
 * portalTime 积累）后直接传送，预加载在积累期内尽力完成（实测 fill 极快）——
 * 完成则门位置正确，未完成则可能空中门（原 bug 权衡接受）。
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
        // vanilla 4s portalTime 积累期内 fill 尽力完成，此处仅兜底触发 + prime heightmap。
        GenQueue.preloadPortalArea(level, exitPos);
        // prime 最终 heightmap：createPortal 的 getHeight(MOTION_BLOCKING) 依赖，
        // fill 只更新 WG 系 heightmap。已有门路径（findClosestPortalPosition 命中）
        // 也 prime——幂等无害，createPortal 只在无门时执行。
        GenQueue.primePortalArea(level, exitPos);
    }

    /** 写死 4s 传送延迟（80 tick）：覆盖原版创造 1 tick / 非玩家 0 tick——给预加载
     * （entityInside 提前触发）留出 4s 积累期完成 fill，避免创造/快速传送在空壳上
     * createPortal → 空中门。仅玩家路径，非玩家实体保持原版 0 tick。 */
    @Inject(method = "getPortalTransitionTime",
            at = @At("RETURN"), cancellable = true)
    private void farlands$fixedPortalDelay(
            ServerLevel level, Entity entity, CallbackInfoReturnable<Integer> cir) {
        if (entity instanceof net.minecraft.world.entity.player.Player) {
            cir.setReturnValue(80);
        }
    }
}
