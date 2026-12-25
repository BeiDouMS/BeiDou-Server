# 玩家门户与管理后台的身份、菜单和交易设计

> **当前版本**　[正式接入、操作流程与验收结果](live-portal.md)。下文保留阶段设计与原始验收条件。授权、真实玩家接口与线下充值的实现以当前版本为准。

**已确认采用同一站点、两个入口。** 管理端沿用现有登录，玩家端本轮只做交互预览。玩家真实登录、个人数据、支付和发货尚未接通。若依的用户、角色、菜单、字典、日志、监控和工具保持原有职责。下文将本轮入口与后续接口、岗位授权和交易提案分开说明。

## 本轮入口与退出行为

| 页面 | 访问条件与可见内容 | 会话和退出 |
|---|---|---|
| `#/login` 管理登录 | 沿用[现有登录与身份查询](../../gms-ui-next/src/api/login.ts)。管理界面要求 `webadmin=1`，玩家预览标记无效 | [管理会话](../../gms-ui-next/src/utils/auth.ts)使用 `bd.admin.session`。退出时调用管理登出接口，清除管理令牌、身份和标签，保留玩家预览 |
| `#/portal` 玩家入口 | 访客可直接阅读示例公告、玩法与攻略。进入预览无需提交真实账号或密码 | 不读取管理身份，不因已有管理登录自动进入玩家中心 |
| `#/portal/center` 玩家中心预览 | 仅示例身份可见，缺少预览标记时回到 `#/portal`。个人资料、背包、装备和福利等使用示例数据，不查询真实资产或执行交易 | `sessionStorage` 中的 `bd.portal.preview` 仅为界面标记，无 JWT 或授权效力。退出预览只清除此标记和示例状态，返回玩家入口，保留管理会话 |

**两边可以同时使用，任一方退出均不代替另一方退出。** 预览不得携带管理令牌调用玩家接口，示例身份不得升级为真实会话。上线真实玩家登录前，应移除生产环境中的预览放行逻辑。

