# 匠人街五场首领接入与回归

## 本轮范围

- G1 从原传送口调用原 NPC，核对远征注册、开场图和初始怪号。剧情房、无前置、取消和缺钥匙均不得计入。
- G2 只认可正确实例、战斗图和本体的真实击杀。首次击杀触发事件未通关到已通关的变化，仍在该实例战斗图的成员才进入个人结算。复活、退场、断线、变身、宝箱、重复回调和无人击杀不发。
- G3 原事件与入口在本机均未被 Git 跟踪。重进、门机关判空和变身阶段修复按增量补丁交付，先在隔离副本验证。
- G4 单独验收 Java 接口、数据库去重与联机现场。Node 模拟只验证脚本与接口约定，不能证明服务器已发放奖励。

## 原入口与终局

路径相对 `gms-server/scripts-zh-CN`。表中实例名前缀直接拼接频道号，区分大小写。H04 使用旧远征，另一个 `ArkariumBattle` 实例不在此列。

|编号|传送口与 NPC|NPC 脚本|事件 / 实例前缀|战场|本体|后续宝箱|
|---|---|---|---|---|---|---|
|H04|in_cygnusAK，1104209|akayrumbattle|AKAYRUMBattle / AKAYRUM|272030400|8860000|无|
|H11|rootaNext，105200500，1064005|bbbattle|VONBONBattle / VONBON|105200111|8910100|无|
|H12|rootaNext，105200600，1064006|paebattle|PIERREBattle / PIERRE|105200211|8900100|8900103|
|H13|rootaNext，105200700，1064007|nwbattle|CQBattle / CQ|105200311|8920100|8920106|
|H14|rootaNext，105200800，1064008|blbattle|VELLUMBattle / VELLUM|105200411|8930100|无|

`portal/rootaNext.js` 优先处理 30009～30012 进行中的剧情。没有该剧情时，30027 已接或完成才打开远征。四王组建时检查队长持有 4033611，原 `playerEntry` 传入数量为 −0，未扣钥匙。阿卡伊勒没有此项检查。原远征类型控制准入，阿卡伊勒 140 级、四王 125 级起，原定 6～30 人，单人远征开关可降低到 1 人。不要按策划表的推荐等级、人数覆盖原条件。

## 结算检查位置

- `EventManager.startInstance` 以频道号调用 setup，挂接远征、注册招募图成员并调用 startEvent。`MapleMap.killMonster` 在无击杀者时传 false，有击杀者时传 true。`Monster.dispatchMonsterKilled` 转给 `EventInstanceManager.monsterKilled(Monster, boolean)`。同名的角色参数重载只累计击杀值，不作结算点。
- 五场脚本在 `monsterKilled` 先置 defeatedBoss，再调用 `clearPQ` 停表、标记完成、关闭重进、更新门并开五分钟退场计时。`setEventCleared` 已释放事件索引和远征对象，成员仍挂在事件内。检查角色身份、当前实例及地图时应以该事件的成员为准，不从已释放的远征重新查找队伍。
- 皮埃尔和女王每 500 毫秒检测一次血量。皮埃尔实际阈值为 80%、50%、10%，女王为 80%、65%、45%、10%。变身先生成替身，再移除旧怪，isTransforming 期间跳过通关。回到原形后击杀及开场直接击杀均符合旧规则。两只宝箱仅在 `allMonstersDead` 中首次生成一次。

## 参战与个人奖励

