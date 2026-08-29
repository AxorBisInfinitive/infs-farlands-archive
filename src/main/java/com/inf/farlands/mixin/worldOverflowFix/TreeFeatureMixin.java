package com.inf.farlands.mixin.worldOverflowFix;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.feature.TreeFeature;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * TreeFeature.updateLeaves 对无 DISTANCE 属性的方块（bamboo）设值崩溃防御。
 *
 * <p>vanilla updateLeaves（L203-205）对树叶邻接位置 {@code state.setValue(DISTANCE, k1)}——
 * 假设该位置是树叶方块（必有 DISTANCE）。mod 环境下树可生成在竹子上（竹子无 DISTANCE 属性）
 * → {@code StateHolder.setValue} 抛 IllegalArgumentException（"Cannot set property ... does not
 * exist in Block{minecraft:bamboo}"）。
 *
 * <p>修复：@Redirect 该 setValue 调用点——目标方块无 DISTANCE 属性 → 返回原 state（不设值，
 * 竹子树干保留原样），有属性 → 正常设值。
 */
@Mixin(TreeFeature.class)
public abstract class TreeFeatureMixin {

    /** updateLeaves 里对树叶位置设 DISTANCE——方块无该属性（bamboo）→ 原样返回不设。 */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    @Redirect(method = "updateLeaves",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/state/BlockState;setValue(Lnet/minecraft/world/level/block/state/properties/Property;Ljava/lang/Comparable;)Ljava/lang/Object;"))
    private static Object safeSetDistance(BlockState state, Property property, Comparable value) {
        return state.hasProperty(property) ? state.setValue(property, value) : state;
    }
}
