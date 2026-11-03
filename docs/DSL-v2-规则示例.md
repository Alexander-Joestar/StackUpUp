# DSL v2 规则示例

本文面向整合包作者。语法说明基于 **源码核对**与 **部分测试覆盖**两类证据，两者明确区分，不宣称当前语法已被全量行为测试覆盖。文中区分：

- **当前实现**：现在可以写入规则文件并由加载器处理。
- **已知限制**：当前行为可能不直观，不能按未来设计理解。
- **后续任务**：只标记方向，不表示已经实现。

## 文件格式和位置

### `.su`

`.su` 是逐行读取的纯 DSL 文件。常用主文件是：

```text
config/stackupup/main.su
```

`config/stackupup/` 下其他以 `.su` 结尾的普通文件也会参与加载；`user.su` 是最后加载的用户覆盖文件。`example.su`
只作为生成的语法参考，不参与规则加载。

最小完整示例：

```su
# .su 中允许注释
item = minecraft:egg -> 128
item = minecraft:snowball -> 64
```

### `.su.md`

`.su.md` 是 Markdown 容器。配置目录中的 `config/stackupup/*.su.md` 和当前存档中的：

```text
<save>/data/stackupup/main.su.md
```

都可以作为规则来源。只有 `# rules` 章节内、带受支持语言标签的 fenced code block 才会被当作 DSL 规则。`example.su.md`
只作为参考文件，不参与加载。

## `.su` 当前语法

### 条件、动作和顺序

一条规则的基本形状是：

```text
条件 -> 动作 [ -> 动作 ... ]
```

动作当前包括：

| 写法     | 作用                 |
|----------|----------------------|
| `-> 128` | 将当前结果设为 `128` |
| `-> +32` | 加上 `32`            |
| `-> -16` | 减去 `16`            |
| `-> *2`  | 乘以 `2`             |
| `-> /2`  | 除以 `2`             |

动作从左到右执行；后命中的规则继续作用于前一条规则的结果。例如，下面两条规则在原始上限为 `64` 时得到 `128`：

```su
item = minecraft:egg -> 64
item = minecraft:egg -> *2
```

动作参数必须是整数。当前实现对 `-> /0` 不抛错，除法步骤会保持当前值，但整个 action 结果最后仍至少为 `1`；不要依赖这种行为。

### 字段和比较运算符

当前字段及其有意义的比较运算如下：

| 字段                | 求值上下文                                                                               | 单值比较                        | 备注                                                    |
|---------------------|------------------------------------------------------------------------------------------|---------------------------------|---------------------------------------------------------|
| `item`              | 完整 item registry ID                                                                    | `=`、`!=`                       | 支持 item 字面量、列表和 `*` 通配；`@整数`/`@*` 附加 metadata |
| `mod`               | registry ID 的 namespace/mod ID                                                          | `=`、`!=`                       | 支持字符串 `*` 通配                                     |
| `type`              | `item` 或 `block`                                                                        | `=`、`!=`                       | 不是通用物品分类                                        |
| `ore`               | 当前栈的矿物辞典名称集合                                                                 | `=`、`!=`                       | 集合中任意名称命中即视为等值命中                        |
| `material`          | GT material resolver 返回的名称或 ID；优先 registry name，缺失时可能回退到 material name | `=`、`!=`                       | 只有成功解析出 material 时才有值                        |
| `materialProperty`  | GT 材料拥有的 Property Key 名称集合                                                      | `=`、`!=`                       | 集合中任意名称命中；没有材料或未加载 GTCEu 时不命中      |
| `materialFlag`      | GT 材料拥有的 Flag 名称集合                                                              | `=`、`!=`                       | 集合中任意名称命中；没有材料或未加载 GTCEu 时不命中      |
| `meta` / `metadata` | ItemStack metadata 整数                                                                  | `=`、`!=`、`>`、`>=`、`<`、`<=` | `metadata` 是 `meta` 的别名                             |
| `size`              | 规则上下文中的原始 `baseLimit` 整数                                                      | `=`、`!=`、`>`、`>=`、`<`、`<=` | 不是前面动作已经算出的结果                              |
| `tab`               | 创造模式标签页 ID；没有标签页时为空                                                      | `=`、`!=`                       | 只匹配创造模式标签页 ID                                 |