- `Channel.getEvents / addEvents` 取文件名去掉 `.js`，`EventScriptManager.initializeEventEntry` 原样传给 `EventManager`。匠人街按 `em.getName()` 识别上表五场，频道实例名、备用脚本和同名剧情地图均不能单独证明通关。
- `EventInstanceManager.registerPlayer` 首入取追货目标。退出重进沿用首入记录，结算时账本还要核对当前选择。首笔真实正伤害锁定当时在场的角色，没参战的旁观者、首击后新加入者不结算。角色名额按 ID 识别，开战前等人时间不计。
- `Monster.applyDamage` 跳过模拟伤害。除本体外，皮埃尔的 8900101、8900102 及女王的 8920101～8920103 可计入攻击贡献。开战后 `StatEffect` 在同事件、同图为他人实际恢复生命值时计入辅助贡献。宝箱、零伤害、自疗、无效治疗不计贡献。
- `ArtisanRun.close` 要求在场累计至少占战斗时长 60%。战斗达到 30 秒，前后半程都须有有效贡献，正好中点归后半程。结算时再次过滤离线、已换实例及换到同图号其他地图对象的人。退场后重进满足上述条件仍可结算。

## 增量补丁与证据

首次检查时的 5 个 NPC、5 个事件、2 个传送脚本均未跟踪。以下记录基于保存的原文及仓库外隔离副本。补丁仅含有差异的片段，使用前核对现场是否已有相同修复。两个补丁涉及相同首领事件，先处理门机关，再处理变身。

|顺序与文件|原件复现|补丁处理|
|---|---|---|
|1 · `boss-reentry.patch`|五场队长进入开战后的管理分支，不能重进。女王队员按中文显示名查实例，取得空值|开战后按远征类型名和频道查实例，只放行可重进的本队成员。缺实例、已销毁、已通关、已过期及身在其他事件都拒绝|
|2 · `boss-gate.patch`|模拟大厅找不到 2118002 时，开场更新门报错，通关已置位但退场计时未启动。未证明现场地图缺机关|大厅或机关不存在时跳过机关更新，保留战斗和退场计时|
|3 · `boss-phase.patch`|五种中间形态在两次轮询之间被击杀，轮询找不到怪物，战场空置且无法通关|只在有效玩家击杀当前形态后，沿用原变身流程恢复 1 HP 本体。补最后一击才通关。清怪、误报、换形、超时和异实例不能恢复本体或通关|

`MapleMap.removeKilledMonsterObject` 在通知事件前移除怪物，`Monster.disposeMapObject` 将 HP 设为 −1。原变身代码将继承值最低设为 1。补丁跳过再次移除已死怪物，使用 `applyAndGetHpDamage(delta, true)` 保留至少 1 HP，避免新怪登场瞬间又被攻击导致继承时扣成负数。EIM 在执行脚本前决定是否调用 `allMonstersDead`，恢复本体时尚未置位 defeatedBoss，因此不能提前召唤宝箱。

## 复验

在服务端仓库根目录运行。Node 直接读本机脚本，缺少原事件文件的干净检出不能单独运行。可用环境变量 `XY083_BOSS_SCRIPT_DIR` 指向隔离副本中的 `scripts-zh-CN`。

```powershell
node --test xy_docs/xy083-artisan/boss-hooks.test.mjs
git apply --check --whitespace=error-all xy_docs/xy083-artisan/boss-reentry.patch xy_docs/xy083-artisan/boss-gate.patch xy_docs/xy083-artisan/boss-phase.patch
```

上面的补丁检查适用于修复前的脚本。修复后的副本启用严格模式复测。

```powershell
$env:XY083_BOSS_EXPECT_FIXES = '1'
node --test xy_docs/xy083-artisan/boss-hooks.test.mjs
```

原件 22 项通过，原有重进问题以诊断输出。隔离副本依次应用三个补丁后严格模式 34 项通过，含五种中间形态、1 HP 回场、真实本体击杀、宝箱、超时与重复回调。Java 参战规则另见 `ArtisanRunTest`。Node 测试没有启动游戏、调用数据库或运行 GraalJS，仍需联机验证脚本绑定、实际地图机关、奖励和断线后角色重登。

本机复验完成。三个补丁已用于现有五份事件脚本和五份入口脚本，严格模式 34 项通过，git apply --reverse --check 通过。请勿在同一现场重复应用。版本库只保存本次增量，其他环境需要原始脚本作为基线。
