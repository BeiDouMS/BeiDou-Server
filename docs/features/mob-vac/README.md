# 聚灵磁珠（地图吸怪道具 2430099）与反第三方吸怪管控 · 最终实现文档

- **交付日期**：2026-12-26
- **设计/需求/测试文档**：
  - [需求文档.md](../../../xy_docs/mob-vac/需求文档.md)
  - [开发详细文档.md](../../../xy_docs/mob-vac/开发详细文档.md)
  - [测试文档.md](../../../xy_docs/mob-vac/测试文档.md)

## 1. 功能概览
1. **不消耗道具**：`2430099`（**聚灵磁珠**），消耗栏道具，双击使用不扣除背包数量，支持自绘 32×32 v083 原生像素风图标（已归档 `MapleStory-Client/docs/features/mob-vac/ui/item-2430099/v1/`）。
2. **野外无精英/Boss 准入**：
   - 严格校验频道主地图、非城镇/活动/副本/迷你副本、常规 `fieldType=0`、无限时/限额、含常规刷怪点、非禁图黑名单；
   - 三层 Boss/精英拦截：39 张 `WildBossDefinitions` 托管野外 Boss 图 + 原生 Boss 刷点 + 场上存活 Boss/精英（同步补齐 `Monster.elite` 与 `VCoreRuneElite` 联动）；
   - 站位安全校验：必须在合法非墙面 `foothold` 上、远离传送门安全禁区（默认 `180px`）、安全锚点设于玩家面朝前方偏移（默认 `60px`）并钳制在当前平台内。
3. **同图互斥与生命周期**：
   - 同一频道地图原子抢占锁，仅 1 人可开；本人再次使用一键关闭（防抖冷却默认 3s）；
   - 离开地图/换线/进商城/掉线、角色死亡、单次到期、授权截止、挂机超时、刷出精英/Boss、后台强关或策略变更均自动解除并广播。
4. **全局配置与个人配置四层裁决**：
   - `L1 全局总开关（一票否决+全服熔断）` > `L2 个人黑名单 DENY（角色/账号任一命中即拒）` > `L3 个人白名单 ALLOW（角色 > 账号，可覆写独立时间窗与不限时/自定义时长）` > `L4 全员全局模式与时间窗（单次时长 0=不限时）`。
   - 后台热保存立即重算所有在线吸怪会话。
5. **反第三方吸怪检测与分级封禁**：
   - 服务端权威接入 `MoveLifeHandler`（`MOB_TELEPORT_VAC` 单步瞬移/向上跃迁检测+非法坐标自动拉回、`MOB_CLUSTER_VAC` 5秒多怪异常汇聚检测）、`AbstractDealDamageHandler`（`MOB_RANGE_VAC` 隔空假吸怪拦截）与 `MobVacManager`（`UNAUTHORIZED_VAC_SPAM` 无权高频重放检测）；
   - 支持 `LOG_ONLY` / `KICK` / `BAN`（联动 `AutobanFactory.MOB_VAC_HACK`）三档可热配处置，全部留存取证快照至 `mob_vac_detect_log`。
6. **一体化单页管理后台**：
   - 新增 `gms-ui-next` 单页 `/game/mobVac`（`MapleOpsMobvac`），同页集成 5 Tab：全局配置、个人名单与配置、实时监控与一键熔断、反外挂配置与封禁记录、操作审计日志；
   - 配套 Flyway 迁移 `V1.11.88__create_mob_vac_tables.sql`、若依菜单增量脚本 `ruoyi/sql/maple-mobvac.sql`、`operations.tsv` 权限登记及 `!mobvac` GM 运维命令。

## 2. 产物与资源清单
- **服务端 Flyway 迁移**：`gms-server/src/main/resources/db/migration/V1.11.88__create_mob_vac_tables.sql`
- **若依菜单增量 SQL**：`ruoyi/sql/maple-mobvac.sql`（仅需在独立若依库手工导入一次）
- **服务端打包产物**：`gms-server/target/BeiDou.jar`
- **前端构建产物**：`gms-ui-next/dist/`（含 `mobvac-*.js` 分包）
- **自绘图标与双端资源**：
  - 图标源与预览：`E:\project\MapleStory-Client\docs\features\mob-vac\ui\item-2430099\v1\{icon.png,iconRaw.png,preview_4x.png,manifest.md}`
  - 服务端 WZ：`gms-server/wz/Item.wz/Consume/0243.img.xml`、`wz-zh-CN/String.wz/Consume.img.xml`、`wz/String.wz/Consume.img.xml`
  - 客户端 IMG（经 `orange-wz` MCP 安全写入并校验）：`E:\MXD\BeiDou-Client-xy\Data\Item\Consume\0243.img`、`E:\MXD\BeiDou-Client-xy\Data\String\Consume.img`
