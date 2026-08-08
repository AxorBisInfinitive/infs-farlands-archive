package com.inf.farlands.mixin.worldOverflowFix;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.FillCommand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 留档项 #1 修复：/fill 的体积检查（fillBlocks L159）同 XSpan int 溢出问题。
 *
 * fillBlocks 的 @Inject HEAD 不可行（参数含 package-private 内部类 Mode）——
 * 改 @Redirect GameRules.getInt 调用点（L160）：handler 参数
 * (GameRules, Key, CommandSourceStack, BoundingBox)——source/area 是 fillBlocks
 * 第 1/2 参数（连续，跳过 Mode/BlockInput）✓。area 任一轴跨度 > limit
 * （原检查溢出失效的场景）→ 返回 0 → "i > 0" 恒真 → 正常拒绝；
 * 否则返回真实 limit → 原检查继续（跨度 ≤ limit 时 int 乘法不溢出）。
 */
@Mixin(FillCommand.class)
public abstract class FillCommandMixin {

    @Redirect(method = "fillBlocks", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/GameRules;getInt(Lnet/minecraft/world/level/GameRules$Key;)I"))
    private static int safeGetInt(GameRules rules, GameRules.Key<GameRules.IntegerValue> key,
            CommandSourceStack source, BoundingBox area) {
        int limit = rules.getInt(key);
        if (span(area.minX(), area.maxX()) > limit
                || span(area.minY(), area.maxY()) > limit
                || span(area.minZ(), area.maxZ()) > limit) {
            return 0;
        }
        return limit;
    }

    private static long span(int a, int b) {
        return Math.abs((long) b - a) + 1;
    }
}
