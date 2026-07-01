# Inf's Farlands — 项目状态

**Last updated:** 2026-07-01

## 概述

Inf's Farlands 是一个 NeoForge 1.21.1 mod，在现代 Minecraft 中恢复 beta 1.7.3 风格的边境之地（Far Lands）地形异常。

**版本：** 1.0.0 | **协议：** MIT | **包名：** `com.inf.farlands`

## 核心功能

### 1. 边境之地恢复 ✅

| 维度 | 效果 | 说明 |
|---|---|---|
| 主世界 | 蜂窝状石墙、拉伸地形 | 从约 X/Z = 12,550,820 开始显现 |
| 下界 | 天花板/地板被打开，直通虚空 | 边境之地同时影响 Y 轴 |
| 末地 | 黑曜石柱群严重扭曲变形 | 末地噪声参数也受影响 |

**实现机制：**
- `@Overwrite` 替换 `PerlinNoise.getValue` ×2，移除 `wrap()` 调用
- 前 12 个八度 `inputFactor` 增长 ×2，后续八度 ×4（可配置）
- `@Inject PerlinNoise.wrap()` 作为后备，取消任何残余的折叠

### 2. 世界边界解除 ✅

- 蓝色边界墙消失，空气墙消失
- 世界边界扩展至 `Integer.MAX_VALUE`（可配置）
- `/farlands border set/get` 命令

### 3. 坐标限制解除 ✅

- 玩家可走到 33.5M，无回弹
- `absMoveTo` 钳制移除
- `Player.tick` X/Z clamp 移除
- `ServerGamePacketListenerImpl.clampHorizontal` 绕过
- `/farlands tp` 命令支持任意坐标

### 4. 极端坐标稳定性 ✅

- `EntitySectionStorage`：tailSet 替代 subSet，修复 Z 字段饱和导致实体查询遗漏
- `Aquifer`：含水层索引升级为 `long` 计算
- `BoundingBox`：`moved()` int 溢出返回 self
- `LayerLightSectionStorage`：光照 DataLayer null guard
- `WorldGenRegion`：`hasChunk` 溢出修复 + `getCurrentDifficultyAt` 安全 fallback
- `MineshaftPieces`：废弃矿井异常捕获

### 5. 配置系统 ✅

位于 `config/inf_farlands-common.toml`：

| 配置项 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `enableFarLands` | boolean | true | 设为 false 完全禁用边境之地 |
| `octaveAccelThreshold` | int | 12 | 此后八度开始加速（0-30） |
| `accelMultiplier` | double | 4.0 | 加速乘数（1.0-16.0） |
| `borderAbsoluteMax` | int | 2147483647 | 世界边界最大绝对尺寸 |

### 6. 数据包 — 噪声参数扩展 ✅

8 个噪声参数 JSON（覆盖原版，将八度数从 4-7 扩展到 16）：

**主世界：** `continentalness`, `erosion`, `cave_cheese`, `temperature`
**下界：** `soul_sand_layer`, `gravel`, `gravel_layer`, `vegetation`

### 7. 进度系统 ✅

| 进度 | 触发条件 | 类型 |
|---|---|---|
| 边境之地（root） | 任一维度 X/Z 达到 ±12,550,820 | task |
| 地底之伤 | 下界 X/Z 达到 ±12,550,820 | challenge |
| 寂静的终点 | 末地 X/Z 达到 ±12,550,820 | challenge |
| 边境之角 | X 和 Z 均达到 ±12,550,820 | challenge |

### 8. 测试命令 ✅

`/farlands test` — 7 项自动化测试，绿色 PASS / 红色 FAIL，测试完自动回原点。

## 兼容性

| Mod | 状态 | 备注 |
|---|---|---|
| Noisiumed 3.0.2-neoforge | ✅ 兼容 | 已测试 |
| C2ME 0.4.0-alpha.0.112 | ❌ 不兼容 | 两个 mod 都 @Overwrite 同一方法，Mixin 无仲裁机制 |

详细分析见 `doc/C2ME_COMPATIBILITY_REPORT.md`。

## 命令

| 命令 | 作用 |
|------|------|
| `/farlands` | 显示配置和边界信息 |
| `/farlands border set <size>` | 设置世界边界大小 |
| `/farlands border get` | 查看当前边界 |
| `/farlands tp <x> <y> <z>` | 无限制传送 |
| `/farlands dump` | 显示玩家坐标和边界详情 |
| `/farlands test` | 运行 7 项自动化集成测试 |
