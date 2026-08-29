package com.inf.farlands.terrain.system;

import com.inf.farlands.Config;
import com.inf.farlands.terrain.BiomeSystem;
import com.inf.farlands.terrain.system.overworld.biomeVanilla.VanillaBiomeSystem;

/**
 * 群系系统注册表：按维度懒建单例（仿 NoiseSystemRegistry 模式）。
 *
 * 当前只实现主世界（Config.overworldBiomeSystem，默认 VANILLA_OVERWORLD）；
 * 下界/末地暂不填 biome（对应 filler 未接入 fillBiomes 钩子），未来扩展时加 getNether/getEnd。
 * 线程安全：volatile + 双重检查锁——OverworldSectionFiller.fill 在 genPool 线程读，
 * 首次创建在首个 fill 时；vanilla 实现无状态，单例共享安全。
 */
public final class BiomeSystemRegistry {

    private static volatile BiomeSystem overworld;

    private BiomeSystemRegistry() {
    }

    /** 主世界群系系统。 */
    public static BiomeSystem getOverworld() {
        BiomeSystem s = overworld;
        if (s == null) {
            synchronized (BiomeSystemRegistry.class) {
                s = overworld;
                if (s == null) {
                    s = create(Config.overworldBiomeSystem);
                    overworld = s;
                }
            }
        }
        return s;
    }

    private static BiomeSystem create(BiomeSystemType type) {
        return switch (type) {
            case VANILLA_OVERWORLD -> new VanillaBiomeSystem();
        };
    }
}
