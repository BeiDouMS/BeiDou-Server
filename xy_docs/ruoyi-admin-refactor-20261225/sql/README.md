# BeiDou 管理端与游戏端 SQL 盘点

[千人同图端到端延迟与存档](split-combat.md)记录两轮 31 分钟完整 083 加密联测、混合存档对照、线程数与冷启动异常、宠物和 HEXA 事务回归。可查看[汇总数据](split-combat.csv)、[客户端窗口](split-client.csv)、[服务端采样](split-server.csv)和[进程采样](split-resource.csv)。

[083 加密联测与事务验收](encrypted-combat.md)记录入站隔离、普通 MTS 上架取件、独立迁移与千人施法存档结果，可下载[三次压测数据](encrypted-combat.csv)。

上一轮的[千人同图联测与物品一致性记录](continuous-combat.md)包含队列、锁等待、索引及数据库回读结果。

## 验收目标和边界

| 编号 | 目标 | 核验方式 |
|---|---|---|
| G1 | 回答硬编码 SQL 分布与规模 | 仅扫描服务端生产 Java，分别统计 JDBC 调用、字面 SQL、拼接候选、Mapper 注解。记录计数单位和例外 |
| G2 | 确定可迁移边界 | 人工追踪一条管理查询、一条角色存档和一条市场事务，对照分层与回滚要求 |
| G3 | 可复跑、可复核 | 本地标准库工具只读源码，只向标准输出给出计数、文件名和行号。自测注释、普通字符串、多行字符串、注解和拼接。无数据库、服务启动或业务源码修改 |

先按包和职责划分，再统计同一工作树。交叉核验可复查的调用点，最后给出拆分顺序及未验项。

## G1　初次工作树快照

2026-12-25 10:57，`feature/integration_client`，基点 `c78b980f07`，包括当时未提交的修改。后续重构可直接复跑看差异。统计范围为 `gms-server/src/main/java/org/gms` 的 Java 文件，按磁盘遍历。忽略规则遮蔽了 `net/packet/out` 和 `wzparser/tools` 等目录中的 14 个文件，直接使用默认 rg 文件清单会得到不同的样本数。

**结论**　409 处 `prepareStatement` 中，346 处（84.6%）在 net、client、server、scripting 四个游戏包。管理 API 的 40 个控制器均未出现直接 JDBC 调用。125 个接口已继承 MyBatis-Flex 的 BaseMapper，可继续复用。Service 也被游戏侧调用，不能把其中全部 JDBC 都归给管理界面。

| 子目录 | Java 文件 | JDBC 命中文件 | getConnection 调用 | prepareStatement 调用 | SQL 开头字符串 | 拼接候选 | SQL 注解 |
|---|---:|---:|---:|---:|---:|---:|---:|
| controller | 40 | 0 | 0 | 0 | 0 | 0 | 0 |
| service | 85 | 8 | 29 | 40 | 41 | 5 | 0 |
| dao/mapper | 125 | 0 | 0 | 0 | 10 | 0 | 10 |
| dao 其余 | 128 | 3 | 6 | 17 | 17 | 0 | 0 |
| net | 341 | 24 | 75 | 149 | 153 | 11 | 0 |
| client | 265 | 21 | 78 | 123 | 127 | 6 | 0 |
| server | 239 | 23 | 60 | 72 | 87 | 13 | 0 |
| scripting | 25 | 2 | 2 | 2 | 2 | 0 | 0 |
| 其他 | 293 | 3 | 6 | 6 | 6 | 2 | 0 |
| 合计 | 1541 | 84 | 256 | 409 | 443 | 37 | 10 |

- JDBC 命中文件按 `.getConnection()`、`.prepareStatement()` 和 `.createStatement()` 的文件并集计。79 个文件有 prepareStatement，84 个文件有 getConnection。本轮未检出 createStatement。方法调用点数量与运行时执行频率是不同的度量。
- 86 个文件有 443 个以 SQL 关键字开始的字符串，其中包含 7 个 Mapper 文件的 10 处注解。37 个拼接候选位于 18 个文件，按同语句存在变量拼接、append 或格式化识别。候选可能仅组装占位符、固定条件或内部表名，须逐项复核。上述指标存在交集，不能相加求 SQL 总数。
- 程序去掉 Java 注释、识别普通字符串和文本块，未解析完整 Java AST。会漏掉跨方法组装、间接封装、片段拼接，也可能误命中自然语言或同名方法。未计入 Mapper XML、脚本、Flyway、测试、运行时生成语句或配置文件。扫描不访问数据库，不验证执行计划或索引。
- Service 中 40 处调用分布为 MesoMarketStore 15、AuctionService 10、PartyQuestService 5、GuildSkillService 4、MarketTradeLogService 3、CharacterService 1、ConfigService 1、ExpeditionBossService 1。治理优先级还取决于事务粒度、线上频率和故障影响。

