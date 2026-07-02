# 2.14B 坐标崩溃分析结果

**日期：** 2026-07-02

## 结论

`ChunkGenerator.createReferences` 阶段调 `WorldGenRegion.getChunk` 时，请求的 chunk 坐标超出 `StaticCache2D` 范围，导致 `StaticCache2D.get` 抛 `IllegalArgumentException("Requested out of range")`，被 `WorldGenRegion.getChunk` 捕获后包装为 `IllegalStateException("Requested chunk unavailable during world generation")`，最终导致 `ReportedException` 崩溃。

## 完整调用链

```
MinecraftServer.runServer
  → ServerLevel.tick
    → ChunkGenerationTask.runUntilWait
      → ChunkGenerationTask.scheduleNextLayer
        → ChunkGenerationTask.scheduleLayer
          → ChunkGenerationTask.scheduleChunkInLayer
            → GenerationChunkHolder.applyStep
              → ChunkMap.applyStep
                → ChunkStep.apply (targetStep: STRUCTURE_REFERENCES)
                  → ChunkStatusTasks.generateStructureReferences
                    → ChunkGenerator.createReferences (line 584)
                      → WorldGenRegion.getChunk(int, int)
                        → WorldGenRegion.getChunk(int, int, ChunkStatus, boolean)
                          → StaticCache2D.get(x, z)
                            → contains(x, z) → false
                            → throw IllegalArgumentException
                          → catch → CrashReport.forThrowable
                            → throw IllegalStateException
```

## 崩溃阶段

`generateStructureReferences`（`ChunkStatus.STRUCTURE_REFERENCES`）。

`ChunkGenerator.createReferences` 遍历目标 chunk 周围 ±8 chunk（`ChunkPyramid` 中 `addRequirement(STRUCTURE_STARTS, 8)` 决定的半径），调用 `level.getChunk(j1, k1)` 获取每个周围 chunk 的结构引用。

## 缓存数据

通过 Mixin 日志获取了两个 `StaticCache2D` 实例的数据：

```
cache=StaticCache2D[134217716, -10, 134217737, 11]
  → minX=134217716, maxX=134217737, sizeX=22
  → minZ=-10, maxZ=11, sizeZ=22
  → center=(134217726, 0)

cache=StaticCache2D[134217716, -11, 134217739, 12]
  → minX=134217716, maxX=134217739, sizeX=24
  → minZ=-11, maxZ=12, sizeZ=24
  → center=(134217727, 0)
```

请求的 chunk 坐标范围：x=134217716–134217717, z=-11 到 +11。

## 排除的原因

### 排除：int 溢出

- `ChunkPos.x = 2147483647 / 16 = 134217727`，int 范围内
- `134217727 * 16 = 2147483632`，int 范围内
- `+15 = 2147483647`，int 范围内
- `(2147483647 - 2) >> 2 = 536870911`，int 范围内
- `536870911 >> 2 = 134217727`，int 范围内
- `Math.abs(134217727 - 134217727) = 0`，不溢出
- `QuartPos.toSection(536870911) = 134217727`，算术右移，不溢出
- `StaticCache2D.create(134217727, 0, 10, ...)`，所有值在 int 范围内

所有中间值均在 int 范围内，不存在整数溢出。

### 排除：单个缓存范围不足

对于 cache `[134217716, -10, 134217737, 11]`（size=10）：
- 窗口 = 2×10+1 = 21，范围 [-10, +10]
- 请求 z=11 > maxZ=10，超出范围 ✓

对于 cache `[134217716, -11, 134217739, 12]`（size=11.5？不，size=11）：
- 窗口 = 23，范围 [-11, +12]
- 请求 z=11 < maxZ=12，在范围内

但 `createReferences` 只在 ±8 范围扫描。如果目标 chunk 的 center 是 (726, 0) 或 (727, 0)，扫描范围在 ±8 内，不应该超出 cache 的 ±10 范围。

### 排除：single chunk 生成任务内的跨 cache 访问

两个不同的 chunk（134217726 和 134217727）同时生成，各有独立的 `StaticCache2D`。一个生成任务的 `createReferences` 可能需要访问另一个任务 cache 内的 chunk——但在正常坐标下，相邻 chunk 的 cache 范围有足够重叠。2.14B 坐标下，cache 窗口边缘刚好和扫描范围边缘重合，导致某些请求落在另一个 cache 的范围外。

## 根本原因

在 2.14B 坐标下，多个相邻 chunk 的生成任务同时进行，每个有独立的 `StaticCache2D` 缓存。`createReferences` 阶段需要访问周围 chunk，但某些周围 chunk 属于另一个生成任务的缓存范围。由于缓存窗口的边界刚好和请求范围对齐，边缘 chunk 跨缓存访问失败。

`StaticCache2D` 的 `get` 方法对范围外访问直接抛异常，不做 fallback。正常坐标不会触发此问题，因为 chunk 密度和缓存窗口的相对关系使重叠范围足够大。

## 影响的阶段

仅有 `STRUCTURE_REFERENCES` 阶段确认受影响。SURFACE 阶段因缓存尺寸不同（radius 可能更大）可能也受影响，但未经实测确认。

## 相关文件

- `doc/crash_2.14b_surface_generation.md` — 初步崩溃分析（后来追到更深层）
- `net/minecraft/util/StaticCache2D.java` — 缓存实现，`get` 方法在范围外抛异常
- `net/minecraft/server/level/ChunkGenerationTask.java` — 创建缓存，size 由 `getAccumulatedRadiusOf(EMPTY)` 决定
- `net/minecraft/world/level/chunk/ChunkGenerator.java:571` — `createReferences` 实现
- `net/minecraft/world/level/chunk/status/ChunkPyramid.java` — 各状态的依赖半径定义
