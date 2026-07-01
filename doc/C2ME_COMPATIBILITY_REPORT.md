# Far Lands 与 C2ME 兼容性技术报告

## 项目信息

- **Mod 名称**：Inf's Farlands
- **Mod ID**：`inf_farlands`
- **Minecraft 版本**：1.21.1
- **Mod 平台**：NeoForge 21.1.234
- **关键目标类**：`net.minecraft.world.level.levelgen.synth.PerlinNoise`
- **报告日期**：2026-06-29

---

## 1. 概述

Inf's Farlands 通过 Mixin 拦截 `PerlinNoise.wrap()` 来恢复远地地形。该 Mixin 在单独加载时工作正常，但与 C2ME（Concurrent Chunk Management Engine）的 `c2me-opts-math` 模块存在**不可调和的冲突**，导致 Far Lands 无法生成。

本报告详细分析了冲突的根源、所有尝试过的解决路径及其失败原因，并给出了已知兼容和不兼容的 mod 列表。

---

## 2. Far Lands 的实现原理

### 2.1 Mojang 的"修复"

自 Minecraft 1.18 起，Mojang 在 `PerlinNoise` 中添加了坐标精度截断方法：

```java
// net.minecraft.world.level.levelgen.synth.PerlinNoise
public static double wrap(double value) {
    return value - (double)Mth.lfloor(value / 3.3554432E7 + 0.5) * 3.3554432E7;
}
```

该方法被 `PerlinNoise.getValue()` 在每次噪声采样前调用，将大坐标"折叠"回小区间，防止浮点精度不足时噪声溢出。副作用是：在 x ≈ ±12,550,820 处地形不再变化——即 Far Lands 被消除。

### 2.2 我们的修复

```java
// com.inf.farlands.mixin.PerlinNoiseMixin
@Mixin(PerlinNoise.class)
public class PerlinNoiseMixin {

    @Inject(method = "wrap", at = @At("TAIL"), cancellable = true)
    private static void undoFarlandsPatch(double value, CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(value);
    }
}
```

在 `wrap()` 方法末尾截断返回值，用原始坐标替换截断后的坐标。效果等价于完全移除 `wrap()` 调用。

### 2.3 依赖的 Mixin 配置

```json
{
  "required": true,
  "package": "com.inf.farlands.mixin",
  "compatibilityLevel": "JAVA_21",
  "mixins": ["PerlinNoiseMixin"],
  "injectors": {
    "defaultRequire": 1
  }
}
```

### 2.4 验证方法

**单独加载本 mod（无 C2ME）时**：
```
/build.gradle 中依赖仅包含 net.neoforged:neoforge
./gradlew runClient
游戏内执行: /tp 12550820 ~ 0
预期: 远地蜂巢墙/高墙地形出现
结果: ✅ 通过
```

**与 Noisiumed 3.0.2-neoforge 共存时**：
```
预期: 远地正常生成
结果: ✅ 通过，完全兼容
```

---

## 3. C2ME 兼容性分析

### 3.1 冲突模块

C2ME 是多模块优化集合。冲突来自 **`c2me-opts-math`** 模块中的单个 Mixin：

```json
// c2me-opts-math.mixins.json
{
  "parent": "c2me.mixins.json",
  "package": "com.ishland.c2me.opts.math.mixin",
  "plugin": "com.ishland.c2me.base.common.ModuleMixinPlugin",
  "mixins": [
    "MixinOctavePerlinNoiseSampler",
    "MixinPerlinNoiseSampler"
  ]
}
```

其他 C2ME 模块（`opts-dfc`、`opts-worldgen-vanilla` 等）不直接冲突，但 DFC 模块在启用时也会因为字节码内联导致 Mixin 注入失效（见第 4 节）。

### 3.2 冲突的具体机制

`MixinOctavePerlinNoiseSampler` 冲突两个方法：

#### 3.2.1 `PerlinNoise.getValue(DDD)D` — 显式 `@Overwrite`

```java
@Overwrite
public double getValue(double x, double y, double z) {
    // ... 完全替换方法体 ...
    // 内部调用自己的 static wrap() 方法
    // 内部直接引用 @Shadow 字段
}
```

#### 3.2.2 `PerlinNoise.wrap(D)D` — 隐式 `@Overwrite`

