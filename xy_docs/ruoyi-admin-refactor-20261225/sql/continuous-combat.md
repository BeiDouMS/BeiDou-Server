# 持续战斗与交易一致性

基线为 34c8fac111。上一轮 1,000 个客户端的双轮突发收包完整，但确认 P99 为 3.55 至 6.46 秒。前置核对广播的收件队列、写出模型和数据库等待，区分压测器排队和真实服务路径。

| 编号 | 修改点 | 可观察的验收条件 |
| --- | --- | --- |
| G1 | 地图扇出与 Netty 会话发送 | 限制待发送数据，批量写出，慢端有明确处置，可靠消息保序，断开、换图、关闭无残留 |
| G2 | Duey 领取与丢弃 | 校验收件人和物品快照，领取和库存、钱包在同一事务内提交，重复、失败、回执未知有保护 |
| G3 | MTS 购买与钱包 | 防止自买、双售、双方重复记账及余额覆盖，提交后再更新在线投影 |
| G4 | 容器版本 | 通过 Flyway 建立版本，旧空或缺项快照不得覆盖新内容，回滚后合法重试，检查转移和并发存档 |
| G5 | 工程独立构建 | 从提交独立提取服务端源码和依赖清单，验证无其他工作树文件也可编译、执行测试 |
| G6 | 1,000 客户端持续同图 | 隔离回环网络、战斗与全量角色存档重叠运行，记录收发、慢端、队列、分位数、存档和数据库回读，禁用真实账号 |
| G7 | 审阅与切换 | 独立复核后按功能本地提交。仅在空闲频道切换并验证握手和迁移 |

数据库迁移只通过项目 Flyway 执行。先在独立临时库验证，失败时保留原服务。上线前后不清理其他开发任务的更改。

## 发送与事务边界

频道连接通过 `ChannelOutbox` 发送。广播共用一份不可变内容，编码时每个会话获得独立字节数组。每连接同时排队上限为 8,192 包和 1 MiB（明文字节加每包 4 字节，未计对象、编码器及内核缓冲）。事件循环每批最多 128 包，累计达到 64 KiB 后让出执行权。不可写时暂停，恢复时只唤醒一个发送任务。持续不可写 5 秒、超过任一上限或写失败都仅关闭该连接。正常关闭先排空，另设 5 秒最终期限。计时在事件循环中执行，循环受阻时可能推迟。服务端保留顺序，不跳过增量移动包。

| 功能 | 写入与失效规则 | 验证入口 |
| --- | --- | --- |
| 快递 | 先核对包裹、收件人和内容，角色库存、金币、寄件或销账使用同一连接，提交不明冻结旧投影 | DueyScratchMysqlTest |
| MTS 购买 | 直购和购物车共用报价、归属、在线状态、账户顺序锁及版本校验，买卖双方与成交凭据原子提交 | MtsOperationTest、MtsPurchaseServiceTest、MtsPurchaseScratchMysqlTest |
| 容器 | 空容器保留版本，回滚不发布，跨容器移交推进源版本。商店先核完整明细，离线编辑同事务使旧版本失效 | ItemContainerVersionTest、ItemContainerVersionScratchMysqlTest、ItemInstanceScratchMysqlTest、AdminInventoryScratchMysqlTest、FredrickProcessorTest |
| 工程 | 仅提取根与模块 POM、gms-server/src。补齐忽略规则误排除的解析器 Java 文件和角色、装备接口 | 离线 Maven test-compile，另跑指定回归 |

V1.12.111 建立容器版本，V1.12.112 增加账户 MTS 版本及唯一成交凭据，V1.12.114 为角色存档清理补索引。启动前确认所有写端同步升级。升级后旧写端无法维护版本，回退时需暂停相关写入并核对库存与成交记录。普通商品的旧上架、取件路径还存在分段提交，不能把购买事务结论扩大至所有市场操作。

## 联测口径与复现

使用单独的空白 MySQL 实例，仅监听 127.0.0.1。设置 BD_SCRATCH_MYSQL_PORT、BD_SCRATCH_MYSQL_DATADIR 和 BD_SCRATCH_MYSQL_PASSWORD，测试会先校验实际数据目录，再新建独立随机库，用后删除。严禁指向业务库。使用 JDK 21 和已缓存依赖，在仓库根目录运行下列命令。

```powershell
mvn.cmd -o -f gms-server/pom.xml test-compile
mvn.cmd -o -f gms-server/pom.xml '-Dtest=MapleMapSustainedCombatTest' '-Dmaple.sustained=true' '-DreuseForks=false' '-DargLine=-Xms256m -Xmx1100m -XX:ActiveProcessorCount=6' surefire:test
```

