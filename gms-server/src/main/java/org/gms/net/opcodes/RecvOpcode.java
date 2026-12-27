/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/
package org.gms.net.opcodes;

public enum RecvOpcode implements Opcode {
    CUSTOM_PACKET(0x3713),//13 37 lol // 自定义封包
    // 192 原生战斗统计：RequestOnCalc@0x62ee00 上行 956(0x3BC)。
    // 包体：byte bOn + byte bIsNew + byte bClear +（bOn 时）short 时长秒；全库确认 0x3BC 未被占用。
    BATTLE_STATS_REQUEST(0x3BC), // 战斗统计开关请求（客户端→服务端）

    LOGIN_PASSWORD(0x01), // 登录密码
    GUEST_LOGIN(0x02), // 游客登录
    SERVERLIST_REREQUEST(0x04), // 重新请求服务器列表
    CHARLIST_REQUEST(0x05), // 请求角色列表
    SERVERSTATUS_REQUEST(0x06), // 请求服务器状态
    ACCEPT_TOS(0x07), // 接受服务条款
    SET_GENDER(0x08), // 设置性别
    AFTER_LOGIN(0x09), // 登录后操作
    REGISTER_PIN(0x0A), // 注册PIN码
    SERVERLIST_REQUEST(0x0B), // 请求服务器列表
    PLAYER_DC(0x0C), // 玩家断开连接
    VIEW_ALL_CHAR(0x0D), // 查看所有角色
    PICK_ALL_CHAR(0x0E), // 选择所有角色
    NAME_TRANSFER(0x10), // 名称转移
    WORLD_TRANSFER(0x12), // 世界转移
    CHAR_SELECT(0x13), // 角色选择
    PLAYER_LOGGEDIN(0x14), // 玩家已登录
    CHECK_CHAR_NAME(0x15), // 检查角色名称
    CREATE_CHAR(0x16), // 创建角色
    DELETE_CHAR(0x17), // 删除角色
    PONG(0x18), // 心跳响应
    CLIENT_START_ERROR(0x19), // 客户端启动错误
    CLIENT_ERROR(0x1A), // 客户端错误
    STRANGE_DATA(0x1B), // 奇怪的数据
    RELOG(0x1C), // 重新登录
    REGISTER_PIC(0x1D), // 注册图片
    CHAR_SELECT_WITH_PIC(0x1E), // 带图片的角色选择
    VIEW_ALL_PIC_REGISTER(0x1F), // 查看所有注册图片
    VIEW_ALL_WITH_PIC(0x20), // 查看所有带图片
    CHANGE_MAP(0x26), // 更改地图
    CHANGE_CHANNEL(0x27), // 更改频道
    ENTER_CASHSHOP(0x28), // 进入现金商店
    MOVE_PLAYER(0x29), // 移动玩家
    CANCEL_CHAIR(0x2A), // 取消椅子
    USE_CHAIR(0x2B), // 使用椅子
    CLOSE_RANGE_ATTACK(0x2C), // 近战攻击
    RANGED_ATTACK(0x2D), // 远程攻击
    MAGIC_ATTACK(0x2E), // 魔法攻击
    TOUCH_MONSTER_ATTACK(0x2F), // 触碰怪物攻击
    TAKE_DAMAGE(0x30), // 受到伤害
    GENERAL_CHAT(0x31), // 通用聊天
    CLOSE_CHALKBOARD(0x32), // 关闭黑板
    FACE_EXPRESSION(0x33), // 表情符号
    USE_ITEMEFFECT(0x34), // 使用物品效果
    USE_DEATHITEM(0x35), // 使用死亡物品
    MOB_BANISH_PLAYER(0x38), // 怪物驱逐玩家
    MONSTER_BOOK_COVER(0x39), // 怪物图鉴封面
    NPC_TALK(0x3A), // NPC对话
    REMOTE_STORE(0x3B), // 远程商店
    NPC_TALK_MORE(0x3C), // 继续NPC对话
    NPC_SHOP(0x3D), // NPC商店
    STORAGE(0x3E), // 仓库
    HIRED_MERCHANT_REQUEST(0x3F), // 请求雇佣商人
    FREDRICK_ACTION(0x40), // Fredrick操作
    DUEY_ACTION(0x41), // Duey操作
    OWL_ACTION(0x42),   // 发送最常用的信息给客户端     sends most searched info to client
    OWL_WARP(0x43),     // 处理玩家传送到商店        handles player warp to store
    ADMIN_SHOP(0x44), // 管理员商店
    ITEM_SORT(0x45), // 整理物品
    ITEM_SORT2(0x46), // 整理物品2
    ITEM_MOVE(0x47), // 移动物品
    USE_ITEM(0x48), // 使用物品
    CANCEL_ITEM_EFFECT(0x49), // 取消物品效果
    USE_SUMMON_BAG(0x4B), // 使用召唤袋
    PET_FOOD(0x4C), // 宠物食物
    USE_MOUNT_FOOD(0x4D), // 使用坐骑食物
    SCRIPTED_ITEM(0x4E), // 脚本物品
    USE_CASH_ITEM(0x4F), // 使用现金物品
    //USE_OWL_ITEM(0x50), ... no idea // 使用 Owl 物品（不清楚）
    USE_CATCH_ITEM(0x51), // 使用捕捉物品
    USE_SKILL_BOOK(0x52), // 使用技能书
    USE_TELEPORT_ROCK(0x54), // 使用传送石
    USE_RETURN_SCROLL(0x55), // 使用返回卷轴
    USE_UPGRADE_SCROLL(0x56), // 使用升级卷轴
    DISTRIBUTE_AP(0x57), // 分配能力点
    AUTO_DISTRIBUTE_AP(0x58), // 自动分配能力点
    HEAL_OVER_TIME(0x59), // 持续治疗
    DISTRIBUTE_SP(0x5A), // 分配技能点
    SPECIAL_MOVE(0x5B), // 特殊移动
    CANCEL_BUFF(0x5C), // 取消增益效果
    SKILL_EFFECT(0x5D), // 技能效果
    MESO_DROP(0x5E), // 金币掉落
    GIVE_FAME(0x5F), // 赠送声望
    CHAR_INFO_REQUEST(0x61), // 请求角色信息
    SPAWN_PET(0x62), // 生成宠物
    CANCEL_DEBUFF(0x63), // 取消减益效果
    CHANGE_MAP_SPECIAL(0x64), // 特殊更改地图
    USE_INNER_PORTAL(0x65), // 使用内部传送门
    TROCK_ADD_MAP(0x66), // 添加传送岩地图
    REPORT(0x6A), // 报告
    QUEST_ACTION(0x6B), // 任务操作
    //USER_CALC_DAMAGE_STAT_SET_REQUEST(0x6C), // 用户计算伤害统计设置请求（未实现）
    GRENADE_EFFECT(0x6D), // 手榴弹效果
    SKILL_MACRO(0x6E), // 技能宏
    USE_ITEM_REWARD(0x70), // 使用物品奖励
    MAKER_SKILL(0x71), // 制作器技能
    USE_TREASUER_CHEST(0x73), // 使用宝箱
    USE_REMOTE(0x74), // 使用遥控器
    WATER_OF_LIFE(0x75), // 生命之水
    ADMIN_CHAT(0x76), // 管理员聊天
    MULTI_CHAT(0x77), // 多人聊天
    WHISPER(0x78), // 密语
    SPOUSE_CHAT(0x79), // 配偶聊天
    MESSENGER(0x7A), // 消息传递
    PLAYER_INTERACTION(0x7B), // 玩家互动
    PARTY_OPERATION(0x7C), // 组队操作
    DENY_PARTY_REQUEST(0x7D), // 拒绝组队请求
    GUILD_OPERATION(0x7E), // 公会操作
    DENY_GUILD_REQUEST(0x7F), // 拒绝公会请求
    ADMIN_COMMAND(0x80), // 管理员命令
    ADMIN_LOG(0x81), // 管理员日志
    BUDDYLIST_MODIFY(0x82), // 修改好友列表
    NOTE_ACTION(0x83), // 笔记操作
    USE_DOOR(0x85), // 使用门
    CHANGE_KEYMAP(0x87), // 更改键盘映射
    RPS_ACTION(0x88), // 石头剪刀布操作
    RING_ACTION(0x89), // 戒指操作
    WEDDING_ACTION(0x8A), // 结婚操作
    WEDDING_TALK(0x8B), // 结婚对话
    WEDDING_TALK_MORE(0x8B), // 继续结婚对话
    ALLIANCE_OPERATION(0x8F), // 联盟操作
    DENY_ALLIANCE_REQUEST(0x90), // 拒绝联盟请求
    OPEN_FAMILY_PEDIGREE(0x91), // 打开家族谱系
    OPEN_FAMILY(0x92), // 打开家族
    ADD_FAMILY(0x93), // 添加家族
    SEPARATE_FAMILY_BY_SENIOR(0x94), // 通过长辈分离家族
    SEPARATE_FAMILY_BY_JUNIOR(0x95), // 通过晚辈分离家族
    ACCEPT_FAMILY(0x96), // 接受家族邀请
    USE_FAMILY(0x97), // 使用家族功能
    CHANGE_FAMILY_MESSAGE(0x98), // 更改家族消息
    FAMILY_SUMMON_RESPONSE(0x99), // 家族召唤响应
    BBS_OPERATION(0x9B), // 论坛操作
    ENTER_MTS(0x9C), // 进入MTS
    USE_SOLOMON_ITEM(0x9D), // 使用所罗门物品
    USE_GACHA_EXP(0x9E), // 使用扭蛋经验
    NEW_YEAR_CARD_REQUEST(0x9F), // 新年贺卡请求
    CASHSHOP_SURPRISE(0xA1), // 现金商店惊喜
    CLICK_GUIDE(0xA2), // 点击引导
    ARAN_COMBO_COUNTER(0xA3), // Aran连击计数器
    MOVE_PET(0xA7), // 移动宠物
    PET_CHAT(0xA8), // 宠物对话
    PET_COMMAND(0xA9), // 宠物命令
    PET_LOOT(0xAA), // 宠物拾取
    PET_AUTO_POT(0xAB), // 宠物自动使用药水
    PET_EXCLUDE_ITEMS(0xAC), // 宠物排除物品
    // 2026-12-08: 删除 PET_LOOT_192(0x217)，192拾取通道整体移除，只留083 PET_LOOT(0xAA)。
    MOVE_SUMMON(0xAF), // 移动召唤兽
    SUMMON_ATTACK(0xB0), // 召唤兽攻击
    DAMAGE_SUMMON(0xB1), // 召唤兽受到伤害
    BEHOLDER(0xB2), // Beholder（不明用途）
    MOVE_DRAGON(0xB5), // 移动龙
    CHANGE_QUICKSLOT(0xB7),//CP_QuickslotKeyMappedModified // 更改快捷栏
    MOVE_LIFE(0xBC), // 移动生命体
    AUTO_AGGRO(0xBD), // 自动仇恨
    FIELD_DAMAGE_MOB(0xBF), // 场景中怪物受到伤害
    MOB_DAMAGE_MOB_FRIENDLY(0xC0), // 怪物对友好怪物造成伤害
    MONSTER_BOMB(0xC1), // 怪物炸弹
    MOB_DAMAGE_MOB(0xC2), // 怪物对怪物造成伤害
    NPC_ACTION(0xC5), // NPC动作
    ITEM_PICKUP(0xCA), // 捡起物品
    DAMAGE_REACTOR(0xCD), // 反应堆受到伤害
    TOUCHING_REACTOR(0xCE), // 触碰反应堆
    PLAYER_MAP_TRANSFER(0xCF), // 玩家地图转换
    MAPLETV(0xFFFE),//Don't know // MapleTV（不知道）
    SNOWBALL(0xD3), // 雪球
    LEFT_KNOCKBACK(0xD4), // 左侧击退
    COCONUT(0xD5), // 椰子
    MATCH_TABLE(0xD6),//Would be cool if I ever get it to work :) // 匹配表（如果我能让它工作就好了 :））
    MONSTER_CARNIVAL(0xDA), // 怪物嘉年华
    PARTY_SEARCH_REGISTER(0xDC), // 注册组队搜索
    PARTY_SEARCH_START(0xDE), // 开始组队搜索
    PARTY_SEARCH_UPDATE(0xDF), // 更新组队搜索
    CHECK_CASH(0xE4), // 检查现金
    CASHSHOP_OPERATION(0xE5), // 现金商店操作
    COUPON_CODE(0xE6), // 优惠券代码
    OPEN_ITEMUI(0xEC), // 打开物品界面
    CLOSE_ITEMUI(0xED), // 关闭物品界面
    USE_ITEMUI(0xEE), // 使用物品界面
    MTS_OPERATION(0xFD), // MTS操作
    USE_MAPLELIFE(0x100), // 使用MapleLife
    USE_HAMMER(0x104), // 使用锤子