比较运算符的完整集合是 `=`、`!=`、`>`、`>=`、`<`、`<=`。字符串、item 和集合字段只应使用 `=` 或 `!=`；解析器虽然会接受其他符号，但这些字段的
matcher 对排序比较返回不命中。数值字段 `meta` 和 `size` 才适合使用六种数值比较。

`materialProperty` 与 `materialFlag` 分别匹配 GTCEu 材料的 Property Key 和 Flag 名称，字段名也接受 `material_property` 与 `material_flag`。例如：

```su
materialProperty = ingot -> 128
materialFlag = generate_plate -> 256
materialFlag in [generate_plate, flammable] -> 512
```

这些集合来自 GTCEu 材料对象；没有 GTCEu 或栈没有对应材料时，正比较和负比较都不命中。名称按 GTCEu 对象自身返回的名称匹配。

列表写法对所有字段都使用等值 matcher：

```su
item in [minecraft:egg, minecraft:snowball] -> 128
metadata in [1, 2, 3] -> 256
```

逻辑运算支持 `&&` 和 `||`，`&&` 优先级高于 `||`；当前不支持括号：

```su
item = minecraft:egg || item = minecraft:snowball && meta = 0 -> 128
```

范围可以写成两个数值条件，也可以写成当前支持的比较链：

```su
size > 2 && size < 64 -> 256
2 < size < 64 -> 256
100 < meta < 300 -> 512
```

这些示例的边界是严格不等式；需要包含边界时使用 `>=` 或 `<=`。

### item 字面量、metadata 与通配

**裸 item** 不约束 metadata。它只按完整 item ID 比较，因此同一个 ID 的不同 metadata 都可以命中：

```su
item = minecraft:wool -> 128
```

**`@meta` 简写**是 item 字面量的唯一 metadata 写法：`@` 后必须是整数或 `*`。`@整数` 匹配指定
metadata；`@*` 明确表示任意 metadata（与不约束等价）：

```su
item = minecraft:wool@14 -> 256
item = minecraft:wool@* -> 256
```

`@` 后不是整数也不是 `*`（如 `@abc`）、meta 为负数（如 `@-1`）、`@` 前没有 item ID（如 `@14`）时，
加载直接报错并指向出错列和原因；不再把整串静默当作普通 pattern。

列表中的 item 字面量复用同一套规则：

```su
item in [minecraft:wool@14, minecraft:wool@15] -> 256
```

**旧的 `:meta` 简写已移除**（如 `minecraft:wool:14` 不再表示 wool 加 metadata 14）。按 1.12.2
`ResourceLocation.splitObjectName` 只按第一个冒号分割的实际语义，整串是 item ID pattern，path 可含
冒号；多冒号字面量保持原值，不按冒号数量拒绝，也不把第三段当 meta；需要精确 metadata 时请改用 `@14`：

```su
item = minecraft:wool:14 -> 256   # item ID pattern 为 minecraft:wool:14，不约束 meta
```

单个 item 比较会按完整字面量形状选择 matcher：字面量不含 `*`（包括 `namespace:path` 以及可选的 `@整数`）时编译为
`ExactItemMatcher`，比较 item ID 并按需比较 metadata；字面量任意位置含 `*` 时保留 `ItemPatternMatcher`。
`@*` 在语义上仍是精确 item ID、metadata 不约束，但按当前实现仍走通用 item pattern 分支。item 列表逐项复用普通编译：
精确项也会使用精确 matcher，而列表中的 `*` 仍保留 `item = *` 的可堆叠语义。

`item = *` 是特殊写法，只匹配原始 `baseLimit > 1` 的可堆叠物品；它不会把工具、装备或其他原始上限为 `1` 的物品变成可堆叠物品：

```su
item = * -> 128
```

当规则快照中只有这一条正向 `item = *` 规则，且动作恰为一个 `SET`（例如上例的 `-> 128`）时，`StackLimitService` 使用单规则极速短路：
直接检查 `baseLimit > 1`、应用该 SET 并执行相同的 `1..maxStackSize` 最终限制，不查询通用解析缓存，也不遍历普通 matcher。`baseLimit <= 1`
不命中该规则，保留非堆叠基线并沿用最终限制（正常原版基线为 `1`）。增加第二条规则、改为 `item != *`、使用动作链（如 `-> 128 -> *2`）
或使用非 SET 动作，都会回到通用规则顺序求值；短路只优化求值，不改变规则语义。

