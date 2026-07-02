# Feature skip boundary 分析

**日期：** 2026-07-02

## 背景

`ChunkGenerator.applyBiomeDecoration` 在 chunk 坐标超过 33,554,432
时直接 skips。但这个阈值是硬编码的。

## 推测

33,554,432 块坐标对应的 block 坐标为 536,870,912 —— 距离 INT_MAX
(2,147,483,647) 还很远。真正的溢出边界应该在 block ≈ 2,147,483,647
(块 ≈ 134,217,727) 附近。

可能只要 block 坐标离 INT_MAX 远一些就不会溢出。比如 chunk =
50,000,000（block = 800,000,000）就完全在 int 安全范围内。

## 待做

- 加一个配置项 `featureSkipBoundary`，默认值可调
- 用 `Config.borderAbsoluteMax` 替代或新增独立配置值
- 测试不同阈值下的性能和正确性