    WORLD_MAP_PLAYERS(0x115), // 世界地图 tooltip 玩家列表请求
    WORLD_MAP_DROP_REQUEST(0x116), // 世界地图掉落查询请求（客户端→服务端）
    WORLD_MAP_QUEST_MARKS_REQUEST(0x11E), // 世界地图任务标记快照请求（客户端→服务端，回包 0x17C）
    SET_ITEM_BONUS_REQUEST(0x177), // 悬停套装装备时按需请求展示文案（客户端→服务端）
    CHAT_EMOTICON(0x3715), // Kaentake 动态聊天表情（客户端→服务端，int emoticonId）
    DAILY_CHECKIN(0x3717), // 每日签到（客户端→服务端，byte action[+byte day]）
    // 2026-11-23 192 原生 28 天每日礼物（slot2 私有协议，C→S 奇数位）：
    // byte action(0=OPEN,1=CLAIM) + 若 CLAIM 则 byte day(1..28)；与 S→C 0x3722 配对。
    DAILY_GIFT_ACTION(0x3721), // 每日礼物请求（客户端→服务端）
    // 2026-11-21 192 魔女森林 / 突破石移植（C→S，奇/偶配对惯例）。
    WITCH_FOREST_ACTION(0x3719), // 魔女森林：byte action(0=OPEN,1=DRAW)+[byte drawType]
    BREAKTHROUGH_STONE_ACTION(0x371B), // 突破石：byte action(0=OPEN,1=USE)+[int itemId]
    // 2026-11-21 强化族移植（C→S，奇/偶配对惯例）：与 SendOpcode.ENHANCE_RESULT(0x371E) 配对。
    // 自造协议，字段顺序见 CONTRACT.md：byte action + short cashSlot + int cashId
    //   + short equipSlot + short matSlot + byte mode。
    ENHANCE_ACTION(0x371D), // 通用强化请求（魔方/锤/印章/石净化等族）
    WEAPON_TINT_ACTION(0x372E), // 巴西服 ColorPrism 染色（旧包，byte action + payload）
    // 2026-11-21 七彩棱镜中文包：C→S 0x11D（指南 §3.1）。
    // 0x11D 在本 Recv 表空闲（仅 0x115/0x116 被 WORLD_MAP 占用）；0x11C/0x11E 空闲。
    // 若与 SendOpcode.COCONUT_HIT(0x11D) 同值，方向不同（recv/send 两表独立），不冲突。
    COLORING_PRISM_ACTION(0x11D), // 七彩棱镜中文包：byte action + payload
    BEAUTY_ACTION(0x174), // 美容院：byte action(0 REQ/1 SAVE/2 APPLY/3 DELETE/4 UNLOCK) + 载荷
    // 窗口版现金商城操作（S10 移植）：C→S 0x3730，本表空闲；与 SendOpcode.CASHSHOP_WINDOW_SYNC(0x3731) 配对。
    CASHSHOP_WINDOW_ACTION(0x3730), // 窗口商城：byte action + 载荷，详见 CashShopWindowPackets
    // 伤害皮肤选择（C→S，与 SendOpcode 0x3746..0x3749 配套的私有动作段）
    DAMAGE_SKIN_APPLY(0x3746),    // int skinId：应用已拥有皮肤
    DAMAGE_SKIN_PURCHASE(0x3747), // int skinId：用游戏币购买皮肤
    // 2026-12-24 元素属性伤害系统：0x374F 与 SendOpcode.ELEMENT_BONUS_DAMAGE 异表同值，方向不同不冲突
    ELEMENT_SWITCH_REQ(0x374C),   // byte targetElem (0..6)：左轮切弹请求
    ELEMENT_ENCHANT_ACTION(0x374F), // byte mode + 载荷：客户端解锁/附魔快捷请求
    // 拍卖行（197 TMS280 移植，C→S，私有段 0x3750 起）
    // 0x3750/0x3752..0x375F 尚未占用；SendOpcode 同名段 0x3750..0x3754 为下行，不影响本表。
    // 选 0x3751（双端均未占用；与 SendOpcode.AUCTION_LIST 同值但方向不同，不冲突）。
    AUCTION_ACTION(0x3751), // int mode + 载荷：拍卖请求（13 模式，见 AuctionHandler）
    // 精灵/怪物收藏（197 TMS280 移植，C→S，私有段 0x3760 起）：0x3751 AUCTION 之后空闲段。
    // 约定 0x3752..0x375F 保留给拍卖后续扩展；精灵动作固定 0x3760。
    FAMILIAR_ACTION(0x3760), // int mode + 载荷：mode 0=进入(下发列表) / 1=召唤切换 / 2=升级，见 FamiliarHandler
    // 2026-12-01 金币市场（282 jar 业务引擎移植，接包层自研；lead 与客户端 subagent 已对齐 opcode）：
    // C→S 0x3763（0x3763..0x376F 原为 FAMILIAR 保留空闲段），与 SendOpcode.MESO_MARKET_BOOK(0x3763)
    // 同值但方向不同、分表不冲突。包体：int mode（3 上架 / 21 撤单 / 22 领取 / 23 查订单 / 24 查 book）+ 载荷。
    MESO_MARKET_ACTION(0x3763), // 金币市场请求（C→S），逐字段 available 守卫见 MesoMarketHandler
    // V 矩阵核心（197 TMS280 移植，C→S，私有段 0x3770 起）：0x3763..0x376F 保留。
    // 197 VCoreOpcode 模式：装备0/卸下1/移动2/强化4/分解5/批量分解6/制作7/栏位增强9/扩展栏位10/初始化11/锁定13/解锁14。
    VCORE_ACTION(0x3770), // int action + 载荷：V 核心操作请求，见 VCoreHandler
    RUNE_ACTION(0x3773), // 282 野外符文，同步、启动、四步和取消
    // 神秘/奥术之力（197 TMS280 移植，C→S，私有段 0x3780 起；0x3775..0x377F 保留扩展）。
    // 与 SendOpcode.FORCE_INFO(0x3781) 配对；mode 0=查询 1=升级神秘之力 2=升级奥术之力，见 ForceHandler。
    FORCE_ACTION(0x3780), // int mode：神秘/奥术之力操作请求
    // 公会技能（197 TMS280 移植，C→S，私有段 0x3790 起；0x3782..0x378F 保留扩展）。
    // 197 GuildOpcode.REC_GUILD_SKLILL_PURCHASED(44) 在 s9 改用独立 opcode，避免污染既有 GUILD_OPERATION。
    // mode 0=查询列表 / 1=购买技能 / 2=升级技能；购买/升级跟 int skillId，见 GuildSkillHandler。
    GUILD_SKILL_ACTION(0x3790), // int mode +（购买/升级时）int skillId：公会技能请求
    // 强化卷轴品质（197 TMS280 移植，C→S，私有段 0x3794=14228；0x3793 保留扩展）。
    // 与 SendOpcode.SCROLL_QUALITY_LIST(0x3795)/RESULT(0x3796) 配对；
    // mode 0=查询列表(int equipSlot) / 1=应用品质(int scrollIndex + int equipSlot)，见 ScrollQualityHandler。
    SCROLL_QUALITY_ACTION(0x3794), // int mode + 载荷：强化卷轴品质请求
    // 装备继承（传承卷轴，方案A；197 TMS280 ItemScrollHandler.java:546-550 mode==2 语义）：
    // C→S 0x3797(14231)，与 SendOpcode.INHERIT_RESULT(0x3798) 配对。
    // 布局：int mode（0=开窗校验 + int scrollSlot / 1=执行 + int scrollSlot, int srcSlot, int decSlot）。
    // 2026-11-26；slot 语义照 197：srcSlot 可 EQUIPPED(负)/EQUIP(正)，decSlot 固定 EQUIP；
    // dec 槽装备是「属性值来源」并在成功后消失，src 槽装备是幸存目标并加不可交易 flag。
    INHERIT_ACTION(0x3797), // int mode + 载荷：装备继承请求
    // HEXA 矩阵（6 转，TMS 282.3 原生号，用户拍板）：C→S 0x0490。
    // 包体 265 布局：int type（0激活/1强化/2属性/3权重/5preset/7/8）+ 变长字段，
    // 照 evidence/tms282/Tms282HexaMatrixRequest.java:10-16（TYPE 与字段顺序）。
    // 与 SendOpcode.HEXA_* (0x0271..0x0277) 配对，见 HexaMatrixHandler 顶部注释。
    HEXA_ACTION(0x0490), // HEXA 矩阵操作请求（C→S），见 HexaMatrixHandler
    SET_HPMPALERT(0x1000), // 设置HP/MP警报
    BAG_WINDOW(0x3724), // 2026-11-30 收纳背包 C→S 请求
    // 2026-12-18 游戏助手排行/市场 C→S（与客户端 OutPacket 14241/14243 对齐）。
    GAME_RANK_ACTION(0x37A1),    // int mode + 载荷（1等级榜/2人气榜+short page, 3我的排名+byte, 4搜索+byte+string）
    MARKET_SEARCH_ACTION(0x37A3),// int mode + 载荷（1搜索 string+short channel, 2刷新 string, 3详情 int+short）
    GAME_HELPER_DROP(0x37A5),    // 游戏助手怪物金币掉落查询：int mobId → S→C GAME_HELPER_DROP_INFO
    GAME_NOTICE_ACTION(0x37A6),  // 游戏助手公告：int mode(1列表+int limit/2详情+int id)
    ANDROID_STYLE(0x37AE),      // v1, template, equipment instance, current and requested appearance
    HUNT_ASSIST(0x37AC),        // 在线挂机 v1，预检、启动、心跳、释放
    GAME_QUEST_INFO(0x37A8),     // 游戏助手任务详情：int questId → 接取/交付NPC与状态
    WEATHER_LIGHTNING_READY(0x37B1), // byte version + int mapId，坐标和伤害只由服务端决定
    ;

    private int code = -2;

    RecvOpcode(int code) {
        this.code = code;
    }

    @Override
    public int getValue() {
        return code;
    }

    @Override
    public String getName() {
        return this.name();
    }
}