其他带有 `*` 的 item ID，以及 `mod`、`ore`、`material`、`tab` 等字符串字段，使用字符串通配：一个 `*` 匹配任意长度的字符序列。当前只有
`*` 是通配符，没有 `?` 通配符：

```su
item = minecraft:* -> 128
mod = your_mod_id* -> 256
```

`your_mod_id` 这类写法只是需要替换为整合包实际 ID 的语法示意，不代表某个第三方模组一定存在。

`minecraft:wool:*` 是 path 含 `*` 通配的 item ID pattern（匹配 `minecraft:wool:...` 开头的 ID），
不是 `minecraft:wool` 加任意 meta，也不会被编译成永不命中的整串精确匹配。

`StackContentKey` 的键是 `(Item 引用, metadata)`，不是 `(itemId, metadata)`。`Item` 及其父类 `IForgeRegistryEntry.Impl` 未覆写 `equals`/`hashCode`，所以这里按 `Item` 实例身份区分；即使物品未注册，不同 `Item` 实例也不会共享缓存项。`ItemStack.count` 与 `NBTTagCompound` 不在该内容键中，因此同一 `Item` 实例、同一 metadata 的堆栈在数量或 NBT 改变时仍可复用内容缓存。

该内容键与 `StackLimitService` 的规则求值缓存分开：`MATERIAL`、`MATERIAL_PROPERTY`、`MATERIAL_FLAG` 和 `TAB` 是 `VALUE_CONTRIBUTED` 字段，按规则需要时由 `StackLimitService` 的字段键承载其值，不属于 `StackContentKey`。规则快照或矿辞索引替换时会整体换用新的解析服务并清空对应缓存。

**引号**可以包住 item 字面量或字段值：引号只改变词法边界，不改变值。引号内的空白和运算符符号按
字面量内容处理，引号本身不进入值：

```su
item = "minecraft:wool" -> 128
item = "minecraft:wool@14" -> 128
item in ["minecraft:egg", "minecraft:snowball"] -> 128
```

未闭合的引号（如 `"minecraft:wool`）或空引号（`""`）会直接报错并指向开引号所在列。

### 通配规则会放大模组自己声明的小上限

模组可以在自己的 `Item#getItemStackLimit` 里声明小于 64 的上限。一条 `item = *` 通配规则命中该物品后，规则算出多少就是最终上限，模组声明的那个小数值不会再把结果压回去。

举例，NuclearCraft 的升级物品 `nuclearcraft:upgrade` 把自己的上限写在 `NCConfig.upgrade_stack_sizes` 里，默认 `{64, 64}`、配置范围为 `1..64`，`meta = 0` 是速度升级、`meta = 1` 是能量升级（`MetaEnums$UpgradeType`、`ItemUpgrade#getItemStackLimit`）。整合包写入 `item = * -> 256` 之后，这两类升级也会一起变成 256。要保留模组原本的小上限，必须用显式的 item 规则单独锁住：

```su
item = nuclearcraft:upgrade@0 -> 64
item = nuclearcraft:upgrade@1 -> 64
```

两条规则都必须在通配规则**之后**：后命中的动作作用于前一结果，`-> 64` 是 SET，把结果覆盖为 64。顺序写反时，后面的 `item = * -> 256` 会把显式规则的结果改掉。

改动物品上限没有对应配置项，只能走规则。原因见下一节：配置项给出的只是一个数值，无法在通配规则生效之后把单个物品挑出来。规则上下文不带容器信息，上面两条显式规则给的是物品级上限，各容器的实际写入上限取「该容器自己的容量」与这个数值的较小值，因此箱子、玩家背包与 NuclearCraft 升级槽内的这两类升级都停在 64，容量本身更小的容器保持自己的小值。容量那一侧由容量扩展处理，与这里讨论的物品上限是两条独立链路，也没有槽位级的配置键。

#### 为什么只能用规则，配置项做不到

