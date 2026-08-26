package com.inf.farlands.diag;

import com.inf.farlands.InfFarlands;

import java.util.concurrent.atomic.LongAdder;

/**
 * 临时诊断计数器（实测后整个包删除）：量化播种/重播/putBlock 分配量级。
 * 热路径计数用 LongAdder（多 farlands-light 线程竞争，低开销）；播种格子数用
 * 局部 long 累加、方法末尾一次性 add（循环内零原子操作）。
 */
public final class SeedDiag {
    private SeedDiag() {
    }

    // putBlock / putSection / putAquiferBlock：hit = 已存在（调用点 new 的对象成垃圾），new = 首次注册
    public static final LongAdder blockHit = new LongAdder();
    public static final LongAdder blockNew = new LongAdder();
    public static final LongAdder sectionHit = new LongAdder();
    public static final LongAdder sectionNew = new LongAdder();
    public static final LongAdder aquiferHit = new LongAdder();
    public static final LongAdder aquiferNew = new LongAdder();

    // 播种（服务端任务入口区分首次/重播）
    public static final LongAdder firstSeedRuns = new LongAdder();   // lightChunk 播种执行次数
    public static final LongAdder replayRuns = new LongAdder();      // 重播执行次数（enqueueLightSeeding）
    public static final LongAdder replayTriggers = new LongAdder();  // 重播触发数（onChunkSkySourcesReady 的 waiter 总数）
    public static final LongAdder seedCells = new LongAdder();       // 播种 putBlock 格数（含客户端同步播种，绝对值偏高）
    public static final LongAdder isAllAirScans = new LongAdder();   // isAllAir 调用次数
    public static final LongAdder isAllAirSections = new LongAdder();// isAllAir 扫描的 section 总数

    public static void dump(long tick) {
        InfFarlands.LOGGER.info(
                "FARLANDS-DIAG tick={} block={}/{}/{} section={}/{}/{} aquifer={}/{}/{}"
                        + " firstSeed={} replay={} replayTriggers={} seedCells={} isAllAirScans={} isAllAirSections={}",
                tick,
                blockHit.sum() + blockNew.sum(), blockHit.sum(), blockNew.sum(),
                sectionHit.sum() + sectionNew.sum(), sectionHit.sum(), sectionNew.sum(),
                aquiferHit.sum() + aquiferNew.sum(), aquiferHit.sum(), aquiferNew.sum(),
                firstSeedRuns.sum(), replayRuns.sum(), replayTriggers.sum(),
                seedCells.sum(), isAllAirScans.sum(), isAllAirSections.sum());
    }
}
