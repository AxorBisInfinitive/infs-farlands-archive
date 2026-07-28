# 已知 Bug

**日期：** 2026-07-28

## axisY — Y 轴按需 section 加载

### 待修复

1. **人工光跨 chunk 不传播**
   - 现象：放置火把后同一 chunk 内光照正常，相邻 chunk 不受影响。chunk 边缘的火把却可以照亮相邻 chunk。
   - 根因：threeInt `BlockLightEngineMixin.propagateIncrease` 直接用 `dataLayer.set()` 写入光数据，绕过了 `setStoredLevel()`。`sectionsAffectedByLightUpdates` 没有被标记，客户端收不到 `ClientboundLightUpdatePacket`。
   - 尝试过的方案：`changedSections.add(nSec)` + `sectionsAffectedByLightUpdates.add(nSec)` — 无效，客户端仍未收到更新。
   - 影响：火把/灯笼等人工光源的视觉效果受限，但不影响方块亮度计算和生物生成。

2. **`doFill` 只生成 section Y=4**
   - 现象：窗口内 17 个 section 中只有 Y=4 有地形（64≤Y≤79），其余 16 个 section 全是空气。地下看不到方块。
   - 根因：`NoiseBasedChunkGeneratorFillMixin` 的 `processCellRange(4, 4)` 只生成一个 section 的地形，防止 3int Y 拓展时 OOM。
   - 影响：地表正常，地下空虚。

3. **非标准 Y 坐标时窗口渲染错位**
   - 现象：`getSectionYFromSectionIndex` 和 `getSectionIndexFromSectionY` 的 `@Overwrite` 在 interface default 方法上不生效。当前 Y=64~80 时 `windowMinY == getMinSection()` 侥幸对齐。
   - 影响：当前测试坐标无影响。移动到非标准 Y 时 section 渲染位置偏移 16 格倍数。

4. **窗口不感知 Y 坐标扩展**
   - 当 player Y 超出 ±2.14B 范围时，`sectionY - 8` 和 `getMinSection()` 差距极大，渲染完全错位。

### 不会修

- `ChunkAccess` 构造器 warning "Could not set level chunk sections, array length is 1 instead of 24"：已在 `ChunkAccessMixin` 中 `@Redirect` 吞噬。无害。
