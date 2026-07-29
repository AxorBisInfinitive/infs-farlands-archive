# 已知 Bug

**日期：** 2026-07-29（第 5 代 AI session 后更新）

## axisY — Y 轴按需 section 加载

### 待修复

1. **`doFill` 只生成 section Y=4**
   - 现象：窗口内 34 个 section 中只有 Y=4 有地形（64≤Y≤79），其余 section 全是空气。地下看不到方块。
   - 根因：`NoiseBasedChunkGeneratorFillMixin` 的 `processCellRange(4, 4)` 只生成一个 section 的地形，防止 3int Y 拓展时 OOM。
   - 影响：地表正常，地下空虚。

### 已修复 ✅

2. **人工光跨 chunk 不传播**（2026-07-29，第 5 代 session 前）
   - 根因一：`BlockLightEngineMixin.propagateIncrease/Decrease` 用 `dataLayer.set()` 直写 DataLayer，绕过了 `setStoredLevel()`。
   - 根因二：`LayerLightSectionStorageMixin.setStoredLevel` 缺失 `SectionPos.aroundAndAtBlockPos()` → `sectionsAffectedByLightUpdates` 从未标记 → 客户端不生成 `ClientboundLightUpdatePacket`。
   - 修复：`propagateIncrease/Decrease` 改用 `storageSetStoredLevel()` 反射调用；`setStoredLevel` 补回 affected 标记。

3. **非标准 Y 坐标 section 渲染偏移**（2026-07-29，第 5 代 session 前）
   - 修复方案：ViewArea Y 轴 floorMod 环绕 + 34 section 窗口 + `ClientPacketListenerMixin` 修复 `enableChunkLight` 的 sectionY 计算。

4. **Y 重发包光数据开销**（2026-07-29，第 5 代 session 前）
   - 移除 `InfFarlands.onServerTick` 的 Y 重发包逻辑。

5. **全局 section 遍历在 ±2.14B 下 OOM/无限循环**（2026-07-29，第 5 代 session）
   - 16 处崩溃点：ChunkHolder、UpgradeData、ChunkSerializer 内存爆炸，ClientPacketListener、SectionStorage、PoiManager、BlendingData CPU 无限循环。
   - 修复：`LevelHeightAccessorMixin` 加 `getMinSection()`/`getMaxSection()` @Overwrite。非 ChunkAccess 返回维度默认值（-4/20），ChunkAccess 返回窗口相对值。详见 `doc/y_214b_risks.md`。

6. **ChunkMapMixin window 夹紧阻止 ±2.14B 窗口展开**（2026-07-29，第 5 代 session）
   - 根因：`onMarkChunkPendingToSend` 中 `Math.max(chunk.getMinSection(), ...)` 和 `Math.min(chunk.getMaxSection()-1, ...)` 将窗口夹紧到 chunk 默认窗口（1 section），±2.14B 时 window 无法扩展到 134M。
   - 修复：去除夹紧，直接用 `playerSectionY ± 17`。

7. **ClientPacketListener 在 ±2.14B 遍历错误 section 范围**（2026-07-29，第 5 代 session）
   - `handleChunksBiomes` 遍历 `level.getMinSection..getMaxSection` 标 dirty，±2.14B 时漏标 Y=134M section。
   - `handleForgetLevelChunk` 先 drop 再 `queueLightRemoval`，chunk 已删无法获取 section 信息。
   - 修复：`handleChunksBiomes` 改遍历 chunk 窗口 sections；`handleForgetLevelChunk` 在 drop 前捕获 sectionYs 再传入 lambda。

8. **ThreadedLevelLightEngine.updateChunkStatus 在 ±2.14B 光照数据泄漏**（2026-07-29，第 5 代 session）
   - 卸载时遍历世界 min/max section（-4..19），漏清 Y=134M section 的光照。
   - 修复：`getChunkForLighting` 查 chunk 实际 sections，反射调用 LevelLightEngine 的 Direct 方法。每次新建 Field + setAccessible 匹配 SkyLightEngineMixin 已验证模式。

9. **ChunkSerializer 持久化 redirect 数组范围错误**（2026-07-29，第 5 代 session）
   - `redirectGetSections` 用 `chunk.getMinSection()` 建数组。Plan A 后 LevelChunk 返回 `windowMinY`。构造期窗口 1 section，数组只有 1 元素，vanilla 写循环只保存 sectionY=-4 的方块数据。
   - 修复：数组覆盖 `max(窗口范围, level 范围)`。同时 read 端 `getByte("Y")` 兼容 `getInt("Y")`。

10. **SectionStorage 在 ±2.14B 持久化缺失**（2026-07-29，第 5 代 session）
    - `writeColumn`/`readColumn`/`flush` 遍历世界 min/max section 而非实际存储 key。±2.14B 时 Y=134M 的 POI 数据不保存/不加载。
    - `readColumn` NBT 分支只存入 NBT 中有 key 的 section，缺失 section 在 storage 里无条目 → `getOrLoad` crash。
    - 修复：`writeColumn`/`flush` 遍历 `storage.keySet()` 过滤 chunk。`readColumn` 先初始化世界范围全部 `Optional.empty()`，再用 NBT 数据覆盖。

11. **ChunkSerializer ±2.14B 持久化缺失 + OOM 防护**（2026-07-29，第 5 代 session）
    - redirect 在窗口与光照范围无交集时分配 1GB 数组。±2.14B 地形数据无法保存。
    - 修复：无交集时返回空数组（0 字节）。`@Inject RETURN` 追加窗口 section（含 block/blome/light），`putInt("Y")` 存储。read 端 `@Inject RETURN` 补读 `getInt("Y")` section 放入 allSections + buildWindow。Overworld 透明（窗口在光照范围内，追加 0）。

### 不会修

- `ChunkAccess` 构造器 warning "Could not set level chunk sections, array length is 1 instead of 24"：已在 `ChunkAccessMixin` 中 `@Redirect` 吞噬。无害。

### 未处理（已知，未在本次 session 处理）

- **地下群系生成在地表**：滴水石锥洞穴、繁茂洞穴等地表可见。
- **结构生成未适配**：试炼密室等结构在虚空可见、spawner block entity 位置与方块状态不匹配。
