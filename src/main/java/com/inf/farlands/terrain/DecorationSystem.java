package com.inf.farlands.terrain;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * 地物装饰系统：决定目标 chunk 的地物放置（DECORATED 阶段，vanilla FEATURES）。
 *
 * <p>与地形/群系/地表/雕刻并列的 system 家族——DECORATED 是独立阶段（CARVERS 之后、
 * 光照之前），复用 vanilla Feature/ConfiguredFeature/PlacedFeature/PlacementModifier
 * 注册表（200+ 类不可能自研），自研的是执行编排层：FarLandsGenRegion（WorldGenLevel
 * 实现，替代 vanilla WorldGenRegion）+ 邻域依赖保证。
 *
 * <p>由 {@link com.inf.farlands.terrain.system.DecorationSystemRegistry} 按维度 Config
 * 选择实现并持有单例。实现必须无状态、纯方法——applyDecorations 跑 genPool 多线程，
 * 实例被多个装饰任务共享（局部构造 FarLandsGenRegion/WorldgenRandom，不存共享可变字段）。
 */
public interface DecorationSystem {

    /** 对目标 chunk 应用全部地物（内部构造 FarLandsGenRegion + 调 applyBiomeDecoration），
     * genPool 线程。调用方（DecorationFiller）保证邻域已就绪（±1 全 CARVERS）。
     * 状态推进（升 DECORATED）与标脏由编排层负责，本接口只做纯应用。 */
    void applyDecorations(ServerLevel level, ChunkAccess chunk);
}
