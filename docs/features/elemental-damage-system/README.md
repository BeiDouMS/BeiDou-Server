# 元素属性伤害系统（elemental-damage-system）最终实现逻辑

- **需求文档**：[需求文档.md](../../../xy_docs/elemental-damage-system/需求文档.md)
- **开发详细文档**：[开发详细文档.md](../../../xy_docs/elemental-damage-system/开发详细文档.md)
- **测试文档**：[测试文档.md](../../../xy_docs/elemental-damage-system/测试文档.md)

## 核心实现概览

1. **双层融合架构**：全身装备附魔（`equip_element_enchant` + 3/6/9 共鸣）+ 左轮属性弹仓主动切换（`character_element_state` + 1s CD + 装备联动解锁）。
2. **协议契约（独立高段 `0x374B ~ 0x374F`，零侵入旧装备包）**：
   - `0x374B` `ELEMENT_STATE_SYNC`（S→C）
   - `0x374C` `ELEMENT_SWITCH_REQ`（C→S）
   - `0x374D` `ELEMENT_REMOTE_VISUAL`（S→C）
   - `0x374E` `ELEMENT_EQUIP_SYNC`（S→C）
   - `0x374F` `ELEMENT_BONUS_DAMAGE`（S→C）/ `ELEMENT_ENCHANT_ACTION`（C→S）
3. **关键数值与职业保护**：
   - 属强边际收益：`M_power = 1 + effectivePower / (220 + 0.3 * effectivePower)`；非激活元素属强 25% 折算防浪费；
   - 破免机制：`pen >= 30%` 或 6 件共鸣可将 `IMMUNE` 降级为 `25%`（`BREAK!`）；
   - 原生技能保护：牧师治愈术（`2301002`，圣 `H`）等自带 `elemAttr` 的技能主伤害绝不被左轮覆盖；追伤段独立按左轮结算，双属性一致触发 `+15%` 同源共鸣。
4. **客户端交互与视觉**：
   - `UIElementRevolver` 6+1 左轮 HUD（像素资产 `assets/elemental/*.png` + 程序化兜底、280ms 弹性旋转、极坐标点击、滚轮、`F9`/`Alt+Q`/`Alt+E`、Boss/怪物弱点脉冲提示、CD 遮罩、可拖动存档）；
   - `DamageNumber` 双轨呈现（保留原伤害皮肤 + 左侧 16×16 元素微章 + `WEAK!/RESIST/BREAK!/IMMUNE` 标 + 0.75x 染色追伤副段）；
   - `Char` 公转光球（1/2/3 颗随共鸣档位变化，前后景分层渲染，远端玩家可见）+ 0.40s 切弹爆发环 + 0.30s 换装流光；
   - `EquipTooltip` `【元素附魔】` 区块与 `UIBuffList` 联动。
5. **运维与调试**：Flyway `V1.11.86`、`GameConfig` 热更新、`/elemental/v1/config` REST 接口、`gms-ui` 可视化热配置页、`!elem` GM 调试指令与 `scripts-zh-CN/npc/elemental_enchanter.js` NPC 脚本。