- 1,000 个活跃 TCP 客户端每人 8 次移动与攻击，按 60 秒均匀发起。每角色平均 7.5 秒操作一次。另设 5 个只连接、不读数据的慢端。4 个 Netty 事件循环、4 个战斗工作线程、4 个存档线程，连接池上限为 4。
- 走 MovePlayerHandler、MapleMap.damageMonster、实际发包队列和 Character.saveCharToDB。每端按来源计数，核对最终地图位置、怪物血量和回执顺序。每角色两次保存，含 4 装备、4 消耗品、技能、HEXA、任务进度与勋章地图、键位、卡册、区域和传送点。按角色回读数据库和容器版本。
- 测试使用简化帧、合成角色与模板、模拟在线目录和测试数据源。未覆盖加密握手、完整技能输入校验、客户端渲染、跨机网络或全量宠物、家族、仓库、商城等可选数据。正式服部分入站处理仍会在事件循环执行同步业务，线上尾延迟需要继续观测。
- dispatch 从客户端发送到开始处理，game 包含广播入队，ack 从发送到该请求端收到队列标记，save 计时覆盖角色保存调用。receiptEnd 统计最后一个正常接收端完成校验的时点。事件循环延迟按每 100 毫秒定时任务的额外等待估算。总排队量每 100 次输入抽样，单连接峰值按每次入队记录。
- 历史双轮突发使用同步套接字与较轻的存档负载。下列持续数据不能直接换算为相对历史的性能提升倍数。

## 实测结果

同机 MySQL 8.0.39，独立进程与随机库，关闭二进制日志，64 MiB InnoDB 缓冲池。每轮均通过完整性断言，处理 8,000 条请求，收到 16,000,000 个游戏包及 8,000 个确认标记。最终怪物 HP 为 5,996,000，活跃端超载断开数为 0，5 个不读数据的端点均触发隔离，全部活跃发送队列在结束时为空。详细数据见 [三轮测量](continuous-combat.csv)。

| 阶段 | 调度 P99 毫秒 | 请求端确认 P99 毫秒 | 单端峰值包数 | 战斗期间存档次数 | 存档 P99 毫秒 | 最后存档秒 | 全程秒 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 发送队列已分批，移动仍等待角色锁 | 43161.652 | 43282.839 | 1008 | 2000 | 404.849 | 96.473 | 97.190 |
| 位移状态单独加锁 | 44.297 | 194.617 | 118 | 942 | 738.050 | 140.326 | 140.327 |
| 另补齐压测库既有索引和七张表的角色索引 | 46.679 | 146.584 | 80 | 1999 | 219.613 | 60.003 | 60.234 |

最后一轮收到全部包的时间为 60.234 秒。请求端确认 P50 / P95 / P99 分别为 34.293 / 80.723 / 146.584 毫秒。按连接记录的最大积压为 80 包和 2,240 字节，所有正常连接合计采样峰值 24,426 包，事件循环延迟 P99 为 30.976 毫秒。尚不能据此保证公网或生产服 P99。

第一轮的 43 秒尾延迟集中在调度阶段。压测中的战斗与存档线程按相同的角色顺序扫描，移动方法与 JDBC 存档共用角色对象锁，工作线程遇到存档中的角色就会等待。专门持有角色锁的测试在原实现 3 秒超时，拆出移动状态锁后通过。三轮均未错开角色顺序，也没有降低输入量。第二轮的网络已经及时收齐，存档仍排到了战斗结束后。

第三轮补装原有键位和好友索引，新增 V1.12.114 为七张明细表补可复用的角色首列索引。逐角色 DELETE 可以按所属人查找。实际业务库在本轮检查时已具有键位和好友索引，不能将第三轮全部改善归因于新增迁移。三轮各执行一次，本机另有开发进程和并行交易代码变化，表中只能报告本次观测值。

## 联调与上线核对

曾在本机角色列表读取时观察到 claimMissing 返回 MySQL 1213。补登记改成按物理行升序批量插入，遇到相同物品保留先写入的实例和凭据，并重新读取验证。只有自动提交且错误码 1213、SQLState 40001 时才允许再读两次。显式事务由外层回滚，拒绝把业务冲突当作可重试死锁。该低频路径在持续测试后发现，另用并发首次登记和事务边界测试验证。

