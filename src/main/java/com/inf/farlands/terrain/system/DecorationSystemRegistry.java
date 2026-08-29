package com.inf.farlands.terrain.system;

import com.inf.farlands.Config;
import com.inf.farlands.terrain.DecorationSystem;

/**
 * 地物装饰系统注册表：按维度懒建单例（仿 SurfaceSystemRegistry/CarverSystemRegistry 模式）。
 *
 * 三维度各自独立系统：主世界 Config.overworldDecorationSystem、下界 Config.theNetherDecorationSystem、
 * 末地 Config.theEndDecorationSystem。每个维度可选任意 DecorationSystemType（create 完整 switch）；
 * 本次仅三维度 vanilla 值（自研/旧版地物系统留待未来扩展）。
 * 线程安全：volatile + 双重检查锁——DecorationFiller 在 genPool 线程读，首次创建在首个
 * 装饰任务时；vanilla 实现无状态，单例共享安全。
 */
public final class DecorationSystemRegistry {

    private static volatile DecorationSystem overworld;
    private static volatile DecorationSystem nether;
    private static volatile DecorationSystem end;

    private DecorationSystemRegistry() {
    }

    /** 主世界地物装饰系统。 */
    public static DecorationSystem getOverworld() {
        DecorationSystem s = overworld;
        if (s == null) {
            synchronized (DecorationSystemRegistry.class) {
                s = overworld;
                if (s == null) {
                    s = create(Config.overworldDecorationSystem);
                    overworld = s;
                }
            }
        }
        return s;
    }

    /** 下界地物装饰系统。 */
    public static DecorationSystem getTheNether() {
        DecorationSystem s = nether;
        if (s == null) {
            synchronized (DecorationSystemRegistry.class) {
                s = nether;
                if (s == null) {
                    s = create(Config.netherDecorationSystem);
                    nether = s;
                }
            }
        }
        return s;
    }

    /** 末地地物装饰系统。 */
    public static DecorationSystem getTheEnd() {
        DecorationSystem s = end;
        if (s == null) {
            synchronized (DecorationSystemRegistry.class) {
                s = end;
                if (s == null) {
                    s = create(Config.endDecorationSystem);
                    end = s;
                }
            }
        }
        return s;
    }

    /** 完整类型 switch：任一 DecorationSystemType 均可选，任意维度通用。 */
    private static DecorationSystem create(DecorationSystemType type) {
        return switch (type) {
            case VANILLA_OVERWORLD -> new com.inf.farlands.terrain.system.overworld.decorationVanilla.VanillaDecorationSystem();
            case VANILLA_THE_NETHER -> new com.inf.farlands.terrain.system.theNether.decorationVanilla.VanillaDecorationSystem();
            case VANILLA_THE_END -> new com.inf.farlands.terrain.system.theEnd.decorationVanilla.VanillaDecorationSystem();
        };
    }
}
