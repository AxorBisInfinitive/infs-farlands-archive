# AI 快速上手指南

读完本文档后，你应该能够立即开始工作，无需用户重复解释项目结构。

---

## 1. 强制阅读清单

按顺序，一条不落：

| 顺序 | 文件 | 内容 |
|------|------|------|
| 1 | `doc/specification.md` | 开发规范（15 条），**必须逐条遵守** |
| 2 | `doc/status.md` | 项目状态、代码清单、有效范围、已知问题 |
| 3 | `doc/bugs.md` | 已知 bug 和限制 |
| 4 | `doc/cynicism.md` | 前代 AI 的完整尸检报告——**必须读完才能动代码** |
| 5 | `doc/cynicism2.md` | 续集：同一个模式重演 |
| 6 | `doc/cynicism2-sequel.md` | 再续：读完尸检报告后完美复刻 |
| 7 | `doc/cynicism2-sequel2.md` | 终章：精准一击毙命 |

这四篇 `cynicism*.md` 不是消遣读物。它们记录了多次灾难性失败的完整因果链。读完它们再动手——如果你跳过它们，你会在前 30 分钟内把其中至少一章重演一遍。

不需要读 `doc/blockpos_aslong_26_12_26.md` — 那是 BlockPos.asLong() 位布局参考文档，仅在分析 block 坐标截断问题时需要。

---

## 2. 反编译源码在哪里

NeoForge 1.21.1 的反编译源码在：

```
build/neoForm/neoFormJoined1.21.1-20240808.144430/steps/transformSource/transformed/
```

Minecraft 原版类按标准包路径存放，例如：
- `net/minecraft/server/level/WorldGenRegion.java`
- `net/minecraft/world/level/chunk/ChunkGenerator.java`
- `net/minecraft/world/level/levelgen/NoiseChunk.java`
- `net/minecraft/world/level/levelgen/DensityFunction.java`

**重要**：`clean build` 后此目录会被清空，需要先跑一次完整的 `build` 才会重新生成。

**读取方式**：`read_file` 时使用 Windows 反斜杠路径。`list_directory` 对深层路径可能返回空，但文件实际存在，直接用 `read_file` 即可。

NeoForge 注入的类（如 `GenerationChunkHolder`、`ChunkStep`）也在同一个目录下。

### Beta 1.7.3 参考源码

```
repos/mc_b1.7.3_release/1.7.3-LTS/src/minecraft/net/minecraft/src/
```

平铺单包，无泛型无 lambda。关键地形文件：
- `NoiseGeneratorOctaves.java` — 八度叠加（频率 ×1/2，振幅 ×2）
- `NoiseGeneratorPerlin.java` — 3D Perlin 原子，`(int)` 截断产生 Far Lands  
- `ChunkProviderGenerate.java` — 地形入口，`func_4061_a` + `generateTerrain`

---

## 3. 日志文件在哪里

| 文件 | 路径 | 用途 |
|------|------|------|
| 一般日志 | `run/client/logs/latest.log` | 启动日志、崩溃栈 |
| 调试日志 | `run/client/logs/debug.log` | Mixin 注册日志、详细错误 |
| 崩溃报告 | `run/client/crash-reports/crash-*.txt` | JVM 崩溃详情 |
| Gradle 日志 | 项目根目录 `stderr.txt`、`the_log.txt` | 构建失败时查看 |

---

## 4. 代码结构

### 目录

