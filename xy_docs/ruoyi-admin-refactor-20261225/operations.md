# 游戏管理 27 项迁移

沿用已确认的若依主站、游戏岗位和双入口架构。分类采用游戏管理、业务分组、功能页面三级，角色授权另列功能按钮。旧站源码仅作接口与字段依据。现有 13 个功能不改游戏岗位标识，保留原站内链接兼容性。游戏模块与若依都需识别同一功能后才可调用。操作结果以业务响应码为准。

| 条目 | 修改点 | 验收 |
|---|---|---|
| G1 导航 | 新增 27 个页面及九组目录。用若依动态菜单计算可见范围，标题和路由由白名单确定 | 管理员看到 40 页，普通岗位仅看到授权分组和页面。空分组、旧站及未授权深链均不能执行 |
| G2 双层权限 | 每页列出实际 HTTP 方法、路径模板和业务动作，若依角色授予页面及按钮，游戏岗位授予列表及动作 | 未知路径拒绝。角色选动作需要列表前置。跨角色重新登录、玩家会话、游戏岗位撤销分别检查 |
| G3 业务实现 | 以原控制器为准，复核信封、无参、上传、下载和路径变量。各页面加载、筛选、查看、编辑、发布、删除按原能力迁移 | 不支持的上游动作要说明限制，不允许成功假象。危险操作需明确确认和授权，不以真实数据测试写入 |
| G4 审计 | 记录若依操作人、游戏操作人、方法和受控目标、业务码、拒绝及异常。敏感内容、文件正文、凭据不写审计 | 允许和拒绝均可追溯，失败有记录，不自动重试写入。关注多权限长列表和三层菜单回显 |
| G5 发布 | 若依独立开发环境增量应用菜单，无默认普通角色提权。后端编译、前端严格检查、生产打包、浏览器和独立复审 | 保留并发开发改动。按功能提交并记录测试边界 |

## 页面台账

| 菜单 ID | 页面 | 游戏路由 | 权限域 |
|---|---|---|---|
| 8401 | 资料查询 | `/dashboard/informationSearch` | `informationsearch` |
| 8402 | 自动封禁 | `/game/autoban` | `autoban` |
| 8403 | 游戏参数 | `/game/config` | `config` |
| 8404 | 文件管理 | `/game/file` | `file` |
| 8405 | 低代码脚本 | `/game/lowCodeScript` | `lowcodescript` |
| 8406 | 野外BOSS | `/game/wildBoss` | `wildboss` |
| 8407 | 远征BOSS | `/game/expeditionBoss` | `expeditionboss` |
| 8408 | 天气管理 | `/game/weather` | `weather` |
| 8409 | 天气元素规则 | `/game/weatherElement` | `weatherelement` |
| 8410 | 元素系统热配置 | `/game/elemental` | `elemental` |
| 8411 | 商城 | `/game/cashShop` | `cashshop` |
| 8412 | NPC商店 | `/game/npcShop` | `npcshop` |
| 8413 | 新商城数据 | `/game/windowCashShop` | `windowcashshop` |
| 8414 | 怪物爆率 | `/game/drop` | `drop` |
| 8415 | 全局爆率 | `/game/drop/global` | `globaldrop` |
| 8416 | 百宝箱 | `/game/gachapon` | `gachapon` |
| 8417 | 每日签到 | `/game/dailyCheckinConfig` | `dailycheckinconfig` |
| 8418 | 每日礼物 | `/game/dailyGiftConfig` | `dailygiftconfig` |
| 8419 | 魔女森林 | `/game/witchForest` | `witchforest` |
| 8420 | 突破石 | `/game/breakthroughStone` | `breakthroughstone` |
| 8421 | 赞助档位 | `/game/sponsorTiers` | `sponsortiers` |
| 8422 | 赞助列表 | `/game/sponsorList` | `sponsorlist` |
| 8423 | 游戏资源中心 | `/client/assetHub` | `assethub` |
| 8424 | 客户端路径 | `/client/path` | `path` |
| 8425 | 新商城客户端同步 | `/client/windowCashShopSync` | `windowcashshopsync` |
| 8426 | 技改方案 | `/client/skillScheme` | `skillscheme` |
| 8427 | 侧栏菜单 | `/game/sideMenu` | `sidemenu` |

## 实施顺序

先核对三组控制器清单，独立开发各业务页。集中实现请求与权限、审计、游戏岗位和若依动态菜单。使用新实例及浏览器隔离数据联测，按功能复审签入。检查当前常规实例的授权状态并保留已有管理数据。