C2ME 的 `MixinOctavePerlinNoiseSampler` 中定义了一个与原版 `PerlinNoise.wrap()` **同名、同参数、同返回类型**的静态方法：

```java
public static double wrap(double value) {
    return value - Math.floor(value / 3.3554432E7 + 0.5) * 3.3554432E7;
    //            ^^^^^ 注意: 用 Math.floor 替代了 Mth.lfloor
}
```

根据 SpongePowered Mixin 框架的设计，当 Mixin 类中定义的方法与目标类中的方法**签名完全一致**时，Mixin 框架将其视为**隐式 `@Overwrite`**——即使用 Mixin 类的方法体替换目标类的方法体。该行为等价于显式添加 `@Overwrite` 注解。

### 3.3 Mixin 框架的 `@Overwrite` 排他性

SpongePowered Mixin 框架的核心限制：**每个目标方法只能有一个 `@Overwrite`（显式或隐式）。** 后续任何对该方法的 Mixin 操作（`@Inject`、`@ModifyConstant`、另一个 `@Overwrite`）都会被拒绝。

相关源码（`MixinApplicatorStandard.java`）：
```java
if (target.isOverwritten()) {
    // log warning: overwrite conflict, ignoring
    return;
}
```

**这个限制不受 `priority` 属性控制。** `priority` 只影响多个 `@Inject` 的执行顺序，不影响 `@Overwrite` 的取舍。`@Overwrite` 是"先到先得"。

### 3.4 Mixin 配置的加载顺序

C2ME 的 Mixin 配置并非因其 mod 加载顺序优先，而是因为其子模块配置均声明了：

```json
"parent": "c2me.mixins.json"
```

这使得 C2ME base 模块的配置作为父配置先行注册，子模块的 Mixin 条目通过父配置的上下文提前进入 Mixin 框架的处理队列。此外，C2ME 使用定制的 `ModuleMixinPlugin` 来进一步控制各模块 Mixin 的启用/禁用。

Mixin 框架按配置文件注册顺序处理 Mixin，而非按 mod 加载顺序。通过 `neoforge.mods.toml` 中的 `ordering="BEFORE"` 无法影响 Mixin 的应用顺序。即使将 Mixin 配置文件名改为 `aaa_inf_farlands.mixins.json`（字母序优先），仍无法绕过 C2ME 的 `parent` 机制。

---

## 4. 所有尝试过的方案及失败原因

### 4.1 方案 1：`@Inject TAIL cancellable` 直接注入 `wrap()`

**配置**：`@Inject(method = "wrap", at = @At("TAIL"), cancellable = true)`

**预期**：在 `wrap()` 返回前截断，返回原始坐标。

**结果**：Far Lands 未出现。

**原因**：C2ME 的 `MixinOctavePerlinNoiseSampler` 隐式 `@Overwrite` 了 `wrap()`，且其 `getValue()` 中调用 `wrap()` 的字节码在合并后指向 C2ME 的版本，不经过原版 `PerlinNoise.wrap()`。我们的 `@Inject` 未被触发。

**验证**：日志中无任何 `@Inject` 相关错误，世界正常加载但 Far Lands 缺失。

### 4.2 方案 2：同时 `@Inject` 两个 `wrap()`（static + instance）

**配置**：
```java
@Inject(method = "wrap", at = @At("TAIL"), cancellable = true)
private static void undoFarlandsPatch(...) // 拦截原版静态

@Inject(method = "wrap(D)D", at = @At("TAIL"), cancellable = true, remap = false)
private void undoC2MEWrap(...) // 试图拦截 C2ME 注入的实例方法
```

**预期**：静态版本拦截原版，实例版本拦截 C2ME 版本。

**结果**：Minecraft 启动崩溃。

**原因**：Mixin 框架不允许在同一个目标类上对同名方法同时注入静态和非静态两个回调。即使方法签名不同，Mixin 在区分 static/instance 方法时会产生冲突。

**日志证据**：
```
InvalidInjectionException: non-static callback method ...skipC2MEWrap targets a static method
```

### 4.3 方案 3：`@ModifyConstant` 修改 `3.3554432E7` 常量

**配置**：
```java
@ModifyConstant(method = "getValue(DDDDDZ)D", constant = @Constant(doubleValue = 3.3554432E7))
private static double disableWrap(double constant) {
    return Double.MAX_VALUE;
}

@ModifyConstant(method = "wrap", constant = @Constant(doubleValue = 3.3554432E7))
private static double disableWrapInWrap(double constant) {
    return Double.MAX_VALUE;
}
```

