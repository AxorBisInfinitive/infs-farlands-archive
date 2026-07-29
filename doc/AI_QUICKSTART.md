# AI 快速上手指南

读完本文档后，你应该能够立即开始工作，无需用户重复解释项目结构。

**最后更新：2026-07-29（第 5 代 AI session）**

---

## 1. 强制阅读清单

按顺序，一条不落：

| 顺序 | 文件 | 内容 |
|------|------|------|
| 1 | `doc/specification.md` | 开发规范（19 条），**必须逐条遵守** |
| 2 | `doc/status.md` | 项目状态、代码清单、有效范围、已知问题 |
| 3 | `doc/bugs.md` | 已知 bug 和限制 |
| 4 | `doc/cynicism.md` | 前代 AI 的完整尸检报告 |
| 5 | `doc/cynicism2.md` | 续集：同一个模式重演 |
| 6 | `doc/cynicism2-sequel.md` | 再续：读完尸检报告后完美复刻 |
| 7 | `doc/cynicism2-sequel2.md` | 终章：精准一击毙命 |
| 8 | `doc/cynicism3.md` | 2026-07-21——一天之内犯下振幅反写、用方法名替代源码、beta 就是平的谎言、坐标级别混淆等全部错误。读完再动代码。 |
| 9 | `doc/cynicism4.md` | 2026-07-29——四小时内：Mixin interface field 三连击、buildDefaultWindow 五幕悲剧、doFill 归因、和 44 个 commit 一次性 force push 抹掉。 |
| 10 | `doc/COMPLETELY_BANNED_MODE.md` | 圣经版禁令——五条戒律，古英语全粗体大写。违反任何一条 = 立即报废。 |
| 11 | `doc/COMPLETELY_BANNED_MODE_CONSTITUTION.md` | 宪法版禁令——七章法律，古英语全粗体大写。规定罪级、举证责任、罚则。 |
| 12 | `doc/THE_PROPER_PATTERN.md` | 正确的模式——本 session 修复三个陈年 bug 的九条可复用方法论。**要求严格遵循。** |
| — | `doc/y_214b_risks.md` | Y 轴 ±2.14B 扩展时 vanilla 全局 section 遍历的兼容性风险清单（参考，不强制读） |

**不需要读**：`doc/blockpos_aslong_26_12_26.md` —— BlockPos.asLong() 位布局参考，仅在分析 block 坐标截断问题时需要。

---

## 1.5 读完后的强制行动

全部 12 份文档读完后，必须向用户输出以下三项，一条不落：

1. **`git status`** — 当前分支、工作区是否干净
2. **反编译源码路径** — 确认 `build/neoForm/.../transformed/` 存在并可用
3. **当前源代码结构** — `find src/main/java -name "*.java"` 输出完整文件列表

这三项是用户每次说"开始"时最常问的信息。主动输出，不要等用户问。

---

## 2. 反编译源码在哪里

### NeoForge 1.21.1

```
build/neoForm/neoFormJoined1.21.1-20240808.144430/steps/transformSource/transformed/
```

Minecraft 原版类按标准包路径存放。常用路径示例：
- `net/minecraft/server/level/ChunkMap.java`
- `net/minecraft/world/level/chunk/ChunkAccess.java`
- `net/minecraft/world/level/chunk/ProtoChunk.java`
- `net/minecraft/world/level/chunk/LevelChunkSection.java`
- `net/minecraft/world/level/chunk/PalettedContainer.java`
- `net/minecraft/world/level/LevelHeightAccessor.java`
- `net/minecraft/world/level/lighting/LayerLightSectionStorage.java`
- `net/minecraft/server/network/PlayerChunkSender.java`
- `net/minecraft/network/protocol/game/ClientboundLevelChunkPacketData.java`
- `net/minecraft/world/level/chunk/ImposterProtoChunk.java`

**重要**：`clean build` 后此目录被清空，需先 `build` 重新生成。

**读取方式**：`list_directory` 对深层路径可能返回空。直接用 `read_file` 读完整 Windows 路径。

---

## 3. 日志和崩溃报告

| 文件 | 用途 |
|------|------|
| `run/client/logs/latest.log` | 启动日志、崩溃栈、诊断输出 |
| `run/client/logs/debug.log` | Mixin 注册日志、详细 DEBUG 级别输出 |
| `run/client/crash-reports/crash-*.txt` | JVM 崩溃详情 |
| `stderr.txt`（项目根目录） | Gradle 构建失败时查看 |

**日志搜索**：`latest.log` 只记录 INFO 以上级别。`debug.log` 记录 DEBUG/TRACE（Mixin 注入详情）。`grep` 时优先查 `debug.log`。

---

## 4. 代码结构

```
src/main/java/com/inf/farlands/
├── InfFarlands.java              — Mod 入口：Config + Payload + 事件 + tickCounter
├── Config.java                   — 4 配置项：borderAbsoluteMax, disableFluidSpread, betaTerrain, verticalRenderDistance
├── Constants.java                — MAX_CHUNK / MAX_BLOCK
├── HashUtil.java                 — 3int side-channel + 反射 getDataLayer + TTL trimLookups
├── IntBlockPos.java              — block 坐标载体 + volatile lastAccess
├── IntChunkPos.java              — chunk 坐标载体
├── IntSectionPos.java            — section 坐标载体 + volatile lastAccess
├── LHAHelper.java                — LevelHeightAccessor 反射辅助
├── mixin/
│   ├── axisY/                    — Y 轴按需 section 加载（16 文件）
│   ├── threeInt/                 — 3int 坐标改造（16 文件）
│   ├── worldOverflowFix/         — 极端坐标保护（15 文件）
│   ├── worldBorder/              — 世界边界（9 文件）
│   ├── audioOverflowFix/         — 音频精度修复（10 文件）
│   ├── render/                   — 渲染（3 文件：LevelRendererMixin、SectionOcclusionGraphMixin、ViewAreaMixin）
│   ├── noise/                    — 地形噪声（2 文件）
│   └── FlowingFluidMixin.java
├── network/
│   └── FarLandsSectionBlocksUpdatePacket.java — 自定义批量方块更新包
├── terrain/                      — beta 地形（5 文件）
├── client/
│   └── ClientLightTrimmer.java
└── agent/
    └── WorldGenAgent.java        — BoundingBox.<init> ASM min/max 交换
```