`StackLimitService` 有一条单通配 SET 快路径（`limit/StackLimitService.kt:22-46`）。当整个规则快照恰好只有一条规则、它的 matcher 是正向 `item = *`、动作只有一个 `SET` 时，`resolve` 完全不进入通用规则求值：

```text
baseLimit > 1  →  直接返回该 SET 的值（再夹到 1..general.maxStackSize）
baseLimit <= 1 →  直接返回 baseLimit
```

这条路径只读取 `baseLimit > 1` 这一个判定，`baseLimit` 的具体数值被丢弃。于是模组声明的那个上限根本没有进入结果：`baseLimit` 是 1 时保持 1，是 2、8、16 还是 64 时一律变成规则值。

配置项在这个位置没有介入点。它只能给出一个数值，而单通配 SET 快路径一旦成立就不再逐物品求值，任何「这一项保持原值」的表达都必须先让快路径失效。规则可以做到：再加一条规则，`singleWildcardSetLimit` 就不成立（要求 `snapshot.rules.singleOrNull()`），求值回到按行顺序执行的通用路径，显式 item 规则才有机会命中并把结果覆盖成 64。

需要保留物品原值时，`mod = nuclearcraft -> 64` 这类按 mod 的通配 SET 也会命中该 mod 下原本 `baseLimit <= 1` 的物品，把工具变成可堆叠。整组限定时要加 `size > 1` 守卫：

```su
mod = nuclearcraft && size > 1 -> 64
```

`size` 读的是规则上下文的原始 `baseLimit`（见上方字段表），不读前面动作已经算出的结果，守卫因此只排除工具这类不可堆叠物品：`baseLimit = 1` 的工具保持 1，`baseLimit = 64` 的升级得到 64。这条规则对整个 mod 的可堆叠物品统一给出同一个值，需要个别物品再高一点时，在它之后补一条更精确的 `item = ...@meta` 规则。

不加守卫的写法只适合确实要连工具一起改上限的场景。

没有通配规则时，模组本来的上限仍然是基线：没有被任何规则命中的物品直接得到它自己的 `getItemStackLimit` 结果。

上面两个说法都可以用真实代码核对：规则范例过 `DslParser.parseLine`，快路径行为过 `StackLimitService.resolve`。本节不据此宣称任何第三方写入路径已经验证，只描述规则求值本身的输入与输出。

### `.su` 中的注释和模组条件

纯 `.su` 的规则行会在加载时移除以下注释；`.su` 的 `if ... end` 条件预处理发生在注释清理之前：

```su
# 整行或行尾注释
item = minecraft:egg -> 128 // 行尾注释
/* 可以跨行的块注释 */
```

当前 `.su` 还保留了按已加载模组过滤的条件块：

```su
if mod = your_mod_id
  item = minecraft:egg -> 256
end
```

这里的 `if mod = ...` 是 `.su` 的条件预处理语法，不是 `.su.md` 的 Markdown 标题；模组未加载时，块内规则被跳过。

## `.su.md` 当前语法

### 最小完整文件

下面文件同时包含 state、无条件规则和 state gate。将它保存为 `.su.md` 后，`expert_mode` 为 `false` 时第二个代码块不生效：

~~~markdown
# state

- expert_mode = false

# rules

## always

```su
item = minecraft:egg -> 128
```

## state ("expert_mode")

```stackupup
item = minecraft:snowball -> 256
```
~~~

### 章节和 fenced code block

- `# state` 和 `# rules` 是一级标题；标题下的普通文字可以作为说明。
- 规则只收集 `# rules` 章节中的代码块。
- 代码块开头的语言标签必须是 `stackupup` 或 `su`（大小写会规范化）；例如 ` ```text`、` ```markdown` 或无语言标签的代码块会被忽略。
- `##` 及更深层标题是 gate 标题；`## always`（小写）表示无条件启用。
- state 声明使用 `- name = true` 或 `* name = false`；值只能是 `true` / `false`。state 章节中的其他普通文字不会被当成声明。

Gate 当前支持：

```text
## always
## state("expert_mode")
## modLoaded("your_mod_id")
## !state("expert_mode") && modLoaded("your_mod_id")
## modLoaded("first_mod", "second_mod")
```

