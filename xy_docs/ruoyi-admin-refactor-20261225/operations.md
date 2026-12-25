# 游戏管理 27 项迁移

沿用已确认的若依主站、游戏岗位和双入口架构。分类采用游戏管理、业务分组、功能页面三级，角色授权另列功能按钮。旧站源码仅作接口与字段依据。现有 13 个功能不改游戏岗位标识，保留原站内链接兼容性。游戏模块与若依都需识别同一功能后才可调用。操作结果以业务响应码为准。

| 条目 | 修改点 | 验收 |
|---|---|---|
| G1 导航 | 新增 27 个页面及九组目录。用若依动态菜单计算可见范围，标题和路由由白名单确定 | 管理员看到 40 页，普通岗位仅看到授权分组和页面。空分组、旧站及未授权深链均不能执行 |
| G2 双层权限 | 每页列出实际 HTTP 方法、路径模板和业务动作，若依角色授予页面及按钮，游戏岗位授予列表及动作 | 未知路径拒绝。角色选动作需要列表前置。跨角色重新登录、玩家会话、游戏岗位撤销分别检查 |
| G3 业务实现 | 以原控制器为准，复核信封、无参、上传、下载和路径变量。各页面加载、筛选、查看、编辑、发布、删除按原能力迁移 | 不支持的上游动作要说明限制，不允许成功假象。危险操作需明确确认和授权，不以真实数据测试写入 |
| G4 审计 | 记录若依操作人、游戏操作人、方法和受控目标、业务码、拒绝及异常。敏感内容、文件正文、凭据不写审计 | 允许和拒绝均可追溯，失败有记录，不自动重试写入。关注多权限长列表和三层菜单回显 |
| G5 发布 | 若依独立开发环境增量应用菜单，无默认普通角色提权。后端编译、前端严格检查、生产打包、浏览器和独立复审 | 保留并发开发改动。按功能提交并记录测试边界 |

