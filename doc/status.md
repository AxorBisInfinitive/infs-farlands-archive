# Inf's Farlands — 项目状态

**Last updated:** 2026-07-02

## 概述

Inf's Farlands 是一个 NeoForge 1.21.1 mod，在现代 Minecraft 中恢复 beta 1.7.3 风格的边境之地（Far Lands）地形异常。

**版本：** 1.0.0 | **协议：** MIT | **包名：** `com.inf.farlands` | **仓库：** `ssh://inf@192.168.1.75/home/inf/inf_farlands/inf_farlands.git`

## 有效范围

| 范围 | 地形 | 实体 | 光照 | 方块操作 | 渲染 |
|---|---|---|---|---|---|
| 0–33.5M | ✅ | ✅ | ✅ | ✅ | ✅ |
| 33.5M–2.14B | ✅ | ❌ | ❌ | ❌ | ✅ |
| 2.14B | 💥 | — | — | — | — |

- 33.5M 是 `BlockPos.asLong()` packed long 截断线，硬件极限，不可修改
- 2.14B 是 `StaticCache2D` 跨任务缓存边界崩溃，根因已确认但仍待修复
- 详细分析见 `doc/result.md` 和 `doc/crash_2.14b_surface_generation.md`

## 代码清单

### Mixin (14)

| 文件 | 目标 | 方式 | 作用 |
|---|---|---|---|
| `PerlinNoiseMixin` | `PerlinNoise` | `@Overwrite` ×2 + `@Inject` | 边境之地噪声 |
| `WorldBorderMixin` | `WorldBorder` | `@Inject` | 边界扩展到 INT_MAX |
| `MinecraftServerMixin` | `MinecraftServer` | `@Overwrite` | `getAbsoluteMaxWorldSize` → 配置 |
| `PlayerMixin` | `Player` | `@Redirect` ×2 | 移除 X/Z clamp |
| `EntityMixin` | `Entity` | `@Overwrite` | `absMoveTo` 去钳制 |
| `ServerGamePacketListenerImplMixin` | `ServerGamePacketListenerImpl` | `@Inject cancellable` | 绕过 `clampHorizontal` |
| `AquiferMixin` | `Aquifer.NoiseBasedAquifer` | `@Overwrite` | long 索引防溢出 |
| `WorldGenRegionMixin` | `WorldGenRegion` | `@Overwrite` ×2 | `hasChunk` long 溢出修复 + `getCurrentDifficultyAt` fallback |
| `MineshaftPiecesMixin` | `MineshaftPieces$MineShaftPiece` | `@Overwrite` | 矿井极端坐标异常捕获 |
| `BoundingBoxMixin` | `BoundingBox` | `@Inject cancellable` | `moved()` 溢出返回 self |
| `LayerLightSectionStorageMixin` | `LayerLightSectionStorage` | `@Overwrite` ×2 | 光照 DataLayer null guard |
| `EntitySectionStorageMixin` | `EntitySectionStorage` | `@Overwrite` + `@Redirect` | tailSet 替代 subSet + safeSubSet |
| `LevelBoundsMixin` | `Level` | `@Overwrite` | `isInWorldBoundsHorizontal` 30M→配置 |
| `ForceLoadCommandMixin` | `ForceLoadCommand` | `@ModifyConstant` ×2 | `/forceload` 30M→配置 |

### Agent (1)

| 文件 | 目标 | 方式 | 作用 |
|---|---|---|---|
| `WorldGenAgent` → `BoundingBoxTransformer` | `BoundingBox.<init>` | ASM visitCode 交换 | 交换颠倒的 min/max 坐标 |

### 其他

| 文件 | 作用 |
|---|---|
| `InfFarlands.java` | Mod 入口，注册 Config |
| `Config.java` | 4 个配置项 |
| `FarlandsCommand.java` | `/farlands` 全套命令 + 7 项测试 |

## 命令

| 命令 | 作用 |
|---|---|
| `/farlands` | 显示配置和边界信息 |
| `/farlands border set <size>` | 设置世界边界大小 |
| `/farlands border get` | 查看当前边界 |
| `/farlands tp <x> <y> <z>` | 无限制传送 |
| `/farlands dump` | 显示玩家坐标和边界详情 |
| `/farlands test` | 运行 7 项自动化集成测试 |

## 兼容性

| Mod | 状态 | 备注 |
|---|---|---|
| Noisiumed 3.0.2-neoforge | ✅ 兼容 | 已测试 |
| C2ME 0.4.0-alpha.0.112 | ❌ 不兼容 | 两个 mod 都 @Overwrite 同一方法 |

## 文档

| 文件 | 内容 |
|---|---|
| `doc/status.md` | 本文件 |
| `doc/result.md` | 2.14B 崩溃完整分析 |
| `doc/crash_2.14b_surface_generation.md` | 初步崩溃报告 |
| `doc/C2ME_COMPATIBILITY_REPORT.md` | C2ME 兼容性分析 |
| `specification.md` | 开发规范 |

## 已知问题

1. **33.5M+** — `BlockPos.asLong()` 截断，block-level 操作全部失效。202 处引用，65 个文件。硬件极限，不可修改。
2. **2.14B** — `StaticCache2D` 跨任务缓存边界崩溃。`STRUCTURE_REFERENCES` 阶段。根因已确认，待修复。
3. **C2ME 不兼容** — 双方 `@Overwrite` 同一方法，Mixin 无优先级仲裁。
