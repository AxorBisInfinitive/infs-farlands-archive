# root3Int — 彻底消除 side-channel，BlockPos/SectionPos 纯 int 改造

## 目标

将 `BlockPos.asLong()` 和 `SectionPos.asLong()` 从"hash + side-channel 反查"改为"纯 hash"。`long packed` 仅作为 `Long2ObjectMap` 的 key，不再反解坐标。坐标从 `BlockPos`/`SectionPos` 自身的 `x/y/z` 字段读取。

**一句话**：`getX(packed)` 和 `SectionPos.x(packed)` 从系统中消失。`asLong()` 只是 hash，不可逆。

## 预期效果

| 指标 | 改造前 | 改造后 |
|------|--------|--------|
| Mixin 数量 | 47 | ~25 |
| `ConcurrentHashMap` side-channel | `blockLookup` 3.7M 实例，`sectionLookup` 数千 | **0** |
| `IntBlockPos` / `IntSectionPos` 对象 | 每 tick 创建数千 | **0** |
| TTL 清理 | 每 200 tick 遍历 CHM | **不存在** |
| `SectionPos.x(packed)` 开销 | CHM.get + Long 装箱 | **不存在**（调用方直接读字段） |
| 光照 race crash | 偶尔 | **不存在的概念** |
| GC 压力（CHM 膨胀） | 高峰 120MB | 0 |
| 33.5M 坐标限制 | 已消除 | 已消除（保持） |

## 调用点统计

| 调用类型 | 数量 | 改动方式 |
|----------|------|---------|
| `BlockPos.getX/getY/getZ(long)` | 32 | 逐点改为从持有方 BlockPos 读字段 |
| `SectionPos.x/y/z(long)` | 19 | 逐点改为从持有方 SectionPos 读字段 |
| `ChunkPos.getX/getZ(long)` | 12 | 改为 `chunk.x` / `chunk.z` |
| `FriendlyByteBuf` read/write BlockPos/SectionPos | 104 | 一次性改 4 个 Mixin 方法 |
| NBT BlockPos 序列化 | 17 | `NbtUtils.@Overwrite` 2 处 |
| **合计** | **184** | |

## 阶段 1：BlockPos 3int 化

### 1.1 `BlockPos.asLong()` 改为纯 hash

**文件**：`BlockPosMixin.java`

- 实例 `asLong()`：只调用 `HashUtil.hashPos(x, y, z)`，**不写 `blockLookup`**
- 静态 `asLong(int, int, int)`：同上

**验收**：`blockLookup` 不再有新条目写入。`asLong()` 返回值不再保证可逆。

### 1.2 追踪所有 `BlockPos.getX/getY/getZ(long)` 调用点

**范围**：原版 32 处调用。

对每个调用点：

1. 确认 `packed` 的来源——通常是从 `someMap.keySet()` 或 `BlockPos.asLong()` 返回
2. 如果调用方本身持有 `BlockPos` 对象，改为 `pos.getX()`（实例方法）
3. 如果调用方只持有 `long packed`——改为同时存储 `BlockPos` 对象，或改用 `IntBlockPos` 临时包装

一个遍历后这个 BlockPos 引用自然被持有，这样它就是个不持有真正坐标的对象。调用方的 `getX(packed)` 直接改为 `pos.x`。

**验收**：32 处全部覆盖。`BlockPos.getX(long)` 不再被任何原版代码调用（Mixin 可以保留 fallback 但标记 deprecated）。

### 1.3 `BlockPos.offset(long, Direction)` / `offset(long, dx, dy, dz)` 

**文件**：`BlockPosMixin.java`

这两个是静态方法，从 `packed` 解出坐标后做偏移再 pack。

- 保留，但内部从 `blockLookup` 查不到时就位掩码 fallback——和现在一样
- 或直接删，改为调用方用 `pos.offset(direction)` 实例方法

**验收**：编译通过，功能等价。

### 1.4 `MutableBlockPosMixin.asLong()`

**文件**：`MutableBlockPosMixin.java`

同 1.1——纯 hash，不写 side-channel。

**验收**：编译通过。

### 1.5 删 `HashUtil.blockLookup`

**文件**：`HashUtil.java`

- 删 `public static final Map<Long, IntBlockPos> blockLookup`
- `trimLookups` 中 `blockLookup.clear()` 行删掉

**验收**：编译通过，`blockLookup` 无引用。

## 阶段 2：SectionPos 3int 化

### 2.1 `SectionPos.asLong()` 改为纯 hash

**文件**：`SectionPosMixin.java`

同 1.1——只 hash，不写 `sectionLookup`。

**验收**：`sectionLookup` 不再有新条目写入。

### 2.2 追踪所有 `SectionPos.x/y/z(long)` 调用点

**范围**：原版 19 处。

处理方式和 1.2 相同——调用方改为从 `SectionPos` 对象读字段。

**高优先级**：

| 文件 | 方法 | 原因 |
|------|------|------|
| `LayerLightSectionStorage` | `updateSectionStatus`, `markSectionAndNeighborsAsAffected` | 光照引擎——当前 crash 来源 |
| `EntitySectionStorage` | `forEachAccessibleNonEmptySection`, `getChunkSections` | 实体碰撞——X-index 可回退原版 subSet |
| `SkyLightSectionStorage` | 数处 | 天空光照 |
| `SectionStorage` | `readColumn` | 数据加载 |

