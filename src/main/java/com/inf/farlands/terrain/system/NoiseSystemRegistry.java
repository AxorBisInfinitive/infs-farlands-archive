package com.inf.farlands.terrain.system;

import com.inf.farlands.Config;
import com.inf.farlands.terrain.BlockSystem;
import com.inf.farlands.terrain.NoiseSystem;
import com.inf.farlands.terrain.TerrainSystem;
import com.inf.farlands.terrain.system.misc.blockDiorite.DioriteBlockSystem;
import com.inf.farlands.terrain.system.misc.blockMandelbox.MandelboxBlockSystem;
import com.inf.farlands.terrain.system.misc.blockMandelbulb.MandelbulbBlockSystem;
import com.inf.farlands.terrain.system.misc.blockMaze.MazeBlockSystem;
import com.inf.farlands.terrain.system.misc.blockMenger.MengerSpongeBlockSystem;
import com.inf.farlands.terrain.system.misc.blockSierpinski.SierpinskiPyramidBlockSystem;
import com.inf.farlands.terrain.system.misc.blockWaterWorld.WaterWorldBlockSystem;
import com.inf.farlands.terrain.system.misc.noiseVoid.VoidNoiseSystem;
import com.inf.farlands.terrain.system.overworld.blockInfdev_20100226.Infdev20100226BlockSystem;
import com.inf.farlands.terrain.system.overworld.noiseBeta1_7_3.Beta173NoiseSystem;
import com.inf.farlands.terrain.system.overworld.noiseVanilla.VanillaNoiseSystem;

import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * 地形系统注册表：按维度懒建单例并转发生命周期回调。
 *
 * 三维度各自独立系统：主世界 Config.overworldTerrainSystem、下界
 * Config.theNetherTerrainSystem、末地 Config.theEndTerrainSystem。
 * 线程安全：volatile + 双重检查锁，仿 GenQueue.filler——onLevelLoad 主线程首建，
 * createFinalDensity/onChunkFillStart 在 genPool 线程读。provider 在首次 get 时定型，
 * 运行中改配置不重建，切配置需重启/重进世界。
 * 返回 {@link TerrainSystem}（基接口）：两类互斥子接口——{@link NoiseSystem}（密度链）
 * 与 {@link BlockSystem}（逐块几何），调用点以 instanceof 分派。
 */
public final class NoiseSystemRegistry {

    private static volatile TerrainSystem overworld;
    private static volatile TerrainSystem nether;
    private static volatile TerrainSystem end;

    private NoiseSystemRegistry() {
    }

    /** 主世界系统（兼容旧调用名）。 */
    public static TerrainSystem get() {
        TerrainSystem s = overworld;
        if (s == null) {
            synchronized (NoiseSystemRegistry.class) {
                s = overworld;
                if (s == null) {
                    s = switch (Config.terrainSystem) {
                        case VANILLA -> new VanillaNoiseSystem();
                        case BETA_1_7_3 -> new Beta173NoiseSystem();
                        case VANILLA_1_6_4 -> new com.inf.farlands.terrain.system.overworld.noiseVanilla1_6_4.Noise164System();
                        case VANILLA_1_16_5 -> new com.inf.farlands.terrain.system.overworld.noiseVanilla1_16_5.Noise1165System();
                        case VOID -> new VoidNoiseSystem();
                        case MENGER_SPONGE -> new MengerSpongeBlockSystem();
                        case SIERPINSKI_PYRAMID -> new SierpinskiPyramidBlockSystem();
                        case MAZE_3D -> new MazeBlockSystem();
                        case MANDELBULB -> new MandelbulbBlockSystem();
                        case INFDEV_20100226 -> new Infdev20100226BlockSystem();
                        case MANDELBOX -> new MandelboxBlockSystem();
                        case DIORITE -> new DioriteBlockSystem();
                        case WATER_WORLD -> new WaterWorldBlockSystem();
                        // 维度专用值配到主世界 = 错配：按 vanilla 兜底，避免崩
                        case NETHER_VANILLA, END_VANILLA -> new VanillaNoiseSystem();
                    };
                    overworld = s;
                }
            }
        }
        return s;
    }

    /** 下界系统：当前仅 vanilla 链。 */
    public static TerrainSystem getNether() {
        TerrainSystem s = nether;
        if (s == null) {
            synchronized (NoiseSystemRegistry.class) {
                s = nether;
                if (s == null) {
                    s = switch (Config.netherTerrainSystem) {
                        case NETHER_VANILLA -> new com.inf.farlands.terrain.system.theNether.noiseVanilla.VanillaNoiseSystem();
                        case VOID -> new VoidNoiseSystem();
                        default -> new com.inf.farlands.terrain.system.theNether.noiseVanilla.VanillaNoiseSystem();
                    };
                    nether = s;
                }
            }
        }
        return s;
    }

    /** 末地系统：当前仅 vanilla 链。 */
    public static TerrainSystem getEnd() {
        TerrainSystem s = end;
        if (s == null) {
            synchronized (NoiseSystemRegistry.class) {
                s = end;
                if (s == null) {
                    s = switch (Config.endTerrainSystem) {
                        case END_VANILLA -> new com.inf.farlands.terrain.system.theEnd.noiseVanilla.VanillaNoiseSystem();
                        case VOID -> new VoidNoiseSystem();
                        default -> new com.inf.farlands.terrain.system.theEnd.noiseVanilla.VanillaNoiseSystem();
                    };
                    end = s;
                }
            }
        }
        return s;
    }

    public static void onLevelLoad(long seed) {
        get().onLevelLoad(seed);
    }

    public static void onChunkFillStart(ChunkAccess chunk) {
        get().onChunkFillStart(chunk);
    }
}
