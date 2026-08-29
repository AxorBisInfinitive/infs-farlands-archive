package com.inf.farlands.terrain.system;

/** 地物装饰系统类型，由 Config 三维度配置（overworldDecorationSystem/theNetherDecorationSystem/theEndDecorationSystem）指定。
 * 本次仅实现三维度 vanilla（复用 vanilla Feature/PlacedFeature 注册表 + biome json 的 feature 列表）；
 * 自研/旧版地物系统留作未来扩展。 */
public enum DecorationSystemType {
    /** vanilla 1.21.1 主世界地物：biome json 的 11 个 Decoration step feature 列表。 */
    VANILLA_OVERWORLD,
    /** vanilla 1.21.1 下界地物：下界 biome 的 feature 列表（菌类/矿石/玄武岩等）。 */
    VANILLA_THE_NETHER,
    /** vanilla 1.21.1 末地地物：末地 biome 的 feature 列表（紫颂/末地石等）。 */
    VANILLA_THE_END
}
