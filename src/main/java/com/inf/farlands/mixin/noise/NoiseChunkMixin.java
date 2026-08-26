package com.inf.farlands.mixin.noise;

import com.inf.farlands.terrain.NoiseSystemRegistry;

import java.lang.reflect.Method;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {

    private static final Method M_AQUIFER_CREATE;

    static {
        try {
            M_AQUIFER_CREATE = Aquifer.class.getDeclaredMethod("create",
                    NoiseChunk.class, ChunkPos.class, NoiseRouter.class,
                    PositionalRandomFactory.class, int.class, int.class, Aquifer.FluidPicker.class);
            M_AQUIFER_CREATE.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** finalDensity 由当前噪声系统提供（Config.noiseSystem 选择；vanilla 原样放行）。 */
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;finalDensity()Lnet/minecraft/world/level/levelgen/DensityFunction;"))
    private DensityFunction replaceFinalDensity(NoiseRouter router) {
        return NoiseSystemRegistry.get().createFinalDensity(router);
    }

    /**
     * aquifer 由当前噪声系统提供（null = 默认 NoiseBasedAquifer）。
     * VOID 返回空气 aquifer：computeSubstance 恒 AIR（非 null）→ MaterialRuleList 短路
     * → 矿脉规则不执行 → 全空气且 O(1)（默认 aquifer 在负 density 下跑网格/表面采样全逻辑）。
     */
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/Aquifer;create(Lnet/minecraft/world/level/levelgen/NoiseChunk;Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/levelgen/NoiseRouter;Lnet/minecraft/world/level/levelgen/PositionalRandomFactory;IILnet/minecraft/world/level/levelgen/Aquifer$FluidPicker;)Lnet/minecraft/world/level/levelgen/Aquifer;"))
    private Aquifer redirectAquiferCreate(NoiseChunk chunk, ChunkPos pos, NoiseRouter router,
            PositionalRandomFactory random, int minY, int height, Aquifer.FluidPicker picker) {
        Aquifer a = NoiseSystemRegistry.get().createAquifer(chunk, pos, router, random, minY, height, picker);
        if (a != null) {
            return a;
        }
        try {
            return (Aquifer) M_AQUIFER_CREATE.invoke(null, chunk, pos, router, random, minY, height, picker);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
