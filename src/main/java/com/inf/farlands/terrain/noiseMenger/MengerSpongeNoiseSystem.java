package com.inf.farlands.terrain.noiseMenger;

import com.inf.farlands.terrain.NoiseSystem;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;

/** 谢尔宾斯基海绵 Menger Sponge 噪声系统：全局三进制分形，黑曜石实心。
 * 每层挖掉坐标三进制至少两位 = 1 的格，即 3³ 块中心 7 块，无限递归，任意坐标直接判定。
 * 负坐标用 floorMod/floorDiv，因为 Java % 负余数会破坏分形对称性。 */
public final class MengerSpongeNoiseSystem implements NoiseSystem {

    @Override
    public BlockState fillBlock(int x, int y, int z) {
        for (int px = x, py = y, pz = z; px != 0 || py != 0 || pz != 0;
                px = Math.floorDiv(px, 3), py = Math.floorDiv(py, 3), pz = Math.floorDiv(pz, 3)) {
            if ((Math.floorMod(px, 3) == 1 && Math.floorMod(py, 3) == 1)
                    || (Math.floorMod(px, 3) == 1 && Math.floorMod(pz, 3) == 1)
                    || (Math.floorMod(py, 3) == 1 && Math.floorMod(pz, 3) == 1)) {
                return Blocks.AIR.defaultBlockState();
            }
        }
        return Blocks.OBSIDIAN.defaultBlockState();
    }

    @Override
    public DensityFunction createFinalDensity(NoiseRouter router) {
        // fillBlock 短路密度链，不计算；返回 vanilla 链作保守兜底，不参与计算
        return router.finalDensity();
    }

    @Override
    public void onLevelLoad(long seed) {
    }

    @Override
    public void onChunkFillStart(ChunkAccess chunk) {
    }
}
