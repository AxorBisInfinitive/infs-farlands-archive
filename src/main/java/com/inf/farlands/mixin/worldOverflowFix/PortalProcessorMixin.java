package com.inf.farlands.mixin.worldOverflowFix;

import com.inf.farlands.terrain.pipeline.GenQueue;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PortalProcessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.dimension.DimensionType;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 传送门就绪门控：目标维度区域生成完成前，阻止进入传送流程。
 *
 * 背景：getExitPortal 的 createPortal 需要目标区地形已生成（否则 heightmap 空 →
 * 空中门/与 fill 赛跑）。此前在 getExitPortal 主线程 sleep 等待 fill——冻结服务端
 * tick → fill 依赖主线程卡死 → 30s fallback（死锁根因）。
 *
 * 本门控在 processPortalTeleportation RETURN 注入：原方法已返回 true（portalTime
 * 达阈值、本可传送）时，若目标区未就绪 → 改返回值 false。利用原逻辑 portalTime 已
 * ++ 的副作用：hasExpired()（portalTime<=0）不触发 → portalProcess 保留 → 玩家站
 * 门内每 tick 重试（setAsInsidePortal 每 tick 设 insidePortalThisTick=true）→
 * 主线程正常 tick 下 fill 极快完成 → 就绪后放行 → 传送。不返回 null（无 300 tick
 * 冷却）、不 sleep（不冻结主线程）。
 *
 * 仅门控地狱门（portal instanceof NetherPortalBlock）——末地门/传送门不受影响。
 * 复刻 NetherPortalBlock.getPortalDestination L131-139 的 exitPos 计算。
 */
@Mixin(PortalProcessor.class)
public abstract class PortalProcessorMixin {

    @Shadow
    @Final
    private Portal portal;

    @Inject(method = "processPortalTeleportation",
            at = @At("RETURN"), cancellable = true)
    private void farlands$gateOnPortalReady(
            ServerLevel level, Entity entity, boolean canChangeDimensions,
            CallbackInfoReturnable<Boolean> cir) {
        // 原逻辑未达阈值（portalTime < transitionTime 或非传送实体）→ 不动
        if (cir.getReturnValue() != Boolean.TRUE) {
            return;
        }
        // 只门控地狱门
        if (!(this.portal instanceof NetherPortalBlock)) {
            return;
        }
        // 复刻 getPortalDestination L131-139：目标维度 + d0 缩放 + clamp（Y 不缩放）
        ResourceKey<Level> target = level.dimension() == Level.NETHER ? Level.OVERWORLD : Level.NETHER;
        ServerLevel targetLevel = level.getServer().getLevel(target);
        if (targetLevel == null) {
            return;
        }
        double d0 = DimensionType.getTeleportationScale(level.dimensionType(), targetLevel.dimensionType());
        WorldBorder worldBorder = targetLevel.getWorldBorder();
        BlockPos exitPos = worldBorder.clampToBounds(
                entity.getX() * d0, entity.getY(), entity.getZ() * d0);
        // 目标区未就绪 → 改返回值 false：portalTime 已 ++ 保留（hasExpired 不触发），
        // portalProcess 保留，下 tick 重试；主线程不冻结，fill 正常推进。
        if (GenQueue.portalAreaPending(targetLevel, exitPos)) {
            cir.setReturnValue(false);
        }
    }
}
