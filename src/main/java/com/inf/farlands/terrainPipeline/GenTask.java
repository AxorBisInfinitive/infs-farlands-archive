package com.inf.farlands.terrainPipeline;

import net.minecraft.world.level.chunk.LevelChunk;

/**
 * per-section 生成任务（状态转换批的最小形态：作用域 = 单个 section）。
 *
 * 瞬态：触发即建、执行即毁。执行体 = 懒创建空 section + 推进 GEN + 报告
 * notifyGenerated（光照触发交给 GenQueue chunk 级去重）。持 LevelChunk 强引用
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
        GenQueue.notifyGenerated(chunk); // 光照触发（chunk 级去重，见 GenQueue）
    }
}