[游戏工作台](http://127.0.0.1:8788/maple/dashboard/workplace) · [九组功能与历史边界](development-status.md) · [工作台预览](web083/ops-menu.png) · [侧栏编辑预览](web083/ops-sidebar.png)

## 管理员授权示例

1. 在若依「系统管理 → 角色管理」勾选「游戏管理 → 世界与副本 → 天气管理」，给管理人员分配角色。页面权限为 `maple:weather:open`。同时用游戏负责人账号在「游戏管理 → 游戏授权与审计 → 角色与授权」授予游戏岗位 `game:weather:list`。两个身份均生效后，成员可以在主站查看天气。
2. 要让值班人员修改天气配置，增加 `maple:weather:edit` 和 `game:weather:edit`。实际广播或手动重载使用 `publish`。删除与重置使用 `remove`。每个岗位可按业务拆分，未分配写入的只读人员不能执行相应动作。部分配置保存即生效，`edit` 也可能改变线上行为。
3. 修改授权后重新登录。若依后端重新查询账号与菜单，并取和当前登录权限的交集。游戏服务重新核对游戏岗位。普通职员不继承负责人的通配权限。脚本写入和部署可影响运行中的服务器，配置导入会在提交后请求重启，请单独授权并在维护窗口操作。
4. 排查问题时打开若依「系统管理 → 日志管理 → 操作日志」查看 `Maple /` 开头的记录和 `ref`。在游戏「操作审计」中按时间、游戏操作人和权限核对同一编号。网关先拒绝的请求只出现在若依。游戏端对获准的管理操作先登记再执行。两端均不把脚本内容、配置文件、登录凭证或卡密写入这套记录。

## 页面台账

页面 ID 与权限域固定。表中列出查询之外的可分配动作。若依采用 `maple:权限域:open` 和对应按钮，游戏岗位采用 `game:权限域:list` 和对应动作。每行的提交为该功能页面的首次迁入，公共契约、权限、安全和回归另行提交。

| 菜单 ID | 页面 | 若依主站路径 | 权限域 | 可选动作 | 页面提交 |
|---|---|---|---|---|---|
| 8401 | 资料查询 | `/maple/dashboard/informationSearch` | `informationsearch` | 只读 | `2b0f2ec402` |
| 8402 | 自动封禁 | `/maple/account/autoban` | `autoban` | edit | `5f9643dfdf` |
| 8403 | 游戏参数 | `/maple/operations/config` | `config` | edit、remove、publish、export | `9b3ff4d84e` |
| 8404 | 文件管理 | `/maple/operations/file` | `file` | publish | `7b8d9a14e1` |
| 8405 | 低代码脚本 | `/maple/operations/lowCodeScript` | `lowcodescript` | remove、publish | `c6ff427b43` |
| 8406 | 野外BOSS | `/maple/world/wildBoss` | `wildboss` | edit、publish | `514f0df5b3` |
| 8407 | 远征BOSS | `/maple/world/expeditionBoss` | `expeditionboss` | edit、remove | `7e54b71c69` |
| 8408 | 天气管理 | `/maple/world/weather` | `weather` | edit、remove、publish | `2f59afe1f2` |
| 8409 | 天气元素规则 | `/maple/world/weatherElement` | `weatherelement` | edit、remove、publish | `e3b57a0c0f` |
| 8410 | 元素系统热配置 | `/maple/world/elemental` | `elemental` | edit | `4660128fd5` |
| 8411 | 商城 | `/maple/shops/cashShop` | `cashshop` | publish | `86b1eff07b` |
| 8412 | NPC商店 | `/maple/shops/npcShop` | `npcshop` | edit、remove | `fc31bc47cf` |
| 8413 | 新商城数据 | `/maple/shops/windowCashShop` | `windowcashshop` | edit、remove、publish | `dbef84a1be` |
| 8414 | 怪物爆率 | `/maple/shops/drop` | `drop` | edit、remove | `a697f30472` |
| 8415 | 全局爆率 | `/maple/shops/globalDrop` | `globaldrop` | edit、remove | `b3ae894376` |
| 8416 | 百宝箱 | `/maple/shops/gachapon` | `gachapon` | edit、remove | `713f8e8077` |
| 8417 | 每日签到 | `/maple/events/dailyCheckinConfig` | `dailycheckinconfig` | edit、publish | `f0375cdf6c` |
| 8418 | 每日礼物 | `/maple/events/dailyGiftConfig` | `dailygiftconfig` | edit、publish | `3bebab0c5e` |
| 8419 | 魔女森林 | `/maple/events/witchForest` | `witchforest` | edit、remove、publish | `13f3634b00` |
| 8420 | 突破石 | `/maple/events/breakthroughStone` | `breakthroughstone` | edit、remove、publish | `f0505db4eb` |
| 8421 | 赞助档位 | `/maple/management/sponsorTiers` | `sponsortiers` | edit、remove、publish | `394c43bb56` |
| 8422 | 赞助列表 | `/maple/management/sponsorList` | `sponsorlist` | 只读 | `b22c5d6060` |
| 8423 | 游戏资源中心 | `/maple/client/assetHub` | `assethub` | publish | `4315bbfdf1` |
| 8424 | 客户端路径 | `/maple/client/path` | `path` | edit | `6176bea9af` |
| 8425 | 新商城客户端同步 | `/maple/client/windowCashShopSync` | `windowcashshopsync` | edit、publish | `d93d2679ff` |
| 8426 | 技改方案 | `/maple/client/skillScheme` | `skillscheme` | edit、publish | `24995d311e` |
| 8427 | 侧栏菜单 | `/maple/client/sideMenu` | `sidemenu` | publish | `ed1c1ecb88` |

## 构建和验证

- [若依菜单增量](../../ruoyi/sql/maple-operations.sql)保留原有 13 页标识。9 个目录、27 个新增页和 51 个按钮由三组清单生成。服务端仓库执行 `python tools/ruoyi083/operations.py --check` 核对 184 条页面与端点授权映射（84 条查看、41 条新增与修改、35 条发布与执行、23 条删除与重置、1 条导出），部分查询由多个页面复用。若依和游戏服务须同步升级。
- 在独立若依测试实例登录，逐页打开 19 个系统入口、40 个游戏入口，在真实若依网关接入模拟游戏服务检查身份隔离、侧栏图标和操作日志。预览使用测试账号及示例数据。
- 游戏服在独立构建目录运行 42 项管理相关测试，若依后端测试 31 项，主站浏览器回归 12 项。游戏模块最终全量浏览器回归 132 项，其中工具页 16 项。两套前端均通过类型检查、生产构建，模块另有生产预览测试。
- 配置导入使用参数绑定与事务，保留稀疏区服编号。脚本编辑仅适用于受管脚本目录，使用本地声明提供方法提示，写入和删除都校验读取版本。流程预览不运行实际脚本，方法提示不提供完整 IDE 的语义诊断。侧栏菜单按修订号提交，事务提交后再广播。
- 验证未触发真实账号封禁、资金操作、发货、脚本部署、游戏配置导入、在线刷怪或客户端资源写入。部署后须使用隔离游戏数据核对实际写入、失败恢复及在线推送。本次没有千人负载或真实支付测试。

## 本机切换与检出边界

本机使用 2026-12-25 的完整工作区。OpenIDEA 编译通过，校验运行目录的权限表与仓库 184 条映射一致。待本机联调连接退出并再次检查无活动连接后切换 ServerApplication。启动日志确认 0 区就绪，登录端口 8484、频道端口 7575 至 7577 和管理接口 8686 由同一新进程监听。若依 8687 和站点 8788 已验证登录验证码、匿名拦截、玩家公开文章和背包预览。

单独导出提交 `0004781f23` 后运行 Maven，游戏服编译依赖以下原工作区内容。对照本轮首个提交的父版本 `7c65a24bf8`，这些依赖在迁移前就没有完整入库。本轮保留其他开发者的文件归属。

- `gms-server/src/main/java/org/gms/wzparser/tools` 下的 12 个 Java 文件被仓库 `.gitignore` 中的 `tools` 规则排除。已跟踪的 `ImgPngExtractor` 等类引用这个包。
- 在临时目录补入这 12 个文件后，编译仍因 `PlayerLoggedinHandler` 调用的 `Character.syncQuestExpirations(boolean)` 尚未随角色类提交而停止。
- 现有 `ElementalConfigController`、`WeatherBehaviorController` 和相关业务类也依赖本机开发内容。部署到其他环境前先合入对应的业务变更，再运行 `OperationMappingTest` 校验控制器与权限映射。直接在空目录检出当前版本不能复现本机游戏服构建。
