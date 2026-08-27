package com.inf.farlands.terrain;

import com.inf.farlands.Config;
import com.inf.farlands.terrain.noiseBeta1_7_3.Beta173NoiseSystem;
import com.inf.farlands.terrain.noiseMandelbulb.MandelbulbNoiseSystem;
import com.inf.farlands.terrain.noiseMaze.MazeNoiseSystem;
import com.inf.farlands.terrain.noiseMenger.MengerSpongeNoiseSystem;
import com.inf.farlands.terrain.noiseSierpinski.SierpinskiPyramidNoiseSystem;
import com.inf.farlands.terrain.noiseVanilla.VanillaNoiseSystem;
import com.inf.farlands.terrain.noiseVoid.VoidNoiseSystem;

import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * 噪声系统注册表：按 {@link Config#noiseSystem} 懒建单例并转发生命周期回调。
 *
 * 线程安全：volatile + 双重检查锁，仿 GenQueue.filler——onLevelLoad 主线程首建，
 * createFinalDensity/onChunkFillStart 在 genPool 线程读。provider 在首次 get 时定型，
 * 运行中改配置不重建，切配置需重启/重进世界。
 */
public final class NoiseSystemRegistry {

    private static volatile NoiseSystem current;

    private NoiseSystemRegistry() {
    }

    public static NoiseSystem get() {
        NoiseSystem s = current;
        if (s == null) {
            synchronized (NoiseSystemRegistry.class) {
                s = current;
                if (s == null) {
                    s = switch (Config.noiseSystem) {
                        case VANILLA -> new VanillaNoiseSystem();
                        case BETA_1_7_3 -> new Beta173NoiseSystem();
                        case VOID -> new VoidNoiseSystem();
                        case MENGER_SPONGE -> new MengerSpongeNoiseSystem();
                        case SIERPINSKI_PYRAMID -> new SierpinskiPyramidNoiseSystem();
                        case MAZE_3D -> new MazeNoiseSystem();
                        case MANDELBULB -> new MandelbulbNoiseSystem();
                    };
                    current = s;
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