`state` 必须有一个字符串参数；`modLoaded` 的参数会全部检查。Gate 支持 `!`、`&&`、`||`，其中 `&&` 优先于 `||`
；当前不支持用于分组的括号。注意：双引号在 gate 参数和 DSL 规则字面量中都是当前实现的一部分，但 gate 引号与 DSL 字面量引号
是两个独立语法。

`.su.md` 的规则代码块仍使用 `.su` 的字段、动作、item 字面量和注释规则，但 `#` 有额外的 Markdown 含义。扫描器遇到 fenced code
block 内一行去掉前导空格后以 `# ` 开头的内容时，会把它当作新的 Markdown 标题并结束当前 fence。因此，`.su.md` 的 DSL
代码块内不要使用 `# comment`；请改用 `// comment`，或使用不含此类行的块注释。

### state 命令与 reload

状态命令读写当前存档的：

```text
/stackupup state get <name>
/stackupup state set <name> <true|false>
```

`set` 还接受 `1` / `0`、`yes` / `no`、`on` / `off`。命令只操作当前存档的 `<save>/data/stackupup/main.su.md`；每个 `.su.md`
文件声明的 state 只用于该文件自己的 gate，不会自动共享给其他 Markdown 文件。

### 第三方脚本集成

状态开关的唯一对外接口是 `StackUpUp` 的静态方法，任意 mod、CraftTweaker 脚本或 GroovyScript 都可以直接调用，无需额外接口：

```java
// Java / CRT / GroovyScript 等（均支持调用静态方法）
io.alexjoest.stackupup.StackUpUp.setState("expert_mode", true);
boolean expert = io.alexjoest.stackupup.StackUpUp.getState("expert_mode");
```

- `setState` 线程安全（内部同步），写入当前存档的 state 文件并立即生效。
- reload 按需触发：只有任一 gate 的求值结果因这次写入而实际变化时才重建规则缓存；重复写入相同值、写入未被任何 gate
  引用的状态，或 gate 结果不变时都不会触发 reload。
- `getState` 在存储不可用（未进入存档）时返回 `false`。
- 模组不依赖 CraftTweaker/GroovyScript，因此不提供 `@ZenClass` 注册；直接调用静态方法即可。

`state set` 写入内容发生变化后会自动调用规则 reload，不需要再执行 `/stackupup reload`。设置成文件中已有的相同值时不会写文件，也不会触发这次自动
reload。直接编辑规则文件、修改 `.su` 或修改配置目录中的 `.su.md` 后，仍需执行：

```text
/stackupup reload
```

当前 `state get` 的底层缺失值和显式 `false` 都是 `false`；命令层因此可能把显式 `false` 与未声明状态显示成同一类“状态不存在”提示。

## cache 命令：临时调试覆盖

`/stackupup cache` 是给调试用的**临时覆盖**入口，不是规则来源。语法（权限等级 4，与 `inspect` 一致）：

```text
/stackupup cache set <limit>
/stackupup cache set <item> <limit>
/stackupup cache set <item> <meta> <limit>
/stackupup cache clear
/stackupup cache clear <item> [meta]
/stackupup cache list
```

三种 `set` 形式只由**参数个数**区分语义，规则文件里 `item = foo:bar@3` 那种冒号/`@` 解析不参与命令解析：

| 形式 | 目标 key | 说明 |
| --- | --- | --- |
| `set <limit>` | 执行者手持物品 | 主手优先，主手为空时退到副手；meta 取自该手持堆叠的真实 meta。控制台与命令方块没有手持物品，必须用显式形式 |
| `set <item> <limit>` | `item` + `meta = 0` | meta 不参与 |
| `set <item> <meta> <limit>` | `item` + 指定 `meta` | 两者都显式给出 |

