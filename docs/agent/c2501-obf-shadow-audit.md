# C2501：`remap = false` + `@Shadow` 全量审计（生产 obf 环境）

> 状态：PARTIAL（审计与两处修复已完成；`runObfClient` 被预存环境缺陷阻塞，改用 `reobfJar` 发布产物静态核对作替代证据，运行时命中仍为 UNKNOWN）
> 审计对象：`src/main/java/io/alexjoest/stackupup/mixin/` 下全部同时使用 `remap = false` 与 `@Shadow` 的 mixin
> 取证方式：`javap -p -s` / `javap -p -c` 对照真实目标 jar + Mixin **0.8.7**（`mixinbooter-11.17.jar` 内嵌，即生产实际版本，见 `run/obfuscated/logs/latest.log:33` 的 `Subsystem Version=0.8.7`）字节码核对 + reobfJar 产物核对
> 本文是**静态结构证据**，不是运行时验收记录。

## 0. 结论先行

用户问「是否与 Forge 版本有关」：**与 Forge 版本无关**。两处失效都是生产（SRG 名称空间）环境下的
`@Shadow` 解析失败，且在 2026-10-21 的 e2ee 日志里就已存在（`latest.log:4864`、`:10844`）。
同一份代码在 dev（MCP 反混淆）环境完全正常，所以本地开发、`check`、行为测试全绿，只有真实整合包才暴露。
两处失效的**归因不同**（见第 1 节）：第 1 项是名称空间不匹配，第 2 项是成员声明在父类。

| # | mixin | shadow 成员 | 审计结论 | 处置 |
|---|-------|-------------|----------|------|
| 1 | `early/SlotItemHandlerMixin` | `int getSlotStackLimit()` | **名称空间不匹配**：目标类自身声明该覆写，但生产侧名是 SRG `func_75219_a`，mixin 写的是 MCP 名 | 已修：删除 `@Shadow`，改经父类 `Slot` 调用 |
| 2 | `late/retrosophisticatedbackpacks/...` | `NonNullList<ItemStack> stacks` | **父类字段**：声明在 `ItemStackHandler`，任何名字与描述符都命中不了 | 已修：删除 `@Shadow`，改走 `IItemHandler#getStackInSlot` |
| 3 | `early/EntityEquipmentInventoryLimitMixin` | `protected final EntityLivingBase entity` | 存在（目标类自身声明） | 不改 |
| 4 | `late/ae2/AppEngInternalAEInventoryMixin` | `private final IAEAppEngInventory te` | 存在（目标类自身声明） | 不改 |
| 5 | `late/ae2/AppEngInternalAEInventoryWriterMixin` | `private final IAEItemStack[] inv` | 存在（目标类自身声明） | 不改 |
| 6 | `late/ae2/AppEngInternalInventoryMixin` | `IAEAppEngInventory getTileEntity()` | 存在（目标类自身声明方法） | 不改 |
| 7 | `late/brandonscore/BrandonsCoreInventoryLimitMixin` | `protected int stackLimit` | 存在（目标类自身声明） | 不改 |
| 8 | `late/nuclearcraft/NuclearCraftUpgradeStackLimitMixin` | `public static int[] upgrade_stack_sizes` | 存在（目标类自身声明） | 不改（该类整体由 M38 删除） |

## 1. 两种不同的失效形态（必须分开写）

两处失效**不是同一种缺陷**。把它们归成一种会让后续审计按错误形态推断，所以分别取证：

### 形态 A（第 1 项 `SlotItemHandlerMixin`）：名称空间不匹配（MCP vs SRG）

目标类**自己声明**了该成员，只是声明的不是 mixin 里写的那个名字。

- `javap -p` 对照 `net/minecraftforge/items/SlotItemHandler`（`forge-1.12.2-14.23.5.2847-universal.jar` 与
  RFG 解包的 `classes.jar` 同）：方法列表里是 `public int a();` / `public int b(aip);` /
  `public IItemHandler getItemHandler();` 加若干 `Slot` 覆写，**没有 `getSlotStackLimit` 字面名**。
- `javap -p -s -c` 确认 `public int a()` 的 descriptor 是 `()I`，方法体逐条为
  `getfield itemHandler` → `getfield index` → `invokeinterface IItemHandler.getSlotLimit:(I)I` → `ireturn`。
  这正是 `Slot#getSlotStackLimit()` 的覆写，SRG 名 `func_75219_a`
  （`rfg_srgs/mcp-srg.srg:24205`：`Slot/getSlotStackLimit ()I` → `Slot/func_75219_a ()I`）。
