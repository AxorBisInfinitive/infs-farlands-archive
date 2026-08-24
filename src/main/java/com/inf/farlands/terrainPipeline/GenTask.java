package com.inf.farlands.terrainPipeline;

import com.inf.farlands.InfFarlands;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * per-section 生成任务（状态转换批的最小形态：作用域 = 单个 section）。
 *
 * 瞬态：触发即建、执行即毁。执行体 = 懒创建空 section + 推进 GEN + 触发光照
 * （播种 fillFrom + lightChunk 传播；完成回调升 LIGHTED）。持 LevelChunk 强引用
 * （防 GC；chunk 卸载后执行写入已卸载数据区，无害）。
 */
public final class GenTask {

    private final LevelChunk chunk;
    private final int sectionY;

    public GenTask(LevelChunk chunk, int sectionY) {
        this.chunk = chunk;
        this.sectionY = sectionY;
    }

    public void execute() {
        if (FarLandsGenState.isOrAfter(chunk, sectionY, FarLandsGenState.GEN)) {
            return; // 幂等：入队到执行间重复触发，已生成跳过
        }
        // 懒创建空 section（ChunkAccessMixin.getSection：任意 Y 安全，数组越界保护）
        chunk.getSection(chunk.getSectionIndexFromSectionY(sectionY));
        FarLandsGenState.setStage(chunk, sectionY, FarLandsGenState.GEN);

        // 光照衔接：播种（fillFrom skyLightSources）+ 传播（lightChunk）→ 完成回调升 LIGHTED
        Level level = chunk.getLevel();
        if (level instanceof ServerLevel serverLevel
                && serverLevel.getChunkSource().getLightEngine() instanceof ThreadedLevelLightEngine lightEngine) {
            chunk.initializeLightSources();
            lightEngine.lightChunk(chunk, false).whenComplete((c, t) -> {
                if (t == null) {
                    FarLandsGenState.promoteAllGenToLighted(chunk);
                } else {
                    InfFarlands.LOGGER.error("farlands: light failed chunk={} secY={}", chunk.getPos(), sectionY, t);
                }
            });
        }
    }
}