# StackUpUp Agent Entry

> 状态：PARTIAL（当前基线见源码与 CDR；T8.0、T8.2、T13、T15、T16 仍有未闭合项，状态以重构任务清单为准）

当前基线：MixinBooter **11.17** + CleanMix **0.7.2**，manifest `MixinConnector` 装载 `StackUpUpMixinConnector`（`IMixinConnector`）；10.7 与 `IEarlyMixinLoader`/`ILateMixinLoader` 仅为历史基线。T14 审计文件不属于当前任务队列或准入门。

## 入口

- 规范：[AGENTS.md](../../AGENTS.md)（唯一规范）；硬门槛：[2026-04-18-hard-rules.md](2026-04-18-hard-rules.md)。
- 任务与状态：[重构任务清单.md](%E9%87%8D%E6%9E%84%E4%BB%BB%E5%8A%A1%E6%B8%85%E5%8D%95.md)。
- 决策：[compatibility-decision-record.md](compatibility-decision-record.md)；Mixin 生态：[mixin-生态与注入最佳实践.md](mixin-%E7%94%9F%E6%80%81%E4%B8%8E%E6%B3%A8%E5%85%A5%E6%9C%80%E4%BD%B3%E5%AE%9E%E8%B7%B5.md)；对照研究：[借鉴仓库与重构对照.md](%E5%80%9F%E9%89%B4%E4%BB%93%E5%BA%93%E4%B8%8E%E9%87%8D%E6%9E%84%E5%AF%B9%E7%85%A7.md)；编排：[子代理库.md](%E5%AD%90%E4%BB%A3%E7%90%86%E5%BA%93.md)。
- 用户文档：[README.md](../../README.md)、[README.en.md](../../README.en.md)、[CHANGELOG.md](../../CHANGELOG.md)、[DSL-v2-规则示例.md](../DSL-v2-%E8%A7%84%E5%88%99%E7%A4%BA%E4%BE%8B.md)、[StackUpUp-实现与兼容性说明.md](../StackUpUp-%E5%AE%9E%E7%8E%B0%E4%B8%8E%E5%85%BC%E5%AE%B9%E6%80%A7%E8%AF%B4%E6%98%8E.md)、[runServer-自动化回归.md](../runServer-%E8%87%AA%E5%8A%A8%E5%8C%96%E5%9B%9E%E5%BD%92.md)。

## 未闭合项

- T8.0：真实客户端 F3+T 判据日志已出现，但触发者归属/可重复性和同语种前后状态比较仍未闭合（PARTIAL）；T8.2 等待基线（BLOCKED）。
- T13 收缩矩阵未闭合（BLOCKED）；T15 结构已落地、验证未完成（PARTIAL）；T16 未开始（UNKNOWN）。
- T14.1–T14.3、T14.5–T14.7 是历史审计快照或已知限制汇总，不是待办任务或准入门；T14.4 已删除，因其 11.13/0.7.1 provider 记录由 CDR 的迁移记录取代。
- 第三方 jar 无源码项保持 `无源码不可判定`；未实际运行的验证不得写成通过。

## docs/agent 文档处置

| 文档 | 处置 | 理由 |
|---|---|---|
| `START_HERE.md` | 保留并更新 | 作为入口列出当前状态和文档性质；任务状态指向任务清单。 |
| `2026-04-18-hard-rules.md` | 保留并更新 | 仍是项目特有执行规范；修正 coremod transformer 已启用的旧表述。 |
| `compatibility-decision-record.md` | 保留 | 已决兼容决策用于避免重复讨论；旧架构与旧版本事实保留为明确标注的历史证据。 |
| `重构任务清单.md` | 保留 | 当前任务状态和未闭合项的唯一文档入口。 |
| `mixin-生态与注入最佳实践.md` | 保留并更新 | 仍指导 Mixin 调查/实现；明确窄 getter transformer 例外及 T14.7 非准入门。 |
| `子代理库.md` | 保留并更新 | 复用代理角色与输出契约；文档收口代理允许更新 START_HERE 等任务点名索引。 |
| `t2a-容量站点登记表.md`、`t2b-原版目标表.md` | 保留 | 当前容量证据登记与原版目标表仍支撑开发；表内历史快照按文内标注读取。 |
| `t8.0-真实f3t基线记录.md` | 保留 | 保存实际客户端事件与未闭合证据，不把外部操作误报为自动化通过。 |
| `t14.1-mixin-inventory.md` | 降级为历史 | 2026-09 inventory 快照含历史注册/类计数；不作为当前配置审计结果。 |
| `t14.2-注入语义分类.md` | 降级为历史 | 保存 M1/M2 迁移的分类依据；其中 Redirect 表格描述的是旧实现。 |
| `t14.3-高风险路径审计.md` | 降级为历史 | 保存 T3/T10/T12 阶段审计过程；当前实现及未知项以源码、CDR 和任务清单为准。 |
| `t14.4-extras-provider审计.md` | 删除 | 只描述 11.13/0.7.1 中间阶段，且与 CDR §8.6.1、§8.8、§8.9 的迁移/provider 证据重复；引用已转到 CDR。 |
| `t14.5-配置诊断审计.md` | 降级为历史 | 保留 10.7 的负向运行实验和配置诊断过程；不作为 11.17 现状或当前准入结论。 |
| `t14.6-借鉴准入审计.md` | 降级为历史 | 其阶段裁决已由 CDR/本对照研究保留；不生成当前迁移任务或准入门。 |
| `t14.7-发布前矩阵.md` | 降级为历史限制摘要 | 保留已知限制备忘；文件自述与本入口均明确它不是发布/回扩门。 |
| `借鉴仓库与重构对照.md` | 降级为历史研究 | 参考仓库结论是特定时点研究；已删重复的 T14 任务规格，当前决策以 CDR 和 AGENTS 为准。 |
| `skills/**/SKILL.md` | 保留，未改 | 由 AGENTS Skill 索引触发；明确不在本次 mission 范围。 |