- 失效机制：`@Mixin(..., remap = false)` 不做 refmap 转换，`@Shadow` 按注解字面名逐字比较；
  dev 环境目标类被反混淆成 MCP 名（`getSlotStackLimit`）能命中，生产环境是 SRG 名（`func_75219_a`）必失配。
  失败点是 `MixinPreProcessorStandard.attachSpecialMethod`（Mixin 0.8.7）→ `MixinTargetContext.findMethod`
  → `TargetClassContext.findMethod` → `findAliasedMethod`，两侧都未命中后抛
  `@Shadow method %s%s ... was not located in the target class %s`（常量池串形如
  `%s method %s%s in %s was not located in the target class %s. %s%s`），与 e2ee 日志逐字吻合。
- 修法方向因此是**补名字**（选择器声明 MCP + SRG 双名）或**绕开 `@Shadow`**，改描述符无效。

### 形态 B（第 2 项 RSB）：成员声明在父类，任何描述符都命中不了

- Mixin **0.8.7**（`mixinbooter-11.17.jar` 内嵌，生产实际版本）的 `@Shadow` **字段**解析只扫描目标类
  **自身声明**的字段：`TargetClassContext.findAliasedField(Deque, String, boolean)` 的私有重载
  只遍历 `this.classNode.fields`；查不到时 `MixinPreProcessorStandard.attachFields` 回落到
  `MixinTargetContext.findRemappedField(FieldNode)`，而它先 `remapperChain.mapFieldName(...)` 再调
  `getTarget().findAliasedField(...)`，**回落路径与主路径共用同一「只看目标类自身」的范围**。
- 已核对 **0.8.5 与 0.8.7 行为一致**：0.8.5 的 `findAliasedField(Deque, String)` 同样只遍历
  `classNode.fields`，0.8.7 只是把该逻辑挪进带 `boolean` 参数的私有重载并新增 `mixinFields` 回退，
  回退集合是 **mixin 自己的字段**，仍不含父类。故下文结论跨这两个版本都成立。
- 目标侧：`javap -p` 确认 `com.cleanroommc.retrosophisticatedbackpacks.inventory.BackpackItemStackHandler`
  自身**没有** `stacks` 字段（它只声明 `wrapper`、`memorizedSlotStack` 等），字段在祖先
  `net.minecraftforge.items.ItemStackHandler` 上（`protected fi<aip> stacks;`，
  即 notch 形态 `Lfi;`）。继承链为 `BackpackItemStackHandler` → `ExposedItemStackHandler` → `ItemStackHandler`。
- 因此**无论描述符写成 MCP 形态、SRG 形态还是 notch 形态，都不可能命中**。把描述符改对不能修复本缺陷，
  只有「不 shadow 父类字段」这一条路。

### 两种形态的判别顺序（供后续审计复用）

先 `javap -p` 看目标类**自身**是否声明该成员：自身没有 → 形态 B，任何名字或描述符都救不了，必须换读取方式；
自身声明但名字对不上 → 形态 A，先判断是名称空间问题（补 SRG 名、去掉 `remap = false` 或改用方法体调用），
再去查描述符。把形态 A 误判成形态 B 会得出「`@Shadow` 无路可走」的错误结论，从而漏掉真正要修的名称问题。

## 2. 运行期名称空间：SRG，不是 notch

这条直接决定修法，必须写清：

- `net/minecraftforge/items/SlotItemHandler` 在未反混淆的 Forge 库产物里是 notch 名
  （`public int a();` / `public int b(aip);`，`javap -p` 实证；`forge-1.12.2-14.23.5.2847-universal.jar`
  与 RFG 解包的 `classes.jar` 同）。
- 但生产运行期实际使用的成员名是 **SRG**：e2ee `latest.log` 的栈帧实证为
  `net.minecraft.advancements.AdvancementManager.func_192779_a(...)`（`:16671-16701`）；
  本项目 `reobfJar` 产物 `StackUpUp-0.2.5.1.jar` 里 `SlotLimitMixin` 体内的引用也是
  `Slot.field_75224_c:Lnet/minecraft/inventory/IInventory;`、`IInventory.func_70297_j_:()I`。
  这是 Cleanroom 的 notch→SRG→MCP 分层：运行时是 SRG，dev 再反混淆到 MCP。