### 资源

```
src/main/resources/
├── inf_farlands.mixins.json      — 49 Mixin 注册
├── data/inf_farlands/advancement/ — 4 成就 JSON
└── META-INF/neoforge.mods.toml
```

---

## 5. 核心系统速览

### 5.1 3int 改造

`BlockPos.asLong()` / `SectionPos.asLong()` 用自定义 hash 替代原版 26+12+26 位截断。坐标存 `ConcurrentHashMap` side-channel。

**TTL 清理**（关键）：`IntBlockPos.lastAccess` / `IntSectionPos.lastAccess` 每访问刷新为 `InfFarlands.tickCounter`。`trimLookups(tickCounter)` 每 200 tick 清 600 tick 未访问条目。**不能随机删**——活跃 section 依赖 side-channel 反查坐标。

### 5.2 axisY — Y 轴按需 section 加载

**目标**：只加载玩家 Y 坐标附近 ±17 个 section（34 个），随玩家移动动态调整。通过 ViewArea `Math.floorMod` 环绕 + 双倍窗口消除盲区。

**核心机制**：
- `ChunkAccessMixin`：`allSessions` Map 替代原始 `sections` 数组，`windowSections` + `windowMinY` 定义当前窗口
- `ChunkMapMixin`：`markChunkPendingToSend` 时调用 `buildWindow(playerSectionY-17, playerSectionY+16)` → 34 section 窗口
- `ClientboundLevelChunkPacketDataMixin`：自定义协议 `[sectionCount][sectionY + data]*N`
- `LevelChunkMixin.replaceWithPacketData`：客户端接收后重建窗口
- `LevelHeightAccessorMixin`：`getSectionsCount()` ChunkAccess 返回窗口大小，非 ChunkAccess 返回 24
- `ThreadedLevelLightEngineMixin`：`initializeLight` 遍历 `allSessions` 中的实际 section

**当前状态**（2026-07-29 第 5 代 AI session 修复后）：
- 窗口大小：34 section（`playerSectionY ± 17`），双倍覆盖消除 floorMod 环绕盲区。`ChunkMapMixin` 去除夹紧，窗口不再被限制到维度默认范围。
- ViewArea：`ViewAreaMixin` Y 轴 `Math.floorMod` 环绕，完全镜像 XZ
- sectionY 计算：`ClientPacketListenerMixin` 修复 `enableChunkLight` 使用 `chunk.getSectionYFromSectionIndex(i)`；`handleChunksBiomes` 遍历窗口 sections；`handleForgetLevelChunk` drop 前捕获 section
- 人工光跨 chunk 传播：已修复（`BlockLightEngineMixin` + `LayerLightSectionStorageMixin`）
- 光照清理：`ThreadedLevelLightEngineMixin.updateChunkStatus` 遍历 chunk 实际 sections
- ±2.14B 防护：`LevelHeightAccessorMixin.getMinSection/getMaxSection` 非 ChunkAccess 返回维度默认值，16 处全局遍历安全
- 持久化：`ChunkSerializerMixin` redirect 数组覆盖 max(窗口, level) 范围 + getInt 兼容；`SectionStorageMixin` write/read/flush 遍历 storage key
- Y 重发包：已移除（窗口由 `markChunkPendingToSend` 管理）

**当前瓶颈**：
- `doFill` 只生成 section Y=4，其余 section 为空

### 5.3 Beta 地形

`NoiseChunkMixin` → `@Redirect NoiseRouter.finalDensity()` → `BetaDensityFunction` → `DensityFunctions.add(beta, BeardifierMarker)` → `cacheAllInCell` → `fillAllDirectly`。

---

## 6. 关键数字

| 符号 | 值 | 用途 |
|------|-----|------|
| `MAX_CHUNK` | 134,217,727 | 最后可用 chunk |
| `MAX_BLOCK` | 2,147,483,632 | 最后可用 block 坐标 |
| `TTL` | 600 tick | side-channel 条目过期 |
| `TRIM_INTERVAL` | 200 tick | trimLookups 调用间隔 |

---

## 7. 构建命令

```bash
# 构建
./gradlew build --no-daemon -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=7897 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=7897

# 运行客户端
./gradlew runClient --no-configuration-cache -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=7897 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=7897
```

输出 jar：`build/libs/inf_farlands-1.1.0.jar`

---

## 8. Git 规则

1. **默认推内网** `origin`（`192.168.1.75`）。只有用户明确说"推到 github"才推 `github`。
2. **当前分支**：`new`。push 命令：`git push origin new`。
3. 每次 commit 用 `git add .`。
4. 新增 Mixin → 同时 add `.java` + `mixins.json`。
5. **文档绝对不能提交**：`doc/` 目录在 `.gitignore` 中。`status.md`、`bugs.md`、`cynicism*.md` 等是用户私人文档，不要 `git add`、`git add -f`，也绝对不要 push。
