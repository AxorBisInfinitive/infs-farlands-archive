# 崩溃报告：2.14B 坐标 chunk 生成

**日期：** 2026-07-02

## 异常

- 外层：`ReportedException: Exception generating new chunk`
- 内层：`IllegalStateException: Requested chunk unavailable during world generation`

## 触发场景

玩家 tp 到 X=2,147,483,647（约 2.14B），触发周围 chunk 生成。
生成流程进行到 `generateSurface` 阶段时崩溃。

## 完整调用链

```
ChunkGenerationTask → 生成 2.14B 的 chunk
  → ChunkStatusTasks.generateSurface
    → NoiseBasedChunkGenerator.buildSurface
      → SurfaceSystem.buildSurface (line 112)
        → BiomeManager.getBiome (line 64)
          → LevelReader.getNoiseBiome (line 63)
            → WorldGenRegion.getChunk(quartX, quartZ, BIOMES, false) (4-arg)
              → line 129: throw IllegalStateException
                → ChunkMap.applyStep catch → throw ReportedException
```

## 逐层数据状态

| 层 | 变量 | 正常坐标 (x≈0) | 2.14B 坐标 |
|---|---|---|---|
| `getNoiseBiome` | quartX, quartZ | ≈0 | ≈5.35e8 |
| `QuartPos.toSection` | chunkX, chunkZ | ≈0 | ≈1.34e8 |
| `getChunk` 4-arg | `i = center.getChessboardDistance(x,z)` | 小值 | 小值（center 和传入 x 都在 1.34e8 附近，差值小） |
| | `chunkstatus` | `deps.get(i)`，非 null | `deps.get(i)`，非 null |
| | `generationchunkholder = cache.get(x,z)` | 非 null | **null** |
| | `generationchunkholder.getChunkIfPresentUnchecked(chunkstatus)` | 正常调用，返回 chunk | **NPE** → catch → forThrowable |

## 分歧点

`generationchunkholder = this.cache.get(x,z)` 在 2.14B 坐标返回 null。

正常坐标下，`cache` 包含当前 `WorldGenRegion` 范围内所有已加载的 chunk。
`SurfaceSystem.buildSurface` 查询的相邻 chunk 已在之前阶段被加载到 cache 中。

2.14B 坐标下，`cache.get(x,z)` 返回 null——相邻 chunk 不在 cache 中。
因为 chunk 生成或 ticket 范围不足以覆盖 surface 生成阶段所需的所有相邻 chunk。

`chunkstatus != null` 分支进入后，代码假设 `generationchunkholder` 非 null，
直接调用 `holder.getChunkIfPresentUnchecked()` → NPE。

## 根因

`WorldGenRegion.getChunk` 4-arg 在 `chunkstatus != null` 分支中没有对
`cache.get()` 返回 null 做保护。在正常坐标下不会触发（cache 总是有数据），
在极端坐标下，ticket 传播或生成范围不足，导致相邻 chunk 缺失时 NPE。
