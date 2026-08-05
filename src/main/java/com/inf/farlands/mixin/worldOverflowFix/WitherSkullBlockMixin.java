package com.inf.farlands.mixin.worldOverflowFix;

import com.inf.farlands.Config;
import com.inf.farlands.InfFarlands;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.WitherSkullBlock;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.pattern.BlockPattern;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 凋灵召唤的 -64 高度拦截（checkSpawn L59 / canSpawnMob L90）——负极端 Y
 * 无法召唤（"维度高度边界 Config 化"系列）。javap 验证：两方法内
 * Level.getMinBuildHeight:()I 各 1 处。
 *
 * 临时 WS-O* 诊断日志（定位 -2.14B 召唤失败，根因确认后删除）：
 * O1 = 2 参 checkSpawn 入口（无输出 = setPlacedBy 未触发）；
 * O3 = 3 参 checkSpawn 入口（O1 有输出而 O3 无 = 2 参 getBlockEntity null；
 *       有输出则直接读出 flag/y/peaceful 拦截点；minY 打 Config 值而非
 *       level.getMinBuildHeight()——mixin 注入代码里的调用不被 @Redirect
 *       替换，后者会返回原始维度值 -64）；
 * O4 = pattern.find 结果（null = 匹配失败）；
 * O5 = EntityType.create 结果（null = 实体创建失败）。
 */
@Mixin(WitherSkullBlock.class)
public abstract class WitherSkullBlockMixin {

    /**
     * method 必须写精确描述符：名字 "checkSpawn" 会同时匹配 2 参转发重载（无
     * getMinBuildHeight 调用 = 0 target）→ 注入器整体未生效（2026-08-05 日志实锤：
     * -217M 处 O4 缺失，y 检查用原始 -64 拦截；@Inject 精确描述符生效作对照）。
     */
    @Redirect(method = {
            "checkSpawn(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/SkullBlockEntity;)V",
            "canSpawnMob(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/ItemStack;)Z" },
              at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMinBuildHeight()I"))
    private static int configWorldGenMinY(Level level) {
        return Config.worldGenMinY;
    }

    // ---------------- WS-O 诊断日志（临时） ----------------

    @Inject(method = "checkSpawn(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V", at = @At("HEAD"))
    private static void wsO1(Level level, BlockPos pos, CallbackInfo ci) {
        InfFarlands.LOGGER.info("WS-O1 checkSpawn2 pos={}", pos);
    }

    @Inject(method = "checkSpawn(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/SkullBlockEntity;)V", at = @At("HEAD"))
    private static void wsO3(Level level, BlockPos pos, SkullBlockEntity blockEntity, CallbackInfo ci) {
        InfFarlands.LOGGER.info("WS-O3 checkSpawn3 pos={} y={} minY={} peaceful={} state={}",
                pos, pos.getY(), Config.worldGenMinY,
                level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL,
                blockEntity.getBlockState());
    }

    @Redirect(method = "checkSpawn(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/SkullBlockEntity;)V",
              at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/pattern/BlockPattern;find(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/pattern/BlockPattern$BlockPatternMatch;"))
    private static BlockPattern.BlockPatternMatch wsO4(BlockPattern pattern, LevelReader level, BlockPos pos) {
        BlockPattern.BlockPatternMatch match = pattern.find(level, pos);
        InfFarlands.LOGGER.info("WS-O4 find={}", match != null);
        return match;
    }

    @Redirect(method = "checkSpawn(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/SkullBlockEntity;)V",
              at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/EntityType;create(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;"))
    private static Entity wsO5(EntityType<?> type, Level level) {
        Entity witherboss = type.create(level);
        InfFarlands.LOGGER.info("WS-O5 create={}", witherboss != null);
        return witherboss;
    }
}