**预期**：将 wrap 周期常数替换为 `Double.MAX_VALUE`，使 `value / MAX_VALUE ≈ 0`，`Math.floor(0.5) = 0`，从而 `wrap(v) = v`（等价于不做 wrapping）。

**第一次尝试（`Double.POSITIVE_INFINITY`）**：Minecraft 启动崩溃。

**原因**：`POSITIVE_INFINITY` 在 C2ME 的 `getValue()` 字节码中产生 `NaN` 传播，导致 `ImprovedNoise.noise()` 收到无效输入后 JVM 静默崩溃。

**第二次尝试（`Double.MAX_VALUE`）**：Minecraft 启动崩溃。

**原因**：`@ModifyConstant` 不能与 `@Overwrite` 共存于同一方法。当 C2ME 以 priority 1100 执行 `@Overwrite getValue()` 时，该方法被标记为"merged"，所有先前应用的 injector（包括 `@ModifyConstant`）被清除。

**日志证据**：
```
@At("CONSTANT") ... with priority 1000 cannot inject into ...wrap(D)D
merged by com.ishland.c2me.opts.math.mixin.MixinOctavePerlinNoiseSampler with priority 1100
```

### 4.4 方案 4：`@Overwrite getValue()` + 更高 priority

**配置**：
```java
@Mixin(value = PerlinNoise.class, priority = 1200)
public class PerlinNoiseMixin {
    @Shadow @Final private ImprovedNoise[] noiseLevels;
    @Shadow @Final private DoubleList amplitudes;
    @Shadow private double lowestFreqInputFactor;
    @Shadow private double lowestFreqValueFactor;

    @Overwrite
    public double getValue(double x, double y, double z) {
        // 复制原版逻辑，但跳过 wrap()
        // ... 直接调用 noise.noise(x * inputFactor, y * inputFactor, z * inputFactor, 0, 0)
    }
}
```

**预期**：通过 `priority = 1200 > C2ME 的 1100` 让我们的 `@Overwrite` 先执行并"占位"，C2ME 的 `@Overwrite` 后到达时被拒绝。

**结果**：Far Lands 未出现。

**原因**：Mixin 框架对 `@Overwrite` 的处理是按配置文件注册顺序，而非按 `priority` 排序。C2ME 的配置文件因 `parent` 机制先注册，其 `@Overwrite` 先建立。我们的 `@Overwrite` 后被拒绝。

**验证**：在 `@Overwrite getValue()` 方法体中插入 `new Exception().printStackTrace()` 日志，运行时该日志从未出现——证明我们的 `@Overwrite` 没有被执行。

### 4.5 方案 5：`ordering="BEFORE"` 在 `neoforge.mods.toml` 中

**配置**：
```toml
[[dependencies.inf_farlands]]
    modId="c2me_opts_math"
    type="optional"
    ordering="BEFORE"
    side="BOTH"
```

**预期**：FML 按拓扑排序，`inf_farlands` 在 `c2me_opts_math` 之前加载，从而我们的 Mixin 配置先被 Mixin 框架处理。

**结果**：Far Lands 未出现。

**原因**：`ordering` 控制的是 **FML Mod 加载顺序**（`IModFile` 的实例化顺序），而非 **Mixin 配置文件的应用顺序**。Mixin 框架在自己的处理阶段（`MixinProcessor.prepareConfigs`）按内部顺序遍历所有已注册的 Mixin 配置，不受 FML 的 mod 加载顺序影响。

**验证**：debug.log 中 Mixin 配置发现顺序（`Found mixin config`）仍显示 C2ME 子模块在前，`inf_farlands.mixins.json` 在后。

### 4.6 方案 6：字母序优先命名 Mixin 配置文件

**配置**：将 `inf_farlands.mixins.json` 重命名为 `aaa_inf_farlands.mixins.json`，修改 `neoforge.mods.toml` 中对应引用。

**预期**：字母序 `aaa_` < `c2me-`，Mixin 配置文件按名称排序时我们的先被处理。

**结果**：Far Lands 未出现。

