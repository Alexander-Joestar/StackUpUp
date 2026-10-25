# AGENTS.md

## 范围与证据

用户要求优先，其次是本文件与更深层 `AGENTS.md`。本规范适用于调查、计划、文档和实现任务。
证据仅限源码、测试和运行输出；证据不足写 `UNKNOWN`。第三方 jar 无源码时写 `无源码不可判定` 并列出缺失依赖，不得把计划、推测或历史记录当作当前事实。

## 交接、状态与租约

开工前记录目标与验收条件、允许修改路径、禁止事项、基线证据、安全不变量（容量守恒、数据不丢失、广告容量不高于真实写入容量、remainder 等式）和验证命令。交接包含状态、变更、证据（文件与行号）、验证、剩余风险和复核。
状态只能是 `PASS`、`FAIL`、`BLOCKED`、`UNKNOWN` 或 `PARTIAL`；作者不得自称 `PASS`。`PASS` 须范围内完成、证据充分且经非作者复核；`FAIL` 未达验收，`BLOCKED` 缺权限/依赖/环境/输入，`UNKNOWN` 证据不足，`PARTIAL` 仅完成可确认部分。
同一文件同时只允许一个作者。编辑前阅读目标文件并检查工作副本改动，只改租约范围内内容；保护既有未提交改动，不覆盖、清除、回滚或重写历史。未经授权不得提交、推送、删除文件或改外部共享状态；文档任务不得夹带生产实现或修改租约外源码、测试、构建配置。
普通检出用 `jj st` / `jj diff` 查看状态与差异。Tower worktree 没有 `.jj`，可在其中用 Git 暂存和提交；分支审阅从主检出执行 `jj diff --from <base> --to <branch>` 与 `jj log -r 'base..branch'`，不要用 worktree 内的 `git log` / `git diff` 代替。

## 项目基线

Minecraft 1.12.2、Forge 14.23.5.2847；Kotlin 业务代码与 Java Mixin handler 分工；JUnit 5 测试位于 `src/test/kotlin`。
构建需 **JDK 25**：RFG **2.0.2** 要求 Gradle >= 9.2（wrapper 为 9.4.0），JDK 21 会在配置阶段因 `UnsupportedClassVersionError` 失败。项目 Java toolchain 仍固定为 8（`build-logic/convention/src/main/kotlin/jvm.gradle.kts:9`）；这不改变客户端运行期要求。
IDE MCP 是首选 Gradle 执行路径：其 JVM 为 JDK 25，linked Gradle 项目指向主检出 `C:\dev\mc\1.12.2\StackUpUp`。在 worktree 上运行时，`run_gradle_tasks` 必须通过 `scriptParameters` 指定 `--project-dir <worktree 路径>`；合并后仍须在主检出复验。
当前 Mixin 基线为 MixinBooter **11.17**、CleanMix **0.7.2** annotation processor，入口是 Sponge Mixin `IMixinConnector`（`StackUpUpMixinConnector`）。不得把旧版 10.7 的 `IEarlyMixinLoader`/`ILateMixinLoader` 写成当前实现。

容量扩展开关位于 `config/stackupup.cfg` 的 `compat.inventoryExpansion.enabled`，默认 `true`；新配置采用默认值，已有配置中的显式 `false` 保持关闭。
显式 `false` 仅作为重启时的紧急回退，只关闭可选容量扩展，不会关闭所有核心写入或安全路径；OFF 不证明每个原版库存都能超过 64。
该开关不影响 ItemStack DSL、NBT、网络或 NoDrop。

容量黑名单只接受 `compat.inventoryStackLimitBlacklist.modIds`。空列表是 no-op；非空时按 Forge owned packages 对 receiver 或受支持公开 owner 选择性 bypass 容量 getter hook，并跳过对应的 capacity-late 配置，不全局关闭其他 Mod，也不关闭普通或安全兼容路径。更改配置须重启。

## DSL 规则链

规则文件经 `RuleSourceLocator`、`RuleReloadPipeline` 编译为不可变 `RuleSnapshot`，由 `RuleRuntime` 原子替换，再经 `StackLimitService` 和 `StackLimitHooks` 执行。
`RuleRuntimeCoordinator` 独占 reload、报告、规则文件和示例同步；`StackUpUp` 只管 Forge 生命周期。后命中的 set/加/减/乘/除作用于前一结果。
Parser 只产 AST，compiler 产编译规则；matcher 和缓存键直接读取 `StackContext`，昂贵上下文走 provider plan。reload 报告有 errors 时不得发布部分快照。
DSL 字面量遵循实际 grammar 与 `ResourceLocation` 行为，不得按冒号数量猜 meta。

## 容量与 remainder 不变量

- 对外广告容量不得大于真实写入容量；容量必须来自目标对象的实际写入路径。
- 仅当库存上限为正时取 `min(dynamicLimit, inventory.getInventoryStackLimit())`；未知 `IItemHandler` 不动态扩容，兼容目标须先证实真实 `getInventoryStackLimit()`/`getSlotLimit()`。
- `insertItem` 与 `setStackInSlot`/vanilla setter 是不同写入路径，证据不可互换。
- 区分 `simulate` 与真实写入；真实 `insertItem(..., false)` 必须满足 `storedDelta + remainderCount == offered`。写入后不得重算余量、回填、重试或补偿。

## Mixin 与 coremod 入口约束

