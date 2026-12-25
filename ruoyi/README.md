# 萧 · 083 管理中心

唯一 Web 主站在 [ruoyi-ui](ruoyi-ui/)。主站直接编译 [游戏与玩家页面](../gms-ui-next/src/)，同一套 Vue Router 和 Element Plus 负责渲染。保留原游戏 JVM 的角色、背包、发放、审计与交易规则。登录不依赖另一个前端进程。

- [管理登录](http://127.0.0.1:8788/login) · [菜单管理](http://127.0.0.1:8788/system/menu) · [角色管理](http://127.0.0.1:8788/system/role)
- [游戏工作台](http://127.0.0.1:8788/maple/dashboard/workplace) · [玩家入口](http://127.0.0.1:8788/portal)
- [集成记录与截图](../xy_docs/ruoyi-admin-refactor-20261225/ruoyi-main.md) · [游戏功能待办](../xy_docs/ruoyi-admin-refactor-20261225/development-status.md)

## 本机运行

下列命令在服务端仓库根目录运行。本机使用 JDK 21、Maven 3.9、Node 25 和 MySQL 8.0.39。初次启动会新建私有的若依开发库和 Redis，所需目录和启动选项见[本机运行工具](../tools/ruoyi083/README.md)。游戏管理与玩家业务另需现有游戏服务提供 API。

```powershell
mvn.cmd -f ruoyi/pom.xml package
& ./tools/ruoyi083/Local.ps1 -Action Start
& ./tools/ruoyi083/Local.ps1 -Action Check
npm.cmd --prefix ruoyi/ruoyi-ui ci
npm.cmd --prefix ruoyi/ruoyi-ui run dev
```

使用 `admin` 和本机随机初始化的口令。请在本机当前 Windows 用户桌面运行以下命令，按住显示按钮查看。首次登录后在个人中心改密，查看工具不会同步新口令。不要用游戏账号直接登录若依。

```powershell
& ./tools/ruoyi083/Show-InitialPassword.ps1
```

- 再次启动时复用原环境即可。重打包后运行 `Local.ps1 -Action Restart`。停止前端用 Ctrl+C，停止若依本机实例用 `Local.ps1 -Action Stop`。脚本不管理游戏服。
- **保留** `_xy_test_temp/ruoyi-main-083/runtime/local`。本机开发数据、上传目录、状态和 Windows 用户加密凭据存放于此。清理临时目录前单独备份，禁止将本机实例直接作为生产环境。
- 本机脚本在空的独立库依次应用 `sql/ry_*.sql`、`sql/quartz.sql`、`sql/maple083.sql`、`sql/maple-operations.sql`，停用演示账号并替换上游初始化凭据。上游 SQL 含建表和重建表操作，切勿对游戏库或已有业务库执行。正式环境须单独初始化、设置密钥并审核账号与角色。

## 游戏管理增量更新

[迁移表与验收](../xy_docs/ruoyi-admin-refactor-20261225/operations.md)列出 27 个新页面、主站路由、权限域和对应提交。已有独立若依库先备份，仅执行 [maple-operations.sql](sql/maple-operations.sql) 一次。本机启动脚本会检查标记并增量安装。原 13 页的菜单 ID 不变，已有角色补齐已授权页面所属分组。新增的页面和 51 个操作按钮由管理员分配。

## 授权

1. 在「系统管理 → 用户管理、角色管理」维护若依身份。按岗位勾选「游戏管理」下相应菜单。工作台和各功能可独立分配，主站只加载服务端返回的动态路由。
2. 第一次进入游戏菜单时使用已有游戏后台账号验证。该账号须有 `webadmin=1` 和有效的游戏后台岗位。若依管理员不会自动变成游戏负责人。游戏负责人在「游戏管理 → 游戏授权与审计 → 角色与授权」分配游戏操作权限。「操作审计」记录游戏操作，若依「系统管理 → 日志管理 → 操作日志」可用关联号交叉核对。
3. 授予新增功能时，请同时核对若依页面与按钮、游戏岗位查询与动作。修改或新增角色后重新登录。停用若依账号、移除角色或撤销菜单时，网关在下一次请求复查。脚本执行和配置导入仅授给可信运维人员。
4. 使用「玩家中心」进入玩家查询与兑换。玩家登录不会取得后台令牌。退出若依时同时尝试撤销游戏管理会话，独立的玩家登录不受影响。

## 构建和代理

```powershell
npm.cmd --prefix ruoyi/ruoyi-ui run type:check
npm.cmd --prefix ruoyi/ruoyi-ui run test:e2e
npm.cmd --prefix ruoyi/ruoyi-ui run build
```

浏览器测试默认使用本机 Chrome，可通过 `BROWSER_CHANNEL` 指定其他已安装的浏览器通道。

本机 Vite 绑定回环地址 8788。部署静态文件使用 `ruoyi/ruoyi-ui/dist`，在域名根路径启用 history 回退，API 规则必须优先于页面回退。开发代理目标可通过 `RUOYI_PROXY_TARGET` 和 `GMS_PROXY_TARGET` 设置。

| 同源路径 | 服务和转发方式 |
|---|---|
| `/prod-api/**` | 若依 8687，剥离前缀。开发和预发布分别用 `/dev-api`、`/stage-api` |
| `/prod-api/maple-api/**` | 同样先到若依。仅放行授权的方法与路径，再转到 `RUOYI_GAME_ORIGIN`，本机为 8686 |
| `/api/portal/v1/**`、`/api/game-assets/**` | 仅这两组玩家与公开资源路径直接到游戏服务，剥离 `/api`。勿对外开放其他游戏管理路径或 8686 端口 |
| `/v3/api-docs` 及子路径 | 启用接口文档时原路径到若依，需要工具票据 |

线上使用 HTTPS，正确保留公共 Host 与请求协议。设置独立的 `RUOYI_DB_URL`、`RUOYI_DB_USERNAME`、`RUOYI_DB_PASSWORD`、`RUOYI_REDIS_*`、`RUOYI_TOKEN_SECRET` 和 `RUOYI_UPLOAD_PATH`，不要把服务端凭据写入前端变量。Druid 和 Swagger 由 `RUOYI_DRUID_ENABLED`、`RUOYI_DOCS_ENABLED` 按需开启，`RUOYI_TOOLS_PROXY_PREFIX` 要与外部 API 前缀一致，生产为 `/prod-api`。工具页使用短期 HttpOnly Cookie，同源标签页共享 Cookie，切换管理身份宜使用独立浏览器配置。

## 上游

- [RuoYi-Vue v3.9.3](https://gitee.com/y_project/RuoYi-Vue/tree/v3.9.3) · `e7e155063cfd8d6993625835b5bd3910260cc981` · [后端许可](LICENSE)
- [RuoYi-Vue3 TypeScript](https://gitcode.com/yangzongzhuan/RuoYi-Vue3/tree/typescript) · `91d65691c9f0d9648f1a43088035cd411d19e7c4` · [前端许可](ruoyi-ui/LICENSE)
