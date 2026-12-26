# 普通交易与现金交易的 MySQL 崩溃恢复测试

测试使用独立的 MySQL 8.0.39，四次强制终止的对象均为脚本启动的数据库进程。Java 进程保持运行，重启数据库时沿用同一份测试数据目录。

| 交易 | 进程停止时点 | 恢复后流水 | 资产及旧快照 |
| --- | --- | --- | --- |
| 普通交易 | 已写双向流水，尚未执行提交 | 0 | 装备和数量保持原状 |
| 普通交易 | 数据库完成提交，尚未发布在线版本 | 2 | 各留 8 件，分别收到 4 件和 3 件，旧快照被拒绝 |
| 现金交易 | 已写双向流水，尚未执行提交 | 0 | 两组分别保留 7 件和 8 件，未绑定 |
| 现金交易 | 数据库完成提交，尚未发布在线版本 | 2 | 两组交换、绑定标志为 0x208，旧快照被拒绝 |

每次恢复均使用两条新连接分别读回双方资产。两种交易的装备都按实例编号、物理行归属、攻击力、署名和有效期核对。道具核对数量、赠言、有效期、绑定标志及无关栏位。对两侧余额、两条流水方向、税费、容器版本和总量做断言。成功成交后再次提交原交易快照，预期返回 FAILED，不产生新流水。提交前中断后会重新读取物品和版本并独立构造新快照。

## 隔离条件

- 每次运行在用户指定的临时目录下新建随机子目录，复制编译依赖与源码到独立路径。脚本不接收业务库地址或密码。
- 使用 MySQL 的 `--no-defaults`、`--no-monitor`、`--skip-networking` 和 `--mysqlx=0`，仅通过随机 Windows 命名管道通信。Connector/J 强制使用 NamedPipeSocketFactory。JDBC URL 中的端口占位值不会发起 TCP 连接。
- 每次强停前核对新建进程句柄对应的 PID、PID 文件、完整程序路径、隔离目录、管道名、数据库 UUID 和刷盘设置。通过后仅使用当前子进程的 Windows 句柄终止它。脚本不查找已有服务，不按进程名或任意 PID 批量结束。
- 事务表均为 InnoDB，启用 binlog，提交刷盘和 binlog 同步参数均为 1。每轮恢复均核验 MySQL 日志中的 MY-010229 与 MY-010232。最后通过已验证的测试管道正常关闭。

## 复现

需要 Windows、Python 3.12 以上、JDK 21、MySQL 8.0.39、已完成 S9 编译的工作树和可用的 Maven 依赖缓存。在本目录执行以下 PowerShell 命令，将变量指向对应目录。临时目录需提前建好。

```powershell
python -B driver.py --server $serverModule --mysql $mysqlHome --repository $mavenCache --scratch $scratchDir
python -B verify.py (Join-Path $scratchDir $runDirectory)
```

`$serverModule` 指向 S9 的 gms-server 模块，`$mysqlHome` 指向包含 bin/mysqld.exe 的解压目录，`$mavenCache` 指向 Maven 本地仓库根目录，`$runDirectory` 为第一条命令输出的随机 run- 子目录名。默认从 gms-server/target/classes 复制已编译的辅助类型。若本机构建采用单独的类目录，可传入 `--classes`。核心持久化源码由测试独立编译。脚本不运行 Spring、游戏服务或资源加载器。

`verify.py` 可加 `--output` 和不存在的新目录名，仅导出合成数据、脱敏核验摘要与源码哈希。请保留运行目录在本地，不把临时数据库、进程日志、类文件或依赖路径提交到仓库。

## 适用范围

- 测试入口为真实的 TradePersistence.save，使用 ItemFactory、InventoryTransfer.copy、ItemStoreService、ItemContainerVersion、BorrowedMapper 和 S9 的交易、物品 SQL 映射。使用角色存档隔离测试的建表方式，角色金币列按项目定义改为 BIGINT。
- 输入是模拟已完成业务审批的双方快照。装备等级固定为 1，模板账号限制固定为否，税率函数直接提取自当前 Trade.java。现金绑定标志由夹具按已核准的处理结果设置。未执行真实玩家签入、生日验证、界面操作、全服断线重连或完整客户端登录。
- 通过 JDBC 代理在提交前停住，或在底层提交已返回后拦下应用层回执。两种故障都要求应用返回 UNKNOWN，禁止发布未确认的在线版本。此处未覆盖提交调用执行中的全部时序、系统断电、磁盘损坏和未落盘缓存丢失。
- 测试源码以实际工作树为准。可根据 evidence/source.sha256 确定具体输入，不能只按 evidence/revision.txt 的仓库提交号推断。
