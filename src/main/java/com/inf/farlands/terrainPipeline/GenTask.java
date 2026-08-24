package com.inf.farlands.terrainPipeline;

import com.inf.farlands.InfFarlands;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * per-section 生成任务（状态转换批的最小形态：作用域 = 单个 section）。
 *
 * 瞬态：触发即建、执行即毁。执行体 = 填 beta 地形（NoiseFiller，1 section =
 * 1 NoiseChunk，含极端 Y 边境之地）+ 推进 GEN + 报告 notifyGenerated（光照触发
 * 交给 GenQueue chunk 级去重）。持 LevelChunk 强引用（防 GC；chunk 卸载后执行
 * 写入已卸载数据区，无害）。
 *
 * 并发：fill 更新 chunk 共享 heightmap（BitStorage 非线程安全）——synchronized(chunk)
 * 串行同 chunk 的 fill（不同 chunk 并行，4 worker 有效）。
 */
public final class GenTask {

    /** 诊断：已打 GENFILLSECCALL 的 secY（每 secY 首次打一次，定位"只 secY=0"）。 */
    private static final Set<Integer> LOGGED_SECYS = ConcurrentHashMap.newKeySet();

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
        if (LOGGED_SECYS.add(sectionY)) {
            InfFarlands.LOGGER.info("GENFILLSECCALL chunk={} secY={}", chunk.getPos(), sectionY);
        }
        Level level = chunk.getLevel();
        if (level instanceof ServerLevel serverLevel) {
            synchronized (chunk) {
                GenQueue.filler(serverLevel).fill(serverLevel, chunk, sectionY);
            }
            // fill 直接写 section 无 vanilla 广播 → 补入发送队列（下 tick flush 发 §5 包）
            InfFarlands.enqueueSectionSend(chunk, sectionY);
        }
        FarLandsGenState.setStage(chunk, sectionY, FarLandsGenState.GEN);
        GenQueue.notifyGenerated(chunk); // 光照触发（chunk 级去重，见 GenQueue）
    }
}