**原因**：Mixin 配置文件在 `MixinProcessor.prepareConfigs` 阶段按发现顺序处理，而配置文件发现顺序由 JAR 文件在 classpath 中的顺序及 `parent` 引用结构决定，不是按文件名字母序。

### 4.7 方案 7：Mixin C2ME 内部 Mixin 类本身

**配置**：`@Mixin(value = MixinOctavePerlinNoiseSampler.class, remap = false)`

**预期**：在 C2ME 的 Mixin 类上应用我们的 injector。

**结果**：Minecraft 启动崩溃。

**原因**：Mixin 框架明确禁止将另一个 Mixin 类作为 `@Mixin` 目标。

**日志证据**：
```
InvalidMixinException: Cannot add target ...MixinOctavePerlinNoiseSampler
for ...C2MEMathMixin because the target is a mixin
```

---

## 5. 根因总结

C2ME `c2me-opts-math` 的 `MixinOctavePerlinNoiseSampler` 使用 `@Overwrite` 替换了 `PerlinNoise` 的两个关键方法。Mixin 框架的 `@Overwrite` 机制具有排他性——一旦某个方法被 `@Overwrite`，其他所有 Mixin 对该方法的任何形式的注入（`@Inject`、`@ModifyConstant`、再次 `@Overwrite`）均被拒绝。

由于 C2ME 通过 `parent` 配置机制和 `ModuleMixinPlugin` 定制了 Mixin 加载流程，我们的 Mixin 配置无法在 C2ME 之前被处理。该冲突不受 `priority`、`ordering`、配置文件名或其他 Mixin 配置参数的影响。

**这不是优先级问题，不是加载顺序问题，而是 Mixin 框架的设计限制：`@Overwrite` 一旦建立，目标方法对其他 Mixin 完全封闭。**

---

## 6. 已知兼容性

### 6.1 完全兼容的 Mod

| Mod | 版本 | 验证方式 |
|-----|------|----------|
| NeoForge (纯净) | 21.1.234 | `runClient` → `/tp 12550820 ~ 0` → Far Lands 可见 |
| Noisiumed | 3.0.2-neoforge-1.21.1 | 同上，世界生成正常，Far Lands 可见 |

### 6.2 不兼容的 Mod

| Mod | 版本 | 冲突模块 | 影响 |
|-----|------|----------|------|
| C2ME | 0.4.0-alpha.0.112+1.21.1 | `c2me-opts-math` | Far Lands 完全无法生成 |

### 6.3 C2ME 其他模块的状态

| 模块 | 状态 |
|------|------|
| `c2me-opts-dfc` | 启用时会导致区块生成卡死（DFC 字节码编译阶段产生不兼容指令）。可通过 C2ME 配置文件禁用。 |
| `c2me-opts-worldgen-vanilla` | 不影响 Far Lands |
| `c2me-opts-worldgen-general` | 不影响 Far Lands |
| 其他 C2ME 模块 | 不影响 Far Lands |

---

## 7. 对 C2ME 的建议

已向 C2ME 项目提交 Issue，建议将 `MixinOctavePerlinNoiseSampler` 中的 `@Overwrite` 替换为 `@Inject` + `@ModifyConstant` 组合。这将允许多个 mod 同时通过 Mixin 修改 `PerlinNoise` 的不同方面，而非独占整个方法。

具体地：
- `PerlinNoise.wrap()`：使用 `@Inject TAIL cancellable` 替代隐式 `@Overwrite`
- `PerlinNoise.getValue()`：使用 `@ModifyConstant` 替换 `Mth.lfloor` 为 `Math.floor`，而非用 `@Overwrite` 完全替换方法体
- 或为 `c2me-opts-math` 提供配置开关，允许用户在需要时禁用该模块

如此修改后，C2ME 的优化（`Math.floor` 替换 `Mth.lfloor`，本地变量缓存）可与其他 mod 的 Mixin 注入（如本 mod 的 `wrap()` 截断）共存。

---

## 8. 参考文献

- SpongePowered Mixin 源码：`MixinApplicatorStandard.java` (overwrite handling)
- C2ME-neoforge 仓库：`https://github.com/RelativityMC/C2ME-neoforge`
- Minecraft Wiki — 边境之地现象分析：`https://zh.minecraft.wiki/w/边境之地`
- 本 mod 源代码：`src/main/java/com/inf/farlands/mixin/PerlinNoiseMixin.java`