- 所以「生产侧真名」应写作 SRG：`getSlotStackLimit` → `func_75219_a`，
  `getItemStackLimit` → `func_178170_b`（mapping 取自 MCP stable 39 `rfg_srgs/mcp-srg.srg:24205,24215`）。
- 由此得到一条实践结论：**`remap = false` 只影响注解里的成员选择器与 `@Shadow` 解析，方法体内的引用不因它保留 MCP 名。**
  证据：同为本项目 `remap = false` 的 `RftoolsStorageScannerLimitMixin`，其 reobf 产物方法体里
  `setInventorySlotContents` 的接收者调用已被写成 `IInventory.func_70297_j_:()I`。
  需要说清两层：发布产物里的 SRG 名来自 RFG 的 `reobfJar` 重写步骤（编译产物仍是 MCP 名，由 reobf 改名），
  而 Mixin 运行期的 `transform` 又是另一层，二者都不是 `remap = false` 能关闭的。
  因此**方法体内经 MC 类型调用在发布产物里同样落到 SRG 名，可以放心用它替代 `@Shadow`**。

## 3. 两处修复

### 3.1 `early/SlotItemHandlerMixin`

- 删除 `@Shadow public abstract int getSlotStackLimit();`。
- 改为 `Slot self = (Slot) (Object) this;` 后调 `self.getSlotStackLimit()`。
  reobf 会把该引用重映射成 `Slot.func_75219_a`，虚分派仍落在 `SlotItemHandler` 的覆写上
  （该覆写体就是 `itemHandler.getSlotLimit(index)`，`javap -c` 实证），取值与旧 `@Shadow` 逐字等价。
- **cast 目标刻意写父类 `Slot` 而非目标类 `SlotItemHandler`**：`net.minecraft.inventory.Slot` 在 SRG
  映射表内有条目，引用可被 reobf 正确重命名；Forge 类名不在映射表内，以其为 owner 的调用在 obf 侧
  会保留 MCP 名而运行期 `NoSuchMethodError`（这正是 20261023 finding 记录的那类故障）。
- 注入选择器同时声明 `getItemStackLimit` 与 `func_178170_b`，`require = 1`。
  不用 `require = 0`：那会让两侧都不命中时静默退化为 no-op，正是本次要消除的失效形态。
- `resolveItemHandlerSlotLimit(stack, original, slotLimit)` 的 `min` 收敛语义**逐字未变**。

> **与 mission Context 的偏离（须复核）**：Context 建议用
> `@Shadow(remap = false) getItemHandler()` + `@Shadow(remap = false) private final int index` 自己算
> `getItemHandler().getSlotLimit(index)`。那也能工作，但仍在 `remap = false` 的 mixin 里依赖 `@Shadow`，
> 且会**复制**一份 Forge 的转发逻辑（`getSlotLimit(index)`），一旦目标类行为变化两边会漂移；
> 同时 `index` 是 `private final`，`@Shadow` 需 `@Final` 且校验更脆。当前实现不新增任何 `@Shadow`，
> 且通过父类虚分派直接复用目标类自己的覆写，等价性更强。

### 3.2 `late/retrosophisticatedbackpacks/RetroSophisticatedBackpacksStackLimitMixin`

- 删除 `@Shadow protected NonNullList<ItemStack> stacks;`。
- 改为 `((IItemHandler) (Object) this).getStackInSlot(slotIndex)`。父类 `ItemStackHandler#getStackInSlot`
  的实现就是 `validateSlotIndex(index); return stacks.get(index);`（`javap -c` 实证），
  与旧 `@Shadow` 读到**同一个** `NonNullList` 元素、同一对象引用，因此取商逻辑与结果逐字不变。
- 取商推导重新核对：分子 `original` 与除数 `storedBaseline` 仍取自**同一次**槽内求值，
  `original == storedBaseline × multiplier` 的代数恒等与基线取值无关，故「空槽时
  `original = baseline × multiplier`」的结论仍然成立；`storedBaseline <= 0` / `original <= 0` /
  不整除 / `multiplier <= 0` / `offeredLimit <= 0` 的保守分支全部保留。
- 注释里已失效的字节码描述已同步更新（新增 C2501 修正段，并改写取商段以说明「只换了读取层」）。

## 4. 未决与限制

