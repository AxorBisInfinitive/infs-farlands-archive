package com.inf.farlands.mixin.worldOverflowFix;

import com.inf.farlands.Config;

import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * mob 在维度最低高度（-64）以下任何入口寻路全 null（note.md #16 残留）。
 *
 * PathNavigation.createPath(Set,IZIF) L158 `mob.getY() < level.getMinBuildHeight()`
 * ——维度范围 -64——负极端 Y（-65 ~ -2.14B，Config 允许范围）mob 无法寻路
 * （实体/位置/随机全 null）。
 *
 * 修复：@Redirect 该调用点 → Config.worldGenMinY（与 #16 修复同族：
 * "维度高度边界 Config 化"）。
 * javap 验证：createPath(Set,IZIF) 内 invokevirtual Level.getMinBuildHeight:()I
 * 唯一 1 处（L158）。
 */
@Mixin(PathNavigation.class)
public abstract class PathNavigationHeightMixin {

    @Redirect(method = "createPath(Ljava/util/Set;IZIF)Lnet/minecraft/world/level/pathfinder/Path;",
              at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMinBuildHeight()I"))
    private static int configWorldGenMinY(Level level) {
        return Config.worldGenMinY;
    }
}