切换前需要核对 8484 及 7575–7577 无在线会话，检查 OpenIDEA 编译结果和本地 Flyway 迁移状态。联调连接存续时保留原进程。实际切换后需验证运行进程、登录及频道握手、迁移版本与日志。

2026-12-26 00:57 本机确认频道和登录连接已空闲后，经 OpenIDEA 重启 ServerApplication。进程 23872 监听登录、三个频道和 8686，8484、7575、7576、7577 均实收版本 83 握手。玩家门户公开文章接口 HTTP 200，业务码 20000。Flyway 1.12.111、112、114 已成功，实际库读回两个新表、钱包版本列和九张表的角色索引。检查范围内启动日志无新异常。未对真实玩家账户执行领取、交易或充值。

本机工作区另有并行任务未跟踪的 `V1.12.113__character_limit_break.sql`，本机 Flyway 也已应用。该文件未纳入本轮提交和独立包。部署到全新数据库时另需核对角色基础上限列 `characters.limitBreak` 的迁移。当前角色存档测试按已有夹具显式建此列。

## 独立验证与提交

压力测试最后一轮使用 `3ed6f5794b`。之后的登录并发补登记修复及其测试单独验证。空目录最终验证使用 `163995faba`。命令只提取服务端源码、资源和两个 POM，运行时仍需要 MySQL、游戏数据和本地配置，不能据此判定空白机器已可直接开服。

```powershell
git archive --format=zip -o server-check.zip 163995faba -- pom.xml gms-server/pom.xml gms-server/src
Expand-Archive -LiteralPath server-check.zip -DestinationPath server-check
mvn.cmd -B -ntp -o -f server-check/gms-server/pom.xml test-compile
```

共核对 2,221 个工程文件，未出现额外或缺失文件。编译 1,757 个主源码和 148 个测试源码。下述 79 个测试类共 287 项，失败、错误和跳过均为 0。包括 7 项 ItemStoreServiceTest、八路同时登记装备的 MySQL 测试，以及存档持锁时的位移测试。另执行 `mvn.cmd -B -ntp -o -f server-check/gms-server/pom.xml -DskipTests package`，Spring Boot 重打包成功，确认 BeiDou.jar 含入口、频道队列、物品映射和 V1.12.114。未用该包覆盖本机联调环境。

针对性回归选择器如下。与上方临时库要求相同，已缓存 Maven 依赖，执行时不要并行跑同一组共享数据库夹具。压测独立执行。

```powershell
mvn.cmd -B -ntp -o -f server-check/gms-server/pom.xml '-Dtest=BorrowedMapperTest,XmlMapperContractTest,*MapperTest,InitialLogin*Test,CharacterDataStoreTest,ItemStoreServiceTest,CharacterSaveScratchMysqlTest,DropCatalogScratchMysqlTest,Admin*Test,Commerce*Test,Trade*Test,InventoryTransferTest,MapleMapBroadcastTest,HostHwidCacheTest,MonsterDropCacheTest,TimerManagerTest,DataSourcePoolConfigurationTest,CharacterAutosaverTaskTest,RequiredFilterTest,RankingLoginTaskTest,UnBanCommandTest,GuildStatementsTest,PartyQuest*Test,*ScratchMysqlTest,*SlotPurchase*Test,ItemInstanceTest,ItemShopIdentityTest,AuctionServiceTest,AuctionHandlerTest,FredrickProcessorTest,FusionUseTest,VCoreLoadTest,ExpeditionBattleAdmissionTest,StorageTransferTest,NativeServiceMapperTest,ChannelOutboxTest,ItemContainerVersionTest,MtsPurchaseServiceTest,MtsOperationTest' '-DargLine=-Xms128m -Xmx576m -XX:ActiveProcessorCount=3 -XX:TieredStopAtLevel=1' surefire:test
```

| 功能 | 本地提交 |
| --- | --- |
| 独立检出与离线测试依赖 | `478c1934be`、`14eea3a0cd`、`28ebccbb1d` |
| 发送队列与位移锁 | `412fd275c3`、`339f9966a9` |
| 容器和仓库 | `c88636f497`、`08ba129d11`、`f81cba6265` |
| 离线修改与雇佣商店 | `00e09cc66a`、`adc8e142f9`、`21ffaa17ad` |
| 快递交割、余额通知、秒级时间 | `32d7a53381`、`09fffa642f`、`8df2e7b194` |
| MTS 结算与装备领取 | `ffebbf56e7`、`b90ad41478` |
| 联测与压测数据准备 | `eb288693d2`、`02cc540c98` |
| 存档索引 | `3ed6f5794b` |
| 并发装备补登记 | `163995faba` |
