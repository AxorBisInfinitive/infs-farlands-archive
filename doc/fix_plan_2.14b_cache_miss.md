# 修复方案：2.14B StaticCache2D 跨任务缓存边界崩溃

**日期：** 2026-07-02

## 根因

`WorldGenRegion.getChunk(int, int, ChunkStatus, boolean)` 第 118 行 `this.cache.get(x, z)` 在 2.14B 坐标下，请求的 chunk 属于另一个 `ChunkGenerationTask` 的 cache 窗口，不在当前 cache 的矩形范围内，`StaticCache2D.get()` 抛 `IllegalArgumentException`。原版代码没有处理此异常，最终导致 `IllegalStateException("Requested chunk unavailable during world generation")` 崩溃。

正常坐标下不会触发，因为相邻 chunk 的 cache 窗口重叠足够大。

## 方案

`@Overwrite` `WorldGenRegion.getChunk(int, int, ChunkStatus, boolean)`，原版逻辑中唯一改动：

将 `this.cache.get(x, z)` 包入 try-catch。catch `IllegalArgumentException` 后调用 `this.level.getChunk(x, z)`（`ServerLevel.getChunk`，不经过 `StaticCache2D`，不递归），成功则直接返回 chunk，失败则设置 `generationchunkholder = null` 落入原版 CrashReport。

## 改动范围

- 文件：`src/main/java/com/inf/farlands/mixin/WorldGenRegionMixin.java`
- 新增 `@Overwrite` 方法：`getChunk(int, int, ChunkStatus, boolean)`
- 新增 `@Shadow`：`cache`（`StaticCache2D<?>`）、`generatingStep`（`ChunkStep`）
- 其余 Mixin 方法不变

## 不改动

- `chunkstatus` 判空逻辑
- `getChunkIfPresentUnchecked` 逻辑
- CrashReport 生成逻辑
- `hasChunk` `@Overwrite`
- `getCurrentDifficultyAt` `@Overwrite`
- reflection 字段（`HAS_CHUNK_GS_FIELD` 等）保留不动