- **`runObfClient` 无法完成验证（环境阻塞，非本次改动引入）**：实跑 `./gradlew runObfClient` 在 coremod
  加载阶段即失败，**根本没有进入 mixin 应用阶段**，因此它对本任务的「注入是否命中」不产出证据：
  ```
  [FML]: Found a command line coremod : io.alexjoest.stackupup.StackUpUpCore
  [FML]: Coremod StackUpUpCore: Unable to class load the plugin io.alexjoest.stackupup.StackUpUpCore
  java.lang.ClassNotFoundException: io.alexjoest.stackupup.StackUpUpCore
  ...
  java.lang.NoClassDefFoundError: io/alexjoest/stackupup/StackUpUpCore
      at io.alexjoest.stackupup.bootstrap.StackUpUpMixinConnector.connect(StackUpUpMixinConnector.kt:31)
  ```
  **已用干净基线复现同一失败**：把本任务全部改动 `git stash` 后在 `fe15597` 上重跑 `runObfClient`，
  得到逐字相同的 `ClassNotFoundException: io.alexjoest.stackupup.StackUpUpCore`，且日志中
  `Mixin apply for mod stackupup failed` 计数为 0。故这是 `runObfClient` 任务在本 worktree 的环境缺陷
  （coremod jar 未被加入 LaunchClassLoader 可见的 classpath），**不由本任务引入，也不能作为本次修复的
  失败证据**。修复该任务需要改 `localDevMods.gradle.kts` 的 obf 运行配置，属租约外。
- **因此「obf 环境下注入真的命中」在本文件中记为 UNKNOWN。** 替代证据是发布产物 `reobfJar` 的字节码
  静态核对（第 5 节），它能证明「名字/引用在 obf 侧可解析」，但不等于运行时已命中。
- **第 3–8 项的「存在」只证明字段/方法确实声明在目标类自身**，不证明生产环境的注入点真的命中；
  它们各自的行为验收需单独实机验证（各自测试文件里已注明是结构检查）。
- `NuclearCraftUpgradeStackLimitMixin` 的 `upgrade_stack_sizes` 判定为存在，但该类整体由 M38
  （删除 NC 升级配置兼容）移除，本任务不改它。
- `local-dev-mods/` 与第三方 jar 均为 gitignored 本地诊断副本；上述第三方判定基于本机 jar 的 `javap`，
  换版本需重跑。

## 5. 发布产物（reobfJar）静态核对（替代证据）

`runObfClient` 被环境阻塞（第 4 节），故改用真正会发布的 `reobfJar` 产物
（`build/libs/StackUpUp-0.2.5.1.jar`，`./gradlew reobfJar` 构建）做字节码核对。这能证明
「名称与引用在 obf 侧可解析」，但**不等于运行时已命中**。

`javap -p -c` 结果：

**`SlotItemHandlerMixin`**：`@Shadow` 字段与方法均已消失（连 `getSlotStackLimit` 的抽象声明都不在了）：

```
private int stackupup$resolveItemAwareLimit(int, net.minecraft.item.ItemStack);
   0: aload_0
   1: checkcast     #29   // class net/minecraft/inventory/Slot
   4: astore_3
   5: aload_2
   6: iload_1
   7: aload_3
   8: invokevirtual #33   // Method net/minecraft/inventory/Slot.func_75219_a:()I
  11: invokestatic  #39   // Method io/alexjoest/stackupup/StackLimitHooks.resolveItemHandlerSlotLimit:(Lnet/minecraft/item/ItemStack;II)I
  14: ireturn
```

即 `self.getSlotStackLimit()` 已被 reobf **正确重映射为 `Slot.func_75219_a`**（SRG 名），接收者静态类型是
`net/minecraft/inventory/Slot`，与生产运行期名称空间一致，不再依赖任何 MCP 名。注解侧保留双名与
`require = 1`：

```
com.llamalad7.mixinextras.injector.ModifyReturnValue(
  method=["getItemStackLimit","func_178170_b"]  at=[@At("RETURN")]  require=1)
```

**`RetroSophisticatedBackpacksStackLimitMixin`**：类里**已无任何字段**（旧 `protected NonNullList stacks`
随 `@Shadow` 一起消失），槽内栈改经 Forge 接口读取：

```
  35: invokeinterface #53,  2  // InterfaceMethod net/minecraftforge/items/IItemHandler.getStackInSlot:(I)Lnet/minecraft/item/ItemStack;
```

`IItemHandler.getStackInSlot` 与 `ItemStack.func_190926_b` / `func_77976_d` 的形态说明：Forge 接口方法名
（不在 MCP/SRG 映射表内）按原样保留，而 MC 成员正确落在 SRG 名上，这正是本修复能跨 notch/SRG/MCP
三个名称空间都成立的原因。
