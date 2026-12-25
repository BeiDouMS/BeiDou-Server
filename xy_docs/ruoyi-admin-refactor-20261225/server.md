# 服务端若依化评估

## 结论

可以把管理服务迁到若依的分层和权限模型。建议在现有 Java 21、Spring Boot 3、MyBatis-Flex 项目内先划管理边界，由同一进程的服务门面调用游戏功能。等权限、审计、数据归属和命令执行语义稳定，再考虑独立部署管理进程。此次交付只评估服务端，没有改 Java、SQL、配置、库表或启动方式。

对照 [RuoYi-Vue 官方仓库](https://gitee.com/y_project/RuoYi-Vue)、[Spring Boot 3 分支模块定义](https://gitee.com/y_project/RuoYi-Vue/blob/springboot3/pom.xml)、[若依目录结构](https://doc.ruoyi.vip/ruoyi-vue/document/xmjs.html) 和 [用户管理控制器](https://gitee.com/y_project/RuoYi-Vue/blob/master/ruoyi-admin/src/main/java/com/ruoyi/web/controller/system/SysUserController.java)。以下模块名是建议的职责边界，第一阶段可以是同一个 Maven 工程中的包。

| 若依模块 | BeiDou 目标边界 | 迁移决策 |
|---|---|---|
| ruoyi-admin | gms-admin 的 Web 入口 | 按系统管理、游戏运营分组 Controller，入参对象校验，响应按用途定义 VO，保留 v1 契约 |
| ruoyi-framework | gms-framework | Spring Security、会话、接口权限、数据范围、操作日志、异常和请求追踪 |
| ruoyi-system | gms-system | 独立管理员、角色、菜单、按钮权限、角色授权和审计查询。系统用户和游戏账号用显式映射关联，保留原有游戏 ID |
| ruoyi-common | gms-common | 分页边界、错误码、协议 DTO、国际化。避免依赖 Netty、地图和在线角色实例 |
| ruoyi-quartz | 管理任务模块，按需启用 | 仅离线对账、清理、报表等可重试任务。地图 tick、战斗、掉落仍由游戏调度 |
| ruoyi-generator | 开发期工具，按需引入 | 可生成简单配置表 CRUD 骨架，上线前检查权限、参数、数据范围、日志脱敏。禁用生产在线生成 |
| 游戏专属 | gms-management → 游戏命令接口 ← gms-game | 管理端提交请求，游戏端校验并在角色或地图所属执行上下文内处理，返回受理号和最终结果。禁止后台线程直接改变在线对象 |

[ServerApplication](../../gms-server/src/main/java/org/gms/ServerApplication.java) 已进行 Mapper 扫描，[ServerManager](../../gms-server/src/main/java/org/gms/manager/ServerManager.java) 在应用内管理游戏启动与停服。当前控制器、配置服务及游戏对象共享进程生命周期。直接把控制器搬出进程会使在线人数、写入在线角色、配置重载与关服等操作失去原调用对象。先抽接口和本地适配器，分进程后才替换为有超时、鉴权、幂等与回执的内部调用。

## 权限和协议的上线门槛

1. [SpringSecurityConfig](../../gms-server/src/main/java/org/gms/config/SpringSecurityConfig.java) 配置无状态认证和通用登录校验，40 个控制器中静态检查未见逐操作的权限注解。[UserDetailsServiceImpl](../../gms-server/src/main/java/org/gms/service/UserDetailsServiceImpl.java) 只对 webadmin 等于 1 的账号构建 ROLE_ADMIN。普通游戏账号可能取得令牌后无法取得有效主体。明确让无效身份返回 401，无权操作返回 403，逐接口验证。检查文档开关与测试身份逻辑，生产移除测试身份路径并做回归。当前配置默认关闭接口文档。
2. [AuthController](../../gms-server/src/main/java/org/gms/controller/AuthController.java) 现有登出只返回成功。建立有有效期的后台会话，按管理员、权限版本和设备撤销，明确续期与改密、撤权、禁用后的失效策略。单进程可以先实现可靠会话管理，多实例再评估共享会话存储。现有前端清理本地令牌无法代替服务端撤销。
3. [AccountController](../../gms-server/src/main/java/org/gms/controller/AccountController.java) 直接返回 [AccountsDO](../../gms-server/src/main/java/org/gms/dao/entity/AccountsDO.java)，密码字段已忽略，仍需核查 PIN、PIC、设备、IP 等字段。对 info、列表、详情分别定义最小 VO，前端白名单投影无法消除网络层暴露。新增账号校验 6–13 位名称，分页缺省应有界，建议默认 20、上限 100，明确稳定排序和越界响应。
4. 管理账号、角色、菜单、角色菜单、用户角色和审计表按本库 Flyway 版本增量引入，先核对既有表名、字符集、唯一约束及 ID。不要直接导入官方初始化库或带入演示账号。旧管理员先建立显式绑定和最小授权，灰度期保留可回滚的旧登录。修改权限必须记录操作者、对象、结果、请求号和脱敏前后值。
5. 兼容期保留 /auth/v1/login、/account/v1/info、Bearer、SubmitBody 以及 20000 成功码。新增只读身份权限和菜单接口，可采用若依 getInfo、getRouters 的语义，以适配层统一两套返回格式。当前没有可用的 /account/v1/menu 实现。前端只接受已注册组件名。权限码例如 game:command:list、game:command:edit、account:account:add，接口用方法鉴权和按世界、区服的数据范围校验兜底。退出、撤权及角色切换时清除菜单、标签、缓存。
6. 先管控账号写入、道具货币、脚本、配置导入、关服和重启。逐步把改变状态的 GET 改为带幂等控制和审计的 POST，旧接口在兼容期执行同样的授权。对高风险操作增加预览、二次确认、并发版本检查和失败恢复。requestId 用于追踪，服务端还要定义去重键、存储和过期规则。

## 数据访问与性能

详见[SQL 分组、证据和复跑方式](sql/README.md)。扫描 1,541 份 Java 源码，443 个 SQL 开头字符串中包含 10 个 Mapper 注解 SQL。409 处 prepareStatement 调用中 346 处位于 net、client、server、scripting 四包。字符串数、调用点数、SQL 执行频率是三种不同口径。已有 125 个 BaseMapper 接口，保留 MyBatis-Flex 基础设施可以减少双 ORM 和事务管理器冲突。若需要直接复用若依原生 MyBatis 模块，限制到独立系统包，明确 Mapper 扫描范围、事务管理器、分页插件和数据源归属，先以隔离库契约测试验证。

| 次序 | 现状 | 推荐改法与验收 |
|---|---|---|
| 1 只读查询 | PartyQuestService.getChains 对 14 条链逐条取配置，异常路径和无配置共用默认值 | Mapper 按 key 一次批查，按原始清单回填。无配置保留 enabled=true、dailyLimit=0，查询失败显式报错。核对空表、部分数据、全量与 SQL 次数 |
| 2 组队配置 | getChains 不返回 remark，setConfig 整行写回。审计只按 event_at 排序 | 返回完整配置和版本，更新列白名单及乐观锁，旧请求缺少备注时保留原值。审计按 event_at、id 倒序并限制 limit。验证同秒翻页、并发修改、缺省备注。另验游戏入口是否消费开关和每日次数 |
| 3 配置导入 | ConfigService.importYml 有动态 DML 及重启副作用 | 对可变表列使用白名单，值绑定，校验和差异预览先行。事务成功后才刷新缓存或安排重启，失败不得部分提交或触发重启 |
| 4 存档交易 | Character、MesoMarketStore 等可能同连接内跨表写入 | 保留单次业务的原子边界。逐条核对连接、锁顺序、生成键与回滚。禁止并行拆写背包或在一个事务里重复创建连接。注入中途异常并核对余额、物品、日志和重试结果 |

配置和报表读取采用有限并发、分页和超时，压测后才定连接池配额。管理导出、慢查和批量任务与登录、存档、交易区分资源预算。游戏线程不等待管理 HTTP 或长事务。只对可容忍延迟的配置和字典做版本化缓存，在提交后失效。余额、道具等强一致状态由所属游戏服务和事务维护。当前没有证据表明替换 Netty 或 I/O 多路复用方案会改善数据库瓶颈。

## 分期与回退

| 阶段 | 交付条件 | 回退 |
|---|---|---|
| 本轮并行前端 | 新版独立构建，现有 v1 模拟契约可跑，未迁页面可返回旧后台 | 下线新版静态入口，旧版和 API 不变 |
| 接口收敛 | 隔离库验证白名单 VO、分页、审计、403、JWT 失效、批量查询和并发写入 | 保留兼容响应映射，关闭新写入口，保留审计和已提交的数据 |
| 若依系统管理 | 管理员映射、用户角色菜单、按钮、数据权限及撤权测试通过，旧新授权比对无越权 | 仅切回已验证的授权分支。权限系统故障时拒绝访问 |
| 分离游戏与管理进程 | 先验证本地命令门面，再验证跨进程超时、重复提交、在线存档、启停和恢复 | 通过适配器回到进程内执行，核对未决请求，不重复执行已成功命令 |

千人验收应区分 1,000 在线分散地图、热点地图、集中登录或存档，以及后台同时分页、导出四类场景。同一硬件和数据分别跑基线与候选，记录登录和存档 p95/p99、地图 tick 延迟、Netty 队列、连接池等待、慢 SQL、GC 和失败率。数据完整性核对必须覆盖重试、断线、回滚及重复命令。本轮未压测，不据此承诺容量。
