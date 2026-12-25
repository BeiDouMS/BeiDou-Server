# 若依 083 本机隔离运行

在 Windows PowerShell 5.1 或 PowerShell 7 中，从仓库根目录运行。需 Java 21、打包好的 `ruoyi/ruoyi-admin/target/ruoyi-admin.jar` 和 MySQL 8.0.39 的完整解压目录。默认使用 `D:\software\mysql-8.0.39-winx64`，也可在每次调用时传入相同的 `-MySqlHome`。脚本不会安装服务或连接现有数据库。

## 常规环境

```powershell
& ./tools/ruoyi083/Local.ps1 -Action Start -AskPassword
& ./tools/ruoyi083/Local.ps1 -Action Check
& ./tools/ruoyi083/Local.ps1 -Action Status
& ./tools/ruoyi083/Local.ps1 -Action Stop
```

首次启动用 `-AskPassword` 安全输入 14 到 20 个可打印非空格 ASCII 字符，省略此开关会生成随机密码。管理员为 `admin`，首次凭据用当前 Windows 用户的 DPAPI 加密，保存在 `_xy_test_temp/ruoyi-main-083/runtime/local/admin.clixml`。当前用户可通过 `Import-Clixml` 在内存中取得 `PSCredential`。避免将密码复制到终端、剪贴板或脚本。

常规后端绑定 `127.0.0.1:8687`。保留验证码，`Check` 仅验证验证码及匿名访问拒绝，登录由本人完成。首次登录后请立即在个人中心修改密码，本地文件不会更新。

如需查看随机生成的初始密码，请在创建常规环境的本机 Windows 用户桌面中，确认屏幕没有被录制或共享，然后双击同目录的 [Show-InitialPassword.cmd](Show-InitialPassword.cmd)，或手动运行下方的 PowerShell 命令。按住按钮可查看初始密码，松开即隐藏，窗口在 30 秒后关闭。该工具只读取常规环境的初始凭据，不会向终端、日志或剪贴板发送密码。

```powershell
& ./tools/ruoyi083/Show-InitialPassword.ps1
```

## 自动验收

```powershell
& ./tools/ruoyi083/Local.ps1 -Profile Test -Action Start
& ./tools/ruoyi083/Local.ps1 -Profile Test -Action Check
& ./tools/ruoyi083/Local.ps1 -Profile Test -Action Stop
```

`Test` 使用独立的 `runtime/test`、随机端口、密钥和管理员。仅这个新建的临时库在初始化时将验证码配置为关闭。验收验证匿名拒绝、登录、管理员资料、游戏路由、Druid 和 OpenAPI 授权票据及注销。检查不会打印密码、Cookie 或令牌。该环境仅用于本机测试，结束后停止。

如果初始化脚本发生变化，请先用 `-Profile Test -Action Stop` 停止测试环境，再运行 `-Profile Test -Action RenewTest`。工具会把原测试目录原地改名为 `runtime/test-archive-*`，保留 HTTP 端口，重新生成独立的测试库、凭据和密钥并启动。此操作拒绝常规环境。不要打包、复制或提交任何运行目录及归档。

## 生命周期和边界

- `Prepare` 只启动独立的 MySQL 和 Redis。`Initialize` 进一步按顺序导入 `ruoyi/sql/ry_*.sql`、`quartz.sql`、`maple083.sql`，替换初始密码并禁用其他示例账号。`Start` 包含前两步。`Restart` 仅重启本环境的应用并重新复制打包文件。
- 数据库使用随机库名和独立数据目录。仅首次导入空库。检测到已有表、未完成的初始化或 SQL 摘要发生变更时停止，不会重放含删除表操作的初始 SQL。停止后数据保留，再次启动使用原有的端口和凭据。
- 首次启动仅从 Maven Central 获取 `com.github.codemonstur:embedded-redis:1.4.4`，校验归档和 Windows 可执行文件的 SHA-256。随包的 Redis 5.0.14.1 仅供回环联调，关闭持久化，重启后会话失效。脚本对 Redis 配置和整个临时目录设置当前用户专属 ACL，并在目录中生成忽略规则。
- 端口占用时拒绝启动。停止时核对 PID、启动时间、可执行路径和工作目录标记，支持 Windows MySQL 的监控父进程。只对已核验的专属数据库执行 `SHUTDOWN`。未验证的系统进程及原游戏服务不在控制范围内。
- 本机运行启用需要授权的 Druid 和 Swagger。不要将本环境或测试端口直接发布到公网。
- 游戏管理代理在 `Test` 中仅指向专用模拟端口 `127.0.0.1:19836`，请单独准备模拟服务。在 `Local` 中，主动访问游戏管理页面时才通过 `127.0.0.1:8686` 调用游戏管理服务。脚本不会启动、停止或测试该服务。