同一站点下，浏览器不会将 `#` 后的前端路由发送给服务端。同一标签页的同源脚本可访问相同的 [sessionStorage](https://developer.mozilla.org/en-US/docs/Web/API/Window/sessionStorage)。区分存储键、路由守卫和 [Cookie 路径](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/Set-Cookie#pathpath-value)只能减少误用，无法防止同源脚本跨界。所有真实请求都由服务端独立校验身份域、会话、操作和对象归属。

## 1. 可以复用哪些能力

| 现有代码 | 接入前要解决的问题 |
|---|---|
| [旧版游戏路由](../../gms-ui/src/router/routes/modules/game.ts)与[新版目录](../../gms-ui-next/src/router/catalog.ts)包含管理功能。[AuthService](../../gms-server/src/main/java/org/gms/service/AuthService.java#L20)按游戏账号签发令牌，[UserDetailsServiceImpl](../../gms-server/src/main/java/org/gms/service/UserDetailsServiceImpl.java#L29)只为 `webadmin=1` 构建管理员身份 | 不能把普通玩家导向现有后台。登录时就要区分身份，[现有退出接口](../../gms-server/src/main/java/org/gms/controller/AuthController.java#L33)还需要真正撤销会话。旧 GM 修改账号可写 [webadmin](../../gms-server/src/main/java/org/gms/service/AccountService.java#L141)，迁移时要收口这条授权路径 |
| [角色列表](../../gms-server/src/main/java/org/gms/service/CharacterService.java#L549)、[背包与装备](../../gms-server/src/main/java/org/gms/service/InventoryService.java#L82)、[游戏公告](../../gms-server/src/main/java/org/gms/service/GameNoticeService.java#L18)已有查询 | 旧管理接口可指定账号或角色。门户另建本人查询和字段白名单。公告详情仍需校验启用状态、可见范围和发布时间 |
| [CDK 管理](../../gms-server/src/main/java/org/gms/controller/CdkController.java#L36)、[供脚本调用的兑换方法](../../gms-server/src/main/java/org/gms/service/CdkService.java#L105)、[礼包发放](../../gms-server/src/main/java/org/gms/service/GiftBagService.java#L127)已存在 | 未核实赞助菜单中指向的兑换脚本已接通。当前兑换依赖在线角色，先检查次数、发奖，再回写次数。脚本在[同类内调用](../../gms-server/src/main/java/org/gms/service/CdkService.java#L211)兑换方法，按 [Spring 默认代理机制](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/annotations.html)不能直接推定事务生效。应先统一网页与游戏入口的扣次和发货 |
| [赞助余额与档位](../../gms-server/src/main/java/org/gms/service/SponsorService.java#L111)按角色累计，[赞助流水](../../gms-server/src/main/java/org/gms/service/SponsorLedgerService.java#L23)可按账号或角色查。[资源发放](../../gms-server/src/main/java/org/gms/controller/GiveController.java#L24)属于管理操作 | 当前控制器中未见完整的玩家会员订阅、外部支付回调、退款对账和自助资源兑换。不能将管理员发放接口、赞助流水或客户端资源管理接口直接作为玩家商城 |

## 2. 正式接入提案 · 同站分身份域与数据归属

| 入口 | 身份与会话 | 数据边界 |
|---|---|---|
| 管理端保留 `#/login` | 独立管理员 ID，若依角色、菜单和按钮授权。登录启用多因素认证。兼容期保留旧 `/auth/v1/login`，迁移前要补管理员资格校验 | 授权按世界、区服、功能和字段求交集。跨服账号的角色、统计和导出也要逐项过滤。修改全局账号状态须有单独的全局授权 |
| 玩家端从 `#/portal` 进入拟新增的 `#/portal/login` | 以游戏账号 ID 建立独立玩家会话。复用游戏账号验证、冻结和改密规则。游戏内 GM 等级、赞助额和会员权益不授予后台能力 | 仅限本人账号及[所属角色](../../gms-server/src/main/java/org/gms/dao/entity/CharactersDO.java#L35)。切换角色仅改变当前选择，每次请求都重新核对账号、角色和世界。订单、领取记录及物品还要核对所有者和关联角色 |
| 访客 | 无需登录，只开放已发布的公告、攻略、玩法介绍和公开活动 | 详情、搜索、附件和缓存都遵守相同的发布范围。富文本按允许列表清洗，撤稿同步清除缓存 |

- 同一站点按管理、玩家、公开 API 分配独立的服务端认证规则。管理与玩家使用独立会话命名空间和凭据。新会话建议使用不同名称、仅限当前主机的 `Secure`、`HttpOnly`、`SameSite` Cookie，写请求校验 CSRF 和来源。兼容期旧 Bearer 只在管理链验证。同时携带两种凭据时仅识别目标身份域，失效时禁止改用另一域。退出和 401 只清理对应会话。参考 [OWASP 会话管理](https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html)。
- 旧管理员与新管理员显式绑定并复核权限，停止通过一般账号编辑授予管理权。改密、冻结、撤权和退出时服务端失效会话，清理对应菜单、标签和缓存。登录与兑换按账号和来源限速。登录失败统一提示。
- 服务端先校验身份域和动作，再按资源 ID 与归属联合查询，后台旧接口执行同样的授权。未登录返回 401，缺操作权限返回 403，越界对象与不存在统一返回 404。列表、总数、详情、下载和异步任务执行前都验证范围。玩家接口不接受自报的账号 ID、角色归属、余额或权限。参考 [OWASP 授权指南](https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html)。
- 账号资料仅返回显示名和必要状态，排除密码、PIN、PIC、设备标识和 IP。背包与装备只读，在线取游戏服务快照，离线取已保存版本，显示更新时间。切换角色时取消旧请求，缓存按身份域、账号、角色、世界与权限版本隔离。

## 3. 菜单和岗位分工

管理后台沿用若依式导航、路由、标签，083 配色与“萧”标识放在主题和品牌资源层，保留中英文、暗色与小屏布局。当前身份判断只有管理员标记，使用本地菜单白名单。若依既有基础功能和命名保持不变，完整的用户、角色、菜单管理页和权限指令仍需接入。玩家门户单独提供任务导航，隐藏管理布局。图标和主题不参与授权。

管理菜单以 [catalog.ts](../../gms-ui-next/src/router/catalog.ts) 为准。下表按职责归纳，供新增功能定归属。

| 管理职责 | 现有功能归类 | 后续扩展 |
|---|---|---|
| 工作台与客服 | 概览、资料查询、账号、角色、背包 | 工单、玩家申诉、脱敏查询 |
| 玩法与活动 | 天气、元素、魔女森林、突破石、签到、每日礼物、首领、远征、组队副本 | 活动日历、赛季、战令 |
| 商城与物品 | 商城、窗口商城、NPC 商店、掉落、百宝箱 | 兑换目录、库存及限购 |
| 内容与福利 | 礼包、CDK、赞助档位，公告已有接口 | 独立公告管理入口、玩法说明、攻略、会员权益、发布审批 |
| 账务与订单 | 赞助列表及流水 | 充值、退款、发货、对账及差异处理 |
| 游戏运维与客户端 | 参数、自动封禁、GM 指令、文件、脚本、游戏侧栏、客户端路径、商城同步、资源中心、技改 | 配置版本、灰度、回滚与任务记录 |

当前目录只负责组织。正式接入若依权限后，菜单项绑定稳定 ID、父级、路由、组件白名单、语言键、排序、功能开关和读权限。按钮独立授权。服务端下发授权后的树，前端按注册表解析，无权页面同时从搜索、标签、收藏和旧版跳转中移除。游戏侧栏与 Web 权限菜单分开维护。

### 最小权限矩阵

以下是建议的授权模板。若依原有 `system:*` 等权限维持原义。游戏业务用 `game:域:操作`，玩家业务用 `portal:域:操作`。实际授权逐项列出，默认拒绝。岗位角色与游戏角色是两类对象。

| 身份或岗位 | 授权示例 | 限制 |
|---|---|---|
| 玩家 | `portal:profile:read`、`portal:inventory:read`、`portal:cdk:redeem`、`portal:gift:claim`、`portal:membership:read`、`portal:order:create`、`portal:order:read`、`portal:exchange:create` | 只操作本人资源。会员是有期限的业务权益，不分配管理角色 |
| 客服 | `game:account:list`、`game:character:query`、`game:inventory:query`、`game:order:query` | 工单关联区服内只读，敏感字段脱敏。无权发货、导出或改余额 |
| 内容编辑、发布审核 | 编辑持 `game:content:edit`，审核持 `game:content:publish` | 草稿、预览与发布分开。审核人不能发布本人提交的版本 |
| 活动运营 | `game:gift:edit`、`game:cdk:create`、`game:exchange:edit`、`game:membership:edit` | 仅配置规则。批次导出、调价和正式生效须单独授权及复核 |
| GM、运维 | GM 持 `game:command:list`、`game:account:ban`，运维持 `game:server:restart` | 区服隔离。指令修改、脚本发布、资产补发及关服分别授权和确认 |
| 财务经办、复核 | 经办持 `game:order:reconcile`、`game:refund:request`，复核持 `game:refund:approve` | 同一退款单不得自批，财务无直接修改背包或赞助余额的权限 |
| 安全管理员、审计员 | 安全管理员使用若依原有用户角色菜单授权，审计员持 `game:audit:list` | 授权变更留痕。审计只读，业务数据导出另审。系统管理不自动授予资产权限 |

高风险操作另设审批记录，绑定申请人、对象、参数摘要、理由和有效期。执行前重验权限，参数变化后重新审批。若保留若依超级管理员通配机制，业务域仍独立校验数据范围和双人复核。

## 4. 玩家页面与接口提案

同站部署建议新增 `/portal/v1` 玩家 API 与 `/public/v1` 公开内容 API，新增管理能力可用 `/admin/v1`。玩家真实登录拟用 `POST /portal/v1/auth/login`，仅玩家认证链创建会话。退出拟用 `POST /portal/v1/auth/logout`，只撤销玩家会话。两端分别查询身份和菜单，使用各自的请求客户端、凭据和跳转白名单。

旧管理端继续兼容 `POST /auth/v1/login`、`GET /account/v1/info`、`DELETE /auth/v1/logout`、Bearer 和现有业务路径。保留 `SubmitBody` 与 `ResultBody`，成功码 20000 只表示请求已处理，到账以业务状态和回执为准。下表均为后续接口建议，交互预览不调用。

| 页面 | 建议接口 | 数据和动作 |
|---|---|---|
| 公告、攻略、玩法 | `GET /public/v1/articles`、`GET /public/v1/articles/{id}` | 按类别、语言和区服筛选公开内容。个性化进度单独登录后查询 |
| 我的资料、角色 | `GET /portal/v1/me`、`GET /portal/v1/characters` | 本人资料、角色列表、区服与在线状态。只返回允许展示的字段 |
| 背包、装备 | `GET /portal/v1/characters/{cid}/inventory` | 按已穿戴、装备、消耗等分页。返回格位、道具、数量、可见属性和快照时间，不提供后台修改与删除 |
| CDK、礼包 | `POST /portal/v1/redemptions`、`POST /portal/v1/gifts/{id}/claims` | 请求体仅传目标角色与兑换码或活动资格标识。确认角色和区服，返回统一订单号，支持查询领取历史 |
| 会员、充值 | `GET /portal/v1/membership`、`GET /portal/v1/products`、`POST /portal/v1/orders` | 现有月卡、金卡脚本以及本轮演示按角色处理。后续提案建议会员归账号，期限与权益单独记录。赞助仍归角色，下单前明确到账角色、商品、金额和币种 |
| 资源兑换、历史 | `POST /portal/v1/exchanges`、`GET /portal/v1/orders`、`GET /portal/v1/orders/{id}` | 提交目录项、版本、数量和目标角色。展示扣除、获得、领取、退款和失败原因。统一订单号关联兑换、领取与支付记录 |

## 5. 扣款、发货与退款

1. **创建业务单。** 客户端为一次意图生成幂等键，重试复用。唯一约束覆盖身份域、主体、操作和幂等键。同键同参数返回原单，不同参数返回冲突。服务端校验商品、额度、库存、区服和权益，固化价格、币种、奖品、角色及规则版本。金额使用最小货币单位整数。请求追踪号与幂等键分开。
2. **原子占用资格。** 网页和 NPC 都调用同一事务服务。CDK 用有效期及剩余次数条件更新，检查影响行数。礼包按活动规则对账号或角色、活动和周期建立唯一领取约束。资源兑换按余额充足条件扣减，写入借贷流水、业务单与待发事件，一起提交或回滚。在线资产由游戏服务串行处理，网页不得直接修改角色存档。跨存储时先持久化预留，成功后确认，确定失败后释放。
3. **核实外部支付。** 只在服务端向支付渠道下单。回调采用专用身份校验，使用渠道 SDK 验签并核对商户、订单、金额、币种和支付结果。渠道事件号去重，成功交易号只能归一张订单。以条件更新将待支付转为已支付，同事务写入待发事件。重复回调返回已处理结果，浏览器跳转仅刷新查询。关单后迟到的支付进入差异处理。参考 [OWASP 支付网关接入指南](https://cheatsheetseries.owasp.org/cheatsheets/Third_Party_Payment_Gateway_Integration_Cheat_Sheet.html)。
4. **发货与回执。** 事务提交后投递，按订单行和奖励序号生成唯一发货号。游戏服务在角色所属执行上下文重查归属，持久化入账和去重回执后同步在线状态。会员续期、角色赞助、战令经验和道具分别记账。离线或背包满时保留待领取，角色转服或删除时暂停复核。回执丢失先按发货号查询，重试复用原号。全部必发项确认后才显示已到账。无法将资产与回执可靠落库时保持该奖品关闭。
5. **退款与对账。** 支付、履约、退款分别记状态。以退款单号去重，限制成功及在途退款合计不超过实付。冻结未发项，已发未使用权益按批准规则冲正，已消费或部分发放的订单转人工核对。渠道确认后追加退款流水，保留原单和原账，不直接重写历史累计赞助。按日比对渠道账单、订单、资产流水、发货回执及退款，漏单、重复、金额不符和长期待发生成工单。补发复用原发货号。

## 6. 上线与回退

- **审计。** 记录身份域、操作者、区服、目标、动作、请求号、订单号、审批链、脱敏变更摘要、结果和时间。支付凭据、登录令牌、完整兑换码与密码不得进入日志。先停止在[现有兑换日志中记录原码](../../gms-server/src/main/java/org/gms/service/CdkService.java#L182)，失败审计独立保存，审计查询与导出本身也要记录。
- **灰度。** 先开放公开内容，再对测试账号开放只读资料与背包。完成游戏入口和门户共用的扣次与回执后开放礼包、CDK、兑换。最后在支付沙箱验证会员、充值、退款和对账，按区服与账号白名单分批放量。
- **预览验收。** 检查访客阅读、直达中心回退、刷新恢复、同一标签页内两种状态并存和双向独立退出。修改预览标记不得获得管理权限。预览页无真实账号、资产或交易请求。
- **正式验收。** 用隔离数据验证同站双会话各自生效，跨域凭据不可替用，撤权即时生效，跨账号和跨服访问被拒，未发布内容不可见。并发提交同一码、网页和 NPC 同抢最后一次资格、重复或乱序回调、发货后断线、满包与退款竞态，检查无超领、无重复扣款、无重复入账，所有差异可追踪。
- **回退。** 分别关闭下单、兑换和发布入口，继续接收已支付回调、处理未决订单和退款。保留幂等记录、流水与审计，身份服务异常时拒绝访问。监控越权拒绝量、待发最久时长、失败重试、对账差异和游戏线程延迟。发现重复到账或跨账号读取即停止对应功能放量。