**验收**：19 处全部覆盖。TTL 清理不再被光照/实体系统依赖。

### 2.3 `SectionPos.offset(long)`

**文件**：`SectionPosMixin.java`

保留方法签名，内部从 hash 解坐标需要 `sectionLookup` fallback——但如果调用方改为传 `SectionPos` 对象，这个方法可删。

**验收**：所有 `offset` 调用方改为用 `SectionPos` 实例方法或直接算坐标。

### 2.4 `EntitySectionStorageMixin`

**文件**：`EntitySectionStorageMixin.java`

当前用 X-index 替代 subSet。改为纯 hash 后，subSet 恢复原版语义（数值连续性恢复没用——hash 仍然是随机的），X-index 仍需保留。

**验收**：功能不变，性能不变。

### 2.5 光照相关 Mixin 清理

| 文件 | 变更 |
|------|------|
| `LightEngineMixin` | `checkBlock` 不再需要 `blockLookup.put`。`getLightValue` 不再需要查 `blockLookup` 解 BlockPos——直接用参数。B 策略保留（`updateSectionStatus` 入口刷新 TTL——仍需 TTL） |
| `LayerLightSectionStorageMixin` | `getStoredLevel` / `setStoredLevel` 不再需要 `blockLookup.get` 反查——`levelPos` 的坐标直接从调用方传 |

**验收**：编译通过，光照功能正常。

## 阶段 3：序列化

### 3.1 `FriendlyByteBufMixin`

**文件**：`FriendlyByteBufMixin.java`

| 方法 | 改动 |
|------|------|
| `writeBlockPos` | `writeLong` → `writeInt x3` |
| `readBlockPos` | `readLong` → `readInt x3` → `new BlockPos(x,y,z)` |
| `writeSectionPos` | 同上 |
| `readSectionPos` | 同上 |

**验收**：客户端/服务端之间 BlockPos/SectionPos 传输正确。

### 3.2 NBT 序列化

**文件**：`NbtUtils` @Overwrite 或 Mixin

- `readBlockPos(CompoundTag)` → 改为读三个 int tag
- `writeBlockPos(CompoundTag, BlockPos)` → 改为写三个 int tag
- `SectionPos` 对应的 NBT 序列化同理

**验收**：存档读写正确。老存档的 long tag 需要兼容读取。

### 3.3 `BlockPos.STREAM_CODEC` / `SectionPos.STREAM_CODEC`

改为 3int codec。

**验收**：网络包编解码正确。

## 阶段 4：清理

### 4.1 删除的文件

| 文件 | 原因 |
|------|------|
| `IntBlockPos.java` | 不再需要 |
| `IntSectionPos.java` | 不再需要 |
| `PosKey.java` | 不再需要 |
| `SectionKey.java` | 不再需要 |

### 4.2 HashUtil 清理

- 删 `blockLookup` 字段
- 删 `sectionLookup` 字段（？——仍需要给 TTL 用）
- 如果 `sectionLookup` 完全消除→删 `trimLookups`、TTL 逻辑
- 保留 `hashPos` / `hashSection`（`asLong()` 需要）

### 4.3 InfFarlands 清理

- 删 `tickCounter`
- 删 `getServerTickCount()`
- 删 `TRIM_INTERVAL`
- 删 trimLookups 调用

### 4.4 可删/简化的 Mixin

| Mixin | 状态 |
|------|------|
| `BlockPosMixin` | 简化——只剩 `asLong()`（纯 hash），删掉 `getX/getY/getZ` @Overwrite |
| `MutableBlockPosMixin` | 简化——只剩 `asLong()` |
| `SectionPosMixin` | 简化——只剩 `asLong()`，删掉 `x/y/z/offset` 全部 @Overwrite |
| `ChunkPosMixin` | 简化——删 `getMinBlockX/getMinBlockZ` @Overwrite |
| `FriendlyByteBufMixin` | 保留——3int 序列化 |
| `EntitySectionStorageMixin` | 保留——X-index |
| `LightEngineMixin` | 保留——B 策略 refresh，但 `checkBlock` 简化 |
| `LayerLightSectionStorageMixin` | 简化——不需要反查 blockLookup |
| `ChunkHolderMixin` | 可删——网络包不再需要 section key 替换 |
| `ClientPacketListenerMixin` | 可删——极端坐标过滤逻辑简化 |

### 4.5 `mixins.json` 清理

移除已删的 Mixin 条目。

## 阶段 5：验收

### 5.1 正常坐标

- [ ] 构建通过
- [ ] 地形正常（beta 地形无退化）
- [ ] 实体移动/碰撞正常
- [ ] 光照正常（不崩、不暗、不闪）

### 5.2 极端坐标

- [ ] 33.5M+ 不崩
- [ ] 12.5M Far Lands 正常生成
- [ ] 2.1B 坐标正常移动
- [ ] 光照不崩

### 5.3 性能和内存

- [ ] 启动内存下降（没有 blockLookup/sectionLookup）
- [ ] 稳态内存下降
- [ ] spark profile 中 `ConcurrentHashMap.get` / `IntBlockPos` 等消失
- [ ] 无 TTL 相关 race crash

### 5.4 存档兼容

- [ ] 老存档（long NBT）正常读取
- [ ] 新存档写入 3int NBT
- [ ] 服务器重启后坐标不丢失
