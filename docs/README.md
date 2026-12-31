# Car 开发手册 · 规格 v1
目标：先玩通一局，再量产 100 章 × 100 关。以下是开发基线，不代表功能已经交付。历史讨论页仅供追溯，与正文冲突时以根目录 AGENTS.md 和本手册为准。
[0.7 十关递进试玩](../README.md) · [生产场景](../features/content.feature)

[0.9 独立验收记录](../artifacts/v09/bdd.md) · [0.7 至 0.9 视觉与高刷实施计划（规划稿）](plans/v09.md)

[0.6 连续出车与动画性能交接](plans/v06.md) · [新 Agent 开发 Prompt](plans/v06-prompt.md) · [0.6 试玩与验收入口](../README.md)


|问题|依据|可观察的验收入口|
|---|---|---|
|做哪些功能|[产品](01-product.md)|[玩家](../features/play.feature)|
|一手如何结算|[规则](02-rules.md)|[教学样关](examples/tutorial.json)|
|代码放哪里|[架构](03-architecture.md)|回放与继续游戏|
|手机怎么玩|[交互](04-mobile.md)|玩家场景|
|数据怎么传|[协议](05-formats.md)|[生产](../features/content.feature)|
|花纹如何设计|[美术](06-art.md)|缩略图与手机实图|
|怎样批量出题|[生成](07-generation.md)|生产场景|
|有解如何证明|[形式化](08-verification.md)|证书验收报告|
|何时可以发布|[交付](09-release.md)|[发布](../features/release.feature)|

按[路线图](plans/roadmap.md)推进；另见[决策记录](decisions/baseline.md)、[参考分析](references/README.md)。首轮待确认：主力真机型号、最低 Android 版本、视觉样稿。规则 v1 为本项目设计选择，不声称已还原参考游戏。

[BDD 独立文档验收记录](bdd-review.md) · 文档通过，产品待实际运行。
