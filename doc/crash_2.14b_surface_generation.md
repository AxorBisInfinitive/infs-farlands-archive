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
        → BiomeManager.getBiome(BlockPos) (line 64)
          → noiseBiomeSource.getNoiseBiome(quartX, quartY, quartZ)
            → LevelReader.getNoiseBiome (line 63, default method)
              → this.getChunk(toSection(quartX), toSection(quartZ), BIOMES, false)
                → WorldGenRegion.getChunk 4-arg (line 129)
                  → crash
```

## 调用链细节

`WorldGenRegion` 构造时把自身作为 `NoiseBiomeSource` 传入 `BiomeManager`：

```java
this.biomeManager = new BiomeManager(this, ...);
```

`BiomeManager.getBiome(BlockPos)` 在 body 中计算 quart 坐标后调用：

```java
this.noiseBiomeSource.getNoiseBiome(l2, i3, j3);
```

而 `noiseBiomeSource` 就是 `WorldGenRegion` 本身。`WorldGenRegion` 没有
直接声明 `getNoiseBiome(int,int,int)` — 它继承自 `LevelReader` 接口的 default 实现：

```java
default Holder<Biome> getNoiseBiome(int x, int y, int z) {
    ChunkAccess chunkaccess = this.getChunk(
        QuartPos.toSection(x), QuartPos.toSection(z), ChunkStatus.BIOMES, false);
    return chunkaccess != null
        ? chunkaccess.getNoiseBiome(x, y, z)
        : this.getUncachedNoiseBiome(x, y, z);
}
```

其中 `QuartPos.toSection(x)` = `x >> 4`。由于 `x` 来自 block 坐标（`>> 2`），
`>> 4` 后相当于 block 坐标的 `>> 6`……实际上：

- block 坐标 ≈ 2.14e9
- quart 坐标 = block 坐标 >> 2 ≈ 5.35e8
- section 坐标 = quart 坐标 >> 2 ≈ 1.34e8（chunk 坐标）

所以 `getChunk` 请求的 chunk 坐标在 1.34 亿量级，和 center chunk 相同。
`getChessboardDistance` 差值小，`chunkstatus` 非 null。

## 分歧点

```java
generationchunkholder = this.cache.get(x, z);  // 返回 null
```

`cache` 类型为 `StaticCache2D<GenerationChunkHolder>`，以 center chunk 为中心、
固定大小。在 2.14B 坐标，cache 的内容由调用方（`ChunkStatusTasks.generateSurface`）
传入——cache 窗口不足以覆盖 `getNoiseBiome` 需要的 section 坐标。

原版代码知道 `generationchunkholder` 可以为 null（crashreport 消息中
有 `"[out of cache bounds]"` 分支），但代码逻辑中 `chunkstatus != null`
分支直接调用 `holder.getChunkIfPresentUnchecked()` → NPE → catch → throw
`IllegalStateException`。

## 根因

`StaticCache2D` 在 2.14B 坐标的 chunk 生成中，cache 窗口不够大，导致
`cache.get(x,z)` 返回 null。原版 `WorldGenRegion.getChunk` 4-arg 的
`chunkstatus != null` 分支中假设 `cache.get()` 不会返回 null，但实际上
`getNoiseBiome` 请求的 chunk 坐标可能在 cache 范围外。

这不是 int 溢出问题——`getChessboardDistance` 和 `QuartPos.toSection` 在
2.14B 坐标下的中间值都在 int 范围内。是 cache 的容量/窗口大小限制。
