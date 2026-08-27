package com.inf.farlands.terrain;

import javax.annotation.Nullable;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;

/**
 * 噪声系统抽象：决定地形密度函数来源。
 *
 * 由 {@link NoiseSystemRegistry} 按 {@link Config#noiseSystem} 选择实现并持有单例。
 * 线程模型：onLevelLoad 在主线程世界加载时调用；createFinalDensity 在 NoiseChunk
 * 构造器调用，跑 genPool/主线程，实现必须返回新实例——DensityFunction 有状态缓存，
 * 禁止共享；onChunkFillStart 在 fill 入口的 genPool 线程调用，实现设置自己的 chunk 上下文。
 */
public interface NoiseSystem {

    /** 每次 NoiseChunk 构造时调用，返回该系统的 finalDensity：vanilla 链或 beta 密度函数。 */
    DensityFunction createFinalDensity(NoiseRouter router);

    /**
     * 管线 fill 的 fluidPicker；null = 管线默认：lava y&lt;-54、water seaLevel。
     * 全空气 VOID 系统覆盖为空气 picker——密度恒负时 aquifer 按 fluidPicker 填流体，
     * 不空气化会得到全水世界。
     */
    default Aquifer.FluidPicker createFluidPicker(NoiseGeneratorSettings settings) {
        return null;
    }

    /**
     * 管线 fill 的 aquifer；null = 默认 vanilla NoiseBasedAquifer。
     * 全空气 VOID 系统覆盖为空气 aquifer——computeSubstance 恒返回非 null 的 AIR，
     * 使 MaterialRuleList 短路、矿脉规则不执行，得到全空气且 O(1)；默认 aquifer 在负
     * density 下跑网格/表面采样全逻辑，VOID 全负 density 会卡。
     */
    @Nullable
    default Aquifer createAquifer(NoiseChunk chunk, ChunkPos pos, NoiseRouter router,
            PositionalRandomFactory random, int minY, int height, Aquifer.FluidPicker picker) {
        return null;
    }

    /**
     * 块级填充器，分形等逐格几何用；null = 走密度链。
     * 密度链是 cell 角点采样 + 三线性插值，cell 4×4×8，格点级分形会被磨成斜坡——
     * 分形系统必须逐格判定。返回 AIR = 空、方块 = 实。
     */
    @Nullable
    default BlockState fillBlock(int x, int y, int z) {
        return null;
    }

    /** 主世界加载时由 InfFarlands.onOverworldLoad 调用：按 seed 初始化系统噪声。 */
    void onLevelLoad(long seed);

    /** 每次 fill 开始时在 NoiseFiller.fill 入口调用：实现设置 chunk 上下文。 */
    void onChunkFillStart(ChunkAccess chunk);
}
