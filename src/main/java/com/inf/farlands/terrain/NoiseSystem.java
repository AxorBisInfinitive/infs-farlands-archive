package com.inf.farlands.terrain;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;

/**
 * 密度链噪声系统：决定地形密度函数来源。
 *
 * 由 {@link NoiseSystemRegistry} 按 {@link Config#terrainSystem} 选择实现并持有单例。
 * 线程模型：createFinalDensity 在 NoiseChunk 构造器调用，跑 genPool/主线程，
 * 实现必须返回新实例——DensityFunction 有状态缓存，禁止共享。
 */
public interface NoiseSystem extends TerrainSystem {

    /** 每次 NoiseChunk 构造时调用，返回该系统的 finalDensity：vanilla 链或 beta 密度函数。 */
    DensityFunction createFinalDensity(NoiseRouter router);
}