```
src/main/java/com/inf/farlands/
├── InfFarlands.java              — Mod 入口，config + payload + 事件监听
├── Config.java                   — 3 个配置项（betaTerrain, borderAbsoluteMax）
├── FarlandsCommand.java          — /farlands 命令
├── FarLandsConstants.java        — MAX_CHUNK=134_217_726, MAX_BLOCK
├── HashUtil.java                 — 3int side-channel hash + TTL 清理
├── IntBlockPos.java              — block 坐标载体 + lastAccess 标记
├── IntSectionPos.java            — section 坐标载体 + lastAccess 标记
├── PosKey.java / SectionKey.java — side-channel key records
├── BiomeNoiseFlag.java           — ThreadLocal 标记（已删除）
├── mixin/                        — 44 个 Mixin（见 status.md 完整清单）
│   ├── BlockPosMixin             — asLong hash 3int 改造
│   ├── SectionPosMixin           — asLong hash + x/y/z 解析 + TTL 访问标记
│   ├── PerlinNoiseMixin          — Far Lands 噪声加速（已删除，被 betaTerrain 替代）
│   ├── NoiseChunkMixin           — @Redirect finalDensity → BetaDensityFunction
│   ├── NoiseBasedChunkGeneratorMixin — spawnOriginalMobs skip + chunk ThreadLocal
│   ├── SoundEngineMixin          — listener-relative 音频
│   ├── ListenerMixin             — listener 原点化
│   ├── ClientPacketListenerMixin — 极端坐标 block update 过滤
│   ├── LevelBoundsMixin          — isInWorldBoundsHorizontal 扩展
│   ├── VoxelShapeMixin           — 自适应浮点 epsilon
│   └── ...                       — 其他
└── terrain/                      — beta 地形引擎
    ├── BetaTerrain.java          — 单例 + seed 初始化 + ThreadLocal chunk
    ├── BetaTerrainNoise.java     — 5 通道 ImprovedNoise 八度叠加
    ├── BetaTerrainFormula.java   — func_4061_a 移植
    └── BetaDensityFunction.java  — DensityFunction.SimpleFunction 实现
```

### 资源

```
src/main/resources/
├── inf_farlands.mixins.json      — 44 Mixin 注册
├── data/inf_farlands/advancement/ — 4 个成就 JSON
├── pack.mcmeta
└── META-INF/neoforge.mods.toml
```

---

## 5. 核心系统

### 5.1 3int 改造

`BlockPos.asLong()` 和 `SectionPos.asLong()` 使用自定义 hash 替代原版 26+12+26 位截断。坐标通过 `HashUtil.blockLookup` / `sectionLookup`（ConcurrentHashMap）存储 side-channel 映射。

**TTL 清理机制**（2026-07-21 新增）：`IntBlockPos.lastAccess` / `IntSectionPos.lastAccess` 记录访问时间戳。`HashUtil.trimLookups(tickCounter)` 每 200 tick 清理 600 tick 内未访问的条目。避免之前随机删一半导致光照引擎崩溃。

### 5.2 Beta 地形（2026-07-21 新增）

配置项 `betaTerrain`（默认 true）启用。开关在 `NoiseChunkMixin` → `@Redirect NoiRouter.finalDensity()` → `BetaDensityFunction` → `DensityFunctions.add(beta, BeardifierMarker)` → `cacheAllInCell` → `fillAllDirectly`（cell 级计算）。

噪声引擎：
- `BetaTerrainNoise`：5 通道 ImprovedNoise，八度叠加公式 `/ freq`（振幅 = 1/freq = 2^octave，低频大振幅）
- `BetaTerrainFormula`：移植 `func_4061_a`，cell 坐标（block/4, block/8），tFactor 含温度噪声 + biome 因子 + 基线
- 高度缩放：`heightScale = 256 / 65536`（固定 256 格，不随世界高度变化）

### 5.3 音频（2026-07-21 新增）

`SoundEngineMixin` + `ListenerMixin`：音源坐标转为 listener-relative，listener 移到原点。实体声音走 `EntityMixin` / `PlayerMixin` → `ClientboundSoundEntityPacket`（避 int 溢出）。6 个 `*SoundInstanceMixin` 修复 `(double)((float)entity.getX())` 精度损失。

### 5.4 碰撞（2026-07-21 新增）

`VoxelShapeMixin`：`collideX` 中 6 个 `findIndex` 调用的 `1.0E-7` epsilon 替换为自适应 `Math.max(1.0E-7, Math.ulp(base))`。

---

## 6. 构建命令

```bash
./gradlew build --no-daemon -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=7897 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=7897
```

输出 jar：`build/libs/inf_farlands-1.0.2.jar`

**不要用 `clean build`** 除非必要——它会清空反编译源码目录。

运行客户端：
```bash
./gradlew runClient --no-configuration-cache -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=7897 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=7897
```

---

## 7. Git 规则

- **默认推送到内网服务器** `origin`（`192.168.1.75`），不推 `github`。只有用户明确说"推到 github"时才推。
- **每次 commit 用 `git add .`**（规范 #9），不能用精确文件名
- 新增 Mixin → 同时 add `.java` + `mixins.json`
- Config 加字段 → 同时 add `Config.java` + 所有引用该字段的文件
- 一行完成：`git add . && GIT_EDITOR=true git commit -m "..." && git push origin master`
