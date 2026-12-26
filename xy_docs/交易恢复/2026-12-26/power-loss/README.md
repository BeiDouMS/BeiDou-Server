# 交易存档的断电恢复实验

[evidence.md](evidence.md) 给出四次恢复的边界、核账结果与局限。[evidence.json](evidence.json) 保留脱敏的 InnoDB 日志位置、恢复片段和数据库重读记录。[original.sha256](original.sha256) 对应采集时的 S9 输入文件，路径相对于 gms-server/src。摘要按文件原始字节计算，换行符差异也会影响摘要。

## 先离线检查

在本目录运行以下命令。只解析保存的 JSON，核对四个场景、日志扫描终点、回滚行、双向流水、余额、物品数量、装备实例和版本变化，不启动数据库。离线核验不能替代从原始文件重新恢复。

```powershell
python -B run.py
```

建议使用 Python 3.12 以上版本，禁止使用优化模式。成功输出为 `Verified four recorded storage images. No database started.`。

## 可选的重新实验

只有明确传入 `--execute` 才会新建 MySQL 实例。实验脚本放在 S9 的工具目录中，与生产源码和单元测试源码分开。用 Windows、本机独立 MySQL 8.0.39 二进制目录、JDK 21 和 Python 3.12 以上版本。准备可读的 S9 模块、该版本编译产出的支持类和 Maven 依赖清单。确保本地工作盘预留充足空间，建议 6 GB 以上，工作目录使用普通短路径，文件系统应支持稳定读写与刷盘。

1. 先按 S9 项目方式编译 gms-server。可在已解析项目依赖的模块内用 Maven 的 `dependency:build-classpath` 生成 UTF-8 依赖文件，内容为一行 Windows 分号分隔的 JAR 路径。需要所用版本的 MySQL Connector/J、MyBatis、Spring JDBC、Lombok 与该模块其余依赖。只接受本机可信依赖。
2. 设置下例中的 PowerShell 变量。`$module` 指向 gms-server 模块，`$mysqlHome` 指向含 bin/mysqld.exe 的安装根，`$dependencies` 为上一步的清单，`$scratch` 为独立的本机临时工作目录。支持类默认读取模块下的 target/classes，需要时使用 `--classes` 指定独立构建产物。
3. 在本目录运行以下命令，逐个执行四个场景。

```powershell
python -B run.py --execute --module $module --mysql-home $mysqlHome --classpath-file $dependencies --scratch-parent $scratch
```

启动器创建随机子目录，只在该新目录写入运行资料，复制所需支持类并重新编译交易持久化逻辑。税率从生产源码提取，物品模板服务只为合成道具提供最小桩。复制 Mapper 与建表迁移，核对输入摘要。脚本保留原始核验结果，每次运行写入新的 evidence.json、summary.md 和 inputs.sha256。端到端实验使用原隔离脚本完成，本目录将路径与依赖参数化后仅做了静态与离线复核。

## 隔离要求

- 在受信、单用户的本地环境运行。MySQL 用全新空数据目录初始化，无业务账户或业务口令。禁用 TCP、X 插件和 binlog，使用随机命名管道。JDBC 的本地 URL 仅为驱动占位，实际连接使用命名管道工厂。每次连接校验数据目录、管道名、版本、禁用网络与按次提交刷盘设置。
- 数据页快照与捕获的 redo 文件必须通过摘要和 LSN 校验。恢复后要求日志显示真实崩溃恢复并扫描至采样末尾。提交前还要求未提交事务实际回滚。事务在隔离库内使用两组合成角色，脚本没有接入游戏账号或交易入口。
- 唯一允许的数据库停机方式是经校验后的本次私有管道请求正常退出。严禁传入现有数据目录或业务实例连接，禁止操作宿主机电源、磁盘设备与系统服务。异常时先核实本次输出中的实例与日志，不能按进程名称批量结束服务。
- 实验临时目录中存在自动生成的数据库文件、管道信息、依赖清单和密钥。只能保存在本地，不应随脚本或脱敏证据提交。待确认实例完全退出后，仅清理本次新建的随机目录。