目标、方法和 descriptor 明确时使用显式 Mixin；不得恢复 dynamic ASM 兼容链路或按旧 loader 规则推断 11.17 行为。
包裹原调用用 `@WrapOperation`，改表达式结果用 `@ModifyExpressionValue`，不得新增 `@Redirect`；静态 handler 用 Java `private static`，重载注入写完整 descriptor。
`src/main/java` 的 Mixin handler 保持纯 Java，不依赖 Kotlin 集合、序列、文本、IO、范围、lambda、方法引用或 `use {}`；不得引入 `WhenMappings` / `NoWhenBranchMatchedException`。
`StackUpUpCore` 负责 Forge coremod 入口和冲突状态；无冲突且容量扩展开启时注册窄范围 `InventoryStackLimitTransformer`，只改写容量 getter，不改写写入方法，不做其他兼容性字节码改写。禁止用反射替代功能、测试或审查。

## 编码规范

- Kotlin 业务代码使用惯用语法；适合时优先不可变值和标准库，避免照搬 Java getter/setter、样板类或冗长控制流。清晰优先，不为“现代”强行改写。
- 实现应简洁、可读、易维护；不要压缩成难读的一行或为微小收益牺牲清晰度。
- 只在真实复用、变化点或边界隔离需要时引入抽象，避免过度封装。
- 避免炫技式泛型、隐式 DSL 和不必要的设计模式；新语法或抽象应让调用方和维护者更简单。
- 只针对明确输入约束或可复现故障增加校验；优先 Fail Fast，不做重复判空、猜测性回退/重试或无必要的运行时开销。
- 性能优化须针对已测量或源码可证的热点；新增分支、分配或维护负担须证明收益。

## Fail Fast 与验证

输入、规则、目标签名、依赖状态或 selector 不合约束时尽早报出可定位错误；不得静默回退、吞错、空 `catch` 或使用占位实现。仅明确缺失的可选依赖可 skip；链接错误和未知 probe ID 必须失败。
行为测试必须调用真实代码；配置、Mixin 注册和字节码护栏是结构检查，须单独标明。生命周期测试、自动化矩阵和客户端 F3+T 只在实际执行后记录通过。
Kotlin/Java 使用项目 Spotless/ktlint，保持 UTF-8、LF 和文件末尾换行；修改后检查最终内容、差异及租约外变更。
Gradle 生命周期任务（`spotlessApply`、`test`、`check`、`build`）通过 IDE MCP 的 `run_gradle_tasks` 执行；`projectPath` 指向主检出，worktree 通过 `scriptParameters="--project-dir <worktree>"` 指定目录，并以实际 `rootDir` 为准。
MCP 超时、空响应或 `-32001 Request timed out` 不代表 Gradle 失败，daemon 可能仍在运行；核实 `rootDir`、任务终态和 daemon 日志后再判断。不用命令行 `./gradlew`；仅 IDE 不可用时才在 JDK 25 下回退命令行。合并后在主检出复验。
代码任务合并前须有该 worktree 对应被审 tip 的 `run_gradle_tasks` 成功记录（`exitCode 0`，任务为 `test` 或 `check`）；仅 review clean 不构成构建证据，rebase 后须重跑。

## 工具选择

读依赖实现用 CFR：`cfr "<jar>" --jarfilter ".*<ClassName>.*"`。CFR 失败时不换未经验证的反编译器；用 `javap -c -p -s -v -classpath "<jar>" <ClassName>` 核对字节码。`javap -c -p` 可确认成员存在，`-s -v` 可核对 descriptor 和 `ACC_*` 标志，不代替阅读实现。
查代码语法和注解结构用 ast-grep；查日志、配置和字符串等纯文本用 grep/ripgrep。
已安装并实测有效：cfr 0.152、ast-grep 0.51.0、difft 0.71.0、tokei 12.1.2、hyperfine 2.0.0、yq 4.54.1、hexyl 0.17.0。
hyperfine 用于完整 runServer / 客户端启动耗时；函数级基准不能替代启动耗时。
不要推荐 fzf、skim、lazygit、yazi、bottom 等交互式 TUI 或 delta；starship、zoxide、carapace-bin 也非 agent 工具需求。

## 容量/Mixin Skill 索引与触发顺序

- 审计：[mod-capacity-audit](docs/agent/skills/mod-capacity-audit/SKILL.md)（只读）；修复：[mod-capacity-fix](docs/agent/skills/mod-capacity-fix/SKILL.md)（仅在审计明确 `UNSAFE` 后使用）。
- 顺序：先按审计 Skill 取证；`SAFE` 停止，`UNKNOWN` 先补证据，只有 `UNSAFE` 才进入最小修复；修复后先做静态验证，再单独记录用户实际运行测试。

## 文档索引
入口 [START_HERE](docs/agent/START_HERE.md)，硬约束 [hard-rules](docs/agent/2026-04-18-hard-rules.md)，决策 [CDR](docs/agent/compatibility-decision-record.md)，任务 [清单](docs/agent/%E9%87%8D%E6%9E%84%E4%BB%BB%E5%8A%A1%E6%B8%85%E5%8D%95.md)，子代理 [库](docs/agent/%E5%AD%90%E4%BB%A3%E7%90%86%E5%BA%93.md)。
实现 [说明](docs/StackUpUp-%E5%AE%9E%E7%8E%B0%E4%B8%8E%E5%85%BC%E5%AE%B9%E6%80%A7%E8%AF%B4%E6%98%8E.md)，回归 [runServer](docs/runServer-%E8%87%AA%E5%8A%A8%E5%8C%96%E5%9B%9E%E5%BD%92.md)，DSL [示例](docs/DSL-v2-%E8%A7%84%E5%88%99%E7%A4%BA%E4%BE%8B.md)。