- `<limit>` 必须 `>= 1`，`<meta>` 必须 `>= 0`，`<item>` 必须能被 `Item.getByNameOrId` 解析（Fail Fast：解析不到直接抛命令错误，不静默跳过）。写入值还受 `general.maxStackSize` 约束。
- `clear` 不带参数时清掉执行者手持物品对应的那一条；`clear <item> [meta]` 按显式 key 清除，meta 缺省为 `0`。`list` 列出当前缓存条目（注册名、meta、值）。
- 覆盖的是 item+meta 的**已解析上限**，也就是 `ItemStack#getMaxStackSize()` 与 `Item#getItemStackLimit()` 消费的那份结果；它不改库存容量 getter，也不新增写入路径分支，写入仍走既有 resolver。**抬高物品上限不等于「任何 64 上限容器都能多装」。** 写入上限里**库存上限那一侧**按站点由两个 resolver 分别给出，最终结果还被 slot 侧上限一起夹住。多数站点走带 `target` 的 `StackLimitHooks.resolveInventoryWriteLimit` 重载（`InventoryWriteLimitMixin`、`ContainerInsertHooks.resolveLimit`、`SlotLimitMixin` → `resolvePlacementSlotLimit` 都传接收端），该重载只在接收端报告字面 64 且接收端类已登记在 `NATIVE64_WRITER_CAPABILITY_TARGETS`（`InventoryPlayer`、`TileEntityChest`、`TileEntityDispenser`、`TileEntityShulkerBox`、`TileEntityBrewingStand`）时才返回 `min(general.maxStackSize, 物品上限)`；其余情况——包括报告 64 的第三方容器——一律 `min(库存上限, 物品上限)`，仍被卡在 64。容量 getter 已被容量扩展转换、不再报告 64 的容器则按转换后的实际上限放行。玩家背包的合并与拾取路径（`canMergeStacks`、`addResource`）走另一个 resolver `StackLimitHooks.resolveInventoryClampLimit`：它不查 `NATIVE64_WRITER_CAPABILITY_TARGETS`，容量扩展启用时直接返回 `min(该 getter 报告的上限, 物品上限)`，所以这条路径的放宽来自已转换的 getter，而不是 5 类登记表。举例：`cache set minecraft:egg 256` 后塞进一个未变换、报告 64 的第三方容器，写入上限仍是 64、不会多装；塞进箱子、潜影盒走上述 native-64 路径放宽，塞进玩家背包按已转换的 getter 放宽。这与用规则把上限设高是**同一条既有行为**，不是 cache 命令新开的能力，本文也不据此重新判定任何容量站点的安全性。

**生命周期（重要）。** 写入目标是现有的 `resolvedItemLimitCache`（`StackLimitHooks` 中的同名字段）。该表由服务 epoch 驱动失效：`contentCacheFor` 发现当前 `StackLimitService` 实例与 epoch 不一致时整表 `clear()`。因此：

- `/stackupup reload` 会经 `RuleRuntimeCoordinator.publishSuccessfulReload` → `RuleRuntime.replaceRuntime`（`RuleRuntimeCoordinator.kt:57-59`、`limit/RuleRuntime.kt:32-34`）换新服务实例，下一次访问缓存就整表清空，覆盖值随之消失。reload 若因规则解析错误而未发布新快照，则运行态与缓存都不变，此时的覆盖值仍在——但这不是可以依赖的保留承诺。
- 任何规则快照替换或矿辞索引替换都走同一个 `replaceRuntime`，效果相同；包括 `state set` 使某个 gate 结果变化时触发的自动 reload，以及服务端启动时 `FMLServerStartedEvent` 触发的 reload。
- 只有内存副本，没有任何持久化写入；服务端进程结束（含重启）后不会恢复。

**服务端语义。** 命令由 `FMLServerStartingEvent` 注册到服务端命令表（`StackUpUp.kt:108-112`），只作用于服务端实例，代码里没有把覆盖值同步给客户端的网络包。专用服务器上客户端是独立进程，客户端显示的堆叠上限仍由**客户端自己加载的规则**决定，不会因这条命令改变；要让显示对得上，只能在客户端侧写相同规则。单人/内置服务器里两侧共用一个 JVM，因而共用同一份静态缓存，显示可能跟着变，但那是共享内存的结果，不是同步。两侧清表时机不同：单人游戏里重进世界会启动新的集成服务器，缓存随之清空；专用服务器上服务端缓存只在重启或显式 `/stackupup reload` 时清空，而客户端进程只在启动时加载一次规则，重进世界不会让它重新加载。因此两侧最终都回到各自规则算出的值——那是覆盖值消失（或从未同步）后的自然结果，不是把覆盖值同步过去。不要把它写成"已同步"。

## 当前有效加载顺序