## G2　按业务边界迁移

| 入口与现有调用链 | 建议迁移单位 | 验收与失败路径 |
|---|---|---|
| [账号列表](../../../gms-server/src/main/java/org/gms/controller/AccountController.java#L39) → [AccountService](../../../gms-server/src/main/java/org/gms/service/AccountService.java#L59) → AccountsMapper 关联分页 | 低风险只读试点。保留请求分页和筛选，统一请求 DTO、查询服务与白名单响应 VO。既有 Mapper 和分页插件继续使用 | 比较分页总数、关联字段、空页和时间区间，避免关联查询退化为逐行查库。核对用户可见字段和已有操作按钮 |
| [配置列表](../../../gms-server/src/main/java/org/gms/controller/ConfigController.java#L38) → [ConfigService](../../../gms-server/src/main/java/org/gms/service/ConfigService.java#L68) | 现有 MyBatis-Flex 条件分页可提取为管理查询接口。仅在复杂联表或动态筛选需要时将语句集中到专用 Mapper 文件 | 保留语言、配置类型、子类型、模糊匹配、空结果和响应信封。验证独立于导入写路径 |
| [配置导入](../../../gms-server/src/main/java/org/gms/controller/ConfigController.java#L77) → [ConfigService.importYml](../../../gms-server/src/main/java/org/gms/service/ConfigService.java#L156) | 分开解析校验与持久化。当前在 177、205 行组装配置值，210 行起逐条取连接执行，222 行发起异步重启。改造时复用配置 Mapper，按原 world 和 server 的不同条件绑定参数，在一个 Spring 事务内分批提交 | 保留名称映射、精度和脚本列表类型。遇错全部回滚，禁止触发重启。成功仅在事务提交后按原约定重启一次。重复请求与并发导入需单测 |
| [角色存档](../../../gms-server/src/main/java/org/gms/client/Character.java#L8479) 与 [市场订单](../../../gms-server/src/main/java/org/gms/service/mesomarket/MesoMarketStore.java#L244) | 高风险。保持同一连接的提交和回滚、锁定顺序和每角色有序性。先按完整事务提取仓储，避免逐条改成会另取连接的 Mapper | 断线、并发成交、重复保存、部分失败与回滚后测试物品和货币守恒。既有独立 best-effort 子任务另行界定 |
| [应用启动](../../../gms-server/src/main/java/org/gms/ServerApplication.java#L72) | 早于 Spring 完成装配。启动引导与正常管理服务分开，保留独立生命周期 | 新环境建库、既有环境启动、权限失败均需隔离验证。不得假设启动前可注入正常的 Mapper |

当前建议保留 Java 21、Spring Boot 3、MyBatis-Flex 和 Flyway。采用若依风格的控制器、服务、Mapper 与 DTO/VO 分工。常规分页直接用类型化查询，复杂语句归入专用 Mapper，建立新业务代码不新增散落 JDBC 的约定。若依式模块拆分可以先用包边界实现，再按依赖关系抽 Maven 模块。游戏主循环、地图调度、跨角色经济事务不应塞入通用后台 CRUD。

## G3　复跑与核对

在服务端仓库根目录使用 Python 3.10 或更新版，脚本仅依赖标准库。默认输出分组和总数，未出现的指标按零处理。`--details` 追加相对文件名与行号，不记录 SQL 原文、配置值和连接信息。

```powershell
python xy_docs/ruoyi-admin-refactor-20261225/sql/scan_sql.py --self-test
python xy_docs/ruoyi-admin-refactor-20261225/sql/scan_sql.py
python xy_docs/ruoyi-admin-refactor-20261225/sql/scan_sql.py --details
```

本轮自测通过。对照未去注释的文本命中，额外一处 prepareStatement 位于 [NewYearCardRecord.java](../../../gms-server/src/main/java/org/gms/model/pojo/NewYearCardRecord.java#L253) 的块注释内，已剔除。复核了 Mapper 数量、八个 JDBC Service 文件以及上表入口的源码。上述迁移建议仅覆盖盘点时的代码，业务迁移的实际进展以主任务记录为准。未执行 SQL、启服、构建或线上验证。
