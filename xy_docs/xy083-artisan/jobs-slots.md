# 双刀副刀与龙神四件龙装

## 范围与验收计划

本轮只调整 S9 装备槽许可和玩家穿脱操作。沿用客户端现有编号、移动包和存档结构。无数据库改动，不自动改写既有装备或职业。

| 目标 | 入口与处理 | 验收 |
| --- | --- | --- |
| G1 龙装分槽 | 客户端 Data/EquipData.cpp 对 194、195、196、197 依次取龙帽、龙坠、龙翼、龙尾。服务端据此区分同为 Tm 的龙装和坐骑 | 只允许 2200、2210～2218 在 −1000、−1001、−1002、−1003 各自对应槽穿戴。拒绝错槽、职业新手、坐骑位、现金镜像。普通坐骑仍走 −18 |
| G2 双刀互斥 | 仅 134 且槽为 Si 的副刀与盾共用 −10，要求 430～434 职业且 −11 实装 133 短刀 | 无主手、错误职业、错主手、错位均拒绝。允许换另一把 133，换盾后解除配对约束。已装副刀时先卸副刀，再卸、弃或换不匹配主手。保留已有 134 的 Wp 主武器语义 |
| G3 登录与保存 | 检查 ItemMoveHandler、InventoryManipulator、ItemFactory 和 PacketCreator，确认完整清单保留负 short | 外观摘要仅有单字节，龙四槽不投影为其他穿搭部位。登记、换装、重登、转频道与旧异常件退出路径分开核查 |
| G4 回归 | JobEquipSlotTest 覆盖规则与边界。主任务统一构建、运行测试和重启 | 单测与代码核对不替代两端实机验收。需验技能、装备属性、背包满、坐骑同穿、重登和角色外观 |

## 实施前证据

- 客户端 Character/Look/EquipSlot.h 及 EquipSlot.cpp 已定义并解析 1000～1003。Data/EquipData.cpp 在普通 islot 前分流龙装，Si 仍按盾位。
- S9 原 EquipSlot.TAMED_MOB 只认 −18，原穿戴校验忽略职业限制，原 −10 与 −11 只检查双手武器。额外约束必须早于 GM 跳过、绑定和交换副作用。
- ItemMoveHandler 的源和目的位都是 short。ItemFactory 装备位置用 setInt 写、getInt 转 short 读。PacketCreator.addInventoryInfo 将小于等于 −100 的装备放在第二组，addItemInfo 保留原始负 short。addCharEquips 是另一条单字节摘要路径。

## 实施与验收记录

1. EquipSlot.forItem 为龙装指定独立位置，其他物品仍按 islot 处理。acceptsLoadout 同时校验职业和另一手，ItemInformationProvider 在原属性与等级检查前执行。2001 可以看到客户端龙装栏，但 Character.changeJob 在 2001 时不生成龙，故须转为 2200 才能穿戴。
2. InventoryManipulator.unequip 和 drop 对有副刀的主手拒绝直接取下。换 133 主手仍可直接交换，卸副刀不检查职业，便于旧存档退出。卸装拒绝越界背包位置，正常占位仍由原流程查找空格。没有发放实物或重设现有道具限制。
3. 登录主路径 Character 约 7400 行通过 InventorySearchRtnDTO.toItem 的 Short position 构造装备，保存时约 8819 行调用 ItemFactory.INVENTORY.saveItems。客户端 CharacterParser.parse_inventory 两段均按 short 读取并传给 ItemParser.add_equip。单字节外观摘要在缓存和 GM 分支之前排除龙装，防止 −1000～−1003 被误当作其他外观槽。
4. 新增 JobEquipSlotTest 五个单测，分别覆盖龙装按号段和职业分流、普通坐骑与鞍、主副手配对、换卸主手、普通盾和原武器分类。已静态核查适用路径和变更边界。构建、执行与重启由主任务统一验收。未查实际库表宽度或玩家数据，未进行穿脱和重登实测。

旧角色已处于错误位置的装备、超时消失或管理命令直接移除主手等情况不做自动迁移。若发现残留，先卸副刀或旧位龙装再按当前条件重新穿戴。回退代码前应先将新龙装从专槽卸回背包。
