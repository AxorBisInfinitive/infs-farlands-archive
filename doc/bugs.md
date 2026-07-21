# 已知 Bug

**日期：** 2026-07-21

## 重进世界后被回弹到 30M

✅ 已修复。`Entity.load()` 中 `Mth.clamp` 钳制 X/Z 到 ±30M，通过 `EntityMixin` `@Redirect` 跳过。

## 世界边界处区块透明

紧挨世界边界的区块客户端不渲染最外圈方块。原版 bug，非本 mod 引入。尝试了 ticket 范围扩展和 occlusion graph viewDistance 扩展均无效。不修。

## 生物寻路崩溃

✅ 已修复。`PathNavigationRegion` 在 2.14B 坐标处因 `BlockPos.offset(24)` int 溢出导致 `NegativeArraySizeException`。通过 `PathNavigationMixin` `@Inject cancellable` 在 `GroundPathNavigation.createPath` 中阈值跳过。

## 光照全暗

✅ 已改善。`LayerLightSectionStorage.getStoredLevel` 在 2.14B 处 DataLayer 为 null 时返回 15（最大亮度）而非 0。视觉上全亮但不准确。

## 高坐标下玩家碰撞客户端抖动

|x| → inf 时，向 x+ 方向移动撞到方块，客户端出现位置抖动（正负端皆有，仅限高坐标）。z 方向同理。服务端位置正常。

## 边境之地地形不完全符合预期

部分坐标下地形形状与 beta 1.7.3 不完全一致。完整复刻需翻 beta 1.7.3 源码对比噪声算法差异。观感问题，非功能性 bug。

# 已知限制

- 33,554,432 以上所有地物（矿石、树木、花草等）默认禁用以防止性能问题和崩溃。可通过 `featureSkipBoundary` 配置放宽。
- 33,554,432 以上默认不生成生物。
- 33,554,432 以上默认没有矿井等结构。
- 边界区块外圈透明（原版 bug，未修复）。
- C2ME 0.4.0 不可调和 — `c2me-opts-math` 的 `@Overwrite getValue` 与 Far Lands 冲突，11 种方案全败。详见 `doc/C2ME_COMPATIBILITY_REPORT.md`。