下面列的是 reload 后快照中的实际规则评估顺序；不存在的文件会跳过：

1. `<save>/data/stackupup/main.su.md`。
2. `config/stackupup/*.su.md`，按文件名排序，排除 `example.su.md`。
3. 旧兼容文件 `config/stackupup-rules.su`，仅在 `config/stackupup/main.su` 不存在时加载。
4. `<save>/data/stackupup/world.su`。
5. `config/stackupup/*.su`，按文件名排序，排除 `user.su` 和 `example.su`；`main.su` 包含在这一组中。
6. `config/stackupup/user.su`。

加载器先按后缀把 Markdown 文件和纯 `.su` 文件分流，再分别合并，所以不要把源码中“发现文件”的顺序误认为最终规则顺序。每个文件内部保留原有行顺序；命中的规则会按上面顺序依次应用。

## 诊断、已知限制与后续任务

### 当前实现和已知限制

- DSL 解析错误和 gate 错误当前带来源文件名和行号；state 声明错误目前以 `[state]` 报告，不带 Markdown
  来源文件名。item 字面量错误（非法 `@` meta、引号问题）额外带出错列号与原因；其他 DSL 错误仍没有可供作者依赖的列号。
- 同一个 `RuleLineLoader` 输入批次内，规则解析遇到第一个错误后停止继续编译该批；错误前已经成功编译的规则仍会保留在报告中。
  `DslRuleSource.fromFiles` 会把纯 `.su` 文件合并到同一批，而 Markdown 文件分别处理。
- `material` 只有在运行时成功解析出 material 时才有值；缺失值不会命中 `material = ...`、`material != ...` 或
  `material in [...]`。`materialProperty` 与 `materialFlag` 同样要求 GTCEu 返回对应集合，缺失时正负比较都不命中。
- `ore = ...` 会检查 ore 名称集合中的任意元素；`ore != ...` 是对该命中判断取反，因此空集合也可能命中负比较。
- 多冒号 ResourceLocation path 按 1.12.2 语义保持为完整 item ID pattern；旧 `:meta` 简写已移除，`@` 是唯一
  meta 语法，歧义已消除。
- DSL 字面量引号已支持；`@` 后跟非整数或负数、`@` 前后缺失内容、未闭合或空引号都会 fail-fast 报错并带列号，
  不再静默回落为 pattern。

### 测试覆盖边界

以下行为目前尚无完整独立的行为测试；相关说明来自源码核对和部分测试覆盖：

- `legacy reload`：旧 `config/stackupup-rules.su` 仅在 `config/stackupup/main.su` 缺失时加载的回退路径。
- fence `# `：fenced code block 内去掉前导空格后以 `# ` 开头的行结束当前 fence 的行为。
- state reload：`state set` 改变值时，只有在任一 gate 求值结果实际变化时才触发自动 reload；重复写入相同值、写入未被
  gate 引用的状态或 gate 结果不变时不触发 reload 的行为。
- `cache` 命令的运行时效果：条目写入后客户端/服务端显示面是否一致、reload 清表后游戏内观察到的数值变化，都还没有
  真实运行记录；当前只由源码（`resolvedItemLimitCache` 的 epoch 清表与命令层分发）核对。

### 剩余解析器任务与验证边界

以下列出尚未实现的解析器/诊断范围；T7.2 字面量语法与 T7.3 范围 AST 已在源码中实现，但任务清单仍标记为 `PARTIAL`，等待独立复核，不在此宣称验收通过。

- T7.1 的两段式 tokenizer 尚未实现：当前 tokenizer 未先按 `->` 分出条件侧与动作侧，再分别使用条件字面量模式和动作表达式模式；`+`、`-`、`*`、`/` 的词法边界仍由当前单趟 tokenizer 处理。本文示例描述现行语法，不代表 T7.1 已完成。
- 其他 DSL 错误的列级定位仍未实现；当前只有 item 字面量错误（非法 `@` meta、引号问题）带列号。
- T7.2 的 `ItemLiteralSyntax` 与 T7.3 的 `RangeConditionAst` 均已存在；`DslParser.parseChainedComparison` 会构造范围 AST。相应源码与测试可定位，但独立复核状态以 `docs/agent/重构任务清单.md` 为准。
