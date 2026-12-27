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

public enum SendOpcode implements Opcode {

    LOGIN_STATUS(0x00), // 登录状态
    GUEST_ID_LOGIN(0x01), // 游客ID登录
    ACCOUNT_INFO(0x02), // 账户信息
    SERVERSTATUS(0x03), // 服务器状态（CHECK_USER_LIMIT_RESULT）
    GENDER_DONE(0x04), // 性别设置结果（SET_ACCOUNT_RESULT）
    CONFIRM_EULA_RESULT(0x05), // EULA确认结果
    CHECK_PINCODE(0x06), // 检查PIN码
    UPDATE_PINCODE(0x07), // 更新PIN码

    VIEW_ALL_CHAR(0x08), // 查看所有角色
    SELECT_CHARACTER_BY_VAC(0x09), // 通过VAC选择角色

    SERVERLIST(0x0A), // 服务器列表
    CHARLIST(0x0B), // 角色列表
    SERVER_IP(0x0C), // 服务器IP
    CHAR_NAME_RESPONSE(0x0D), // 角色名称响应
    ADD_NEW_CHAR_ENTRY(0x0E), // 添加新角色条目
    DELETE_CHAR_RESPONSE(0x0F), // 删除角色响应
    CHANGE_CHANNEL(0x10), // 更改频道
    PING(0x11), // 心跳检测
    KOREAN_INTERNET_CAFE_SHIT(0x12), // 韩国互联网咖啡无关紧要的内容，忽略
    CHANNEL_SELECTED(0x14), // 频道已选择
    HACKSHIELD_REQUEST(0x15), // 可能是RELOG_RESPONSE，无所谓
    RELOG_RESPONSE(0x16), // 重新登录响应
    CHECK_CRC_RESULT(0x19), // CRC检查结果
    LAST_CONNECTED_WORLD(0x1A), // 上次连接的世界
    RECOMMENDED_WORLD_MESSAGE(0x1B), // 推荐世界消息
    CHECK_SPW_RESULT(0x1C), // SPW检查结果

    /*CWvsContext::OnPacket*/
    INVENTORY_OPERATION(0x1D), // 物品栏操作
    INVENTORY_GROW(0x1E), // 扩展物品栏
    STAT_CHANGED(0x1F), // 状态改变
    GIVE_BUFF(0x20), // 施加增益效果
    CANCEL_BUFF(0x21), // 移除增益效果
    FORCED_STAT_SET(0x22), // 强制设置状态
    FORCED_STAT_RESET(0x23), // 强制重置状态
    UPDATE_SKILLS(0x24), // 更新技能
    SKILL_USE_RESULT(0x25), // 技能使用结果
    FAME_RESPONSE(0x26), // 声望响应
    SHOW_STATUS_INFO(0x27), // 显示状态信息
    OPEN_FULL_CLIENT_DOWNLOAD_LINK(0x28), // 打开完整客户端下载链接
    MEMO_RESULT(0x29), // 备忘录结果
    MAP_TRANSFER_RESULT(0x2A), // 地图转移结果
    WEDDING_PHOTO(0x2B), // 结婚照片（ANTI_MACRO_RESULT在某些版本可能是这个）
    CLAIM_RESULT(0x2D), // 领取结果
    CLAIM_AVAILABLE_TIME(0x2E), // 领取可用时间
    CLAIM_STATUS_CHANGED(0x2F), // 领取状态改变
    SET_TAMING_MOB_INFO(0x30), // 设置驯服怪物信息
    QUEST_CLEAR(0x31), // 任务完成
    ENTRUSTED_SHOP_CHECK_RESULT(0x32), // 委托商店检查结果
    SKILL_LEARN_ITEM_RESULT(0x33), // 学习技能物品结果
    GATHER_ITEM_RESULT(0x34), // 收集物品结果
    SORT_ITEM_RESULT(0x35), // 整理物品结果
    SUE_CHARACTER_RESULT(0x37), // 控诉角色结果
    TRADE_MONEY_LIMIT(0x39), // 交易金钱限制
    SET_GENDER(0x3A), // 设置性别
    GUILD_BBS_PACKET(0x3B), // 公会公告板数据包
    CHAR_INFO(0x3D), // 角色信息
    PARTY_OPERATION(0x3E), // 组队操作
    BUDDYLIST(0x3F), // 好友列表
    GUILD_OPERATION(0x41), // 公会操作
    ALLIANCE_OPERATION(0x42), // 联盟操作
    SPAWN_PORTAL(0x43), // 生成传送门
    SERVERMESSAGE(0x44), // 服务器消息
    INCUBATOR_RESULT(0x45), // 孵化器结果
    SHOP_SCANNER_RESULT(0x46), // 商店扫描结果
    SHOP_LINK_RESULT(0x47), // 商店链接结果

    MARRIAGE_REQUEST(0x48), // 结婚请求
    MARRIAGE_RESULT(0x49), // 结婚结果
    WEDDING_GIFT_RESULT(0x4A), // 结婚礼物结果
    NOTIFY_MARRIED_PARTNER_MAP_TRANSFER(0x4B), // 通知结婚伴侣地图转移

    CASH_PET_FOOD_RESULT(0x4C), // 宠物食物结果
    SET_WEEK_EVENT_MESSAGE(0x4D), // 设置周活动消息
    SET_POTION_DISCOUNT_RATE(0x4E), // 设置药水折扣率

    BRIDLE_MOB_CATCH_FAIL(0x4F), // 鞍具捕捉怪物失败
    IMITATED_NPC_RESULT(0x50), // 仿冒NPC结果
    IMITATED_NPC_DATA(0x51), // 仿冒NPC数据
    LIMITED_NPC_DISABLE_INFO(0x52), // 限时NPC禁用信息
    MONSTER_BOOK_SET_CARD(0x53), // 怪物图鉴设置卡片
    MONSTER_BOOK_SET_COVER(0x54), // 怪物图鉴设置封面
    HOUR_CHANGED(0x55), // 时间变化
    MINIMAP_ON_OFF(0x56), // 小地图开关
    CONSULT_AUTHKEY_UPDATE(0x57), // 咨询认证密钥更新
    CLASS_COMPETITION_AUTHKEY_UPDATE(0x58), // 竞技场认证密钥更新
    WEB_BOARD_AUTHKEY_UPDATE(0x59), // 网络论坛认证密钥更新
    SESSION_VALUE(0x5A), // 会话值
    PARTY_VALUE(0x5B), // 组队值
    FIELD_SET_VARIABLE(0x5C), // 字段设置变量
    BONUS_EXP_CHANGED(0x5D), // 奖励经验值变化（猜测，不确定v83中的opcode）

    FAMILY_CHART_RESULT(0x5E), // 家族图表结果
    FAMILY_INFO_RESULT(0x5F), // 家族信息结果
    FAMILY_RESULT(0x60), // 家族结果
    FAMILY_JOIN_REQUEST(0x61), // 家族加入请求
    FAMILY_JOIN_REQUEST_RESULT(0x62), // 家族加入请求结果
    FAMILY_JOIN_ACCEPTED(0x63), // 家族加入接受
    FAMILY_PRIVILEGE_LIST(0x64), // 家族权限列表
    FAMILY_REP_GAIN(0x65), // 家族声望获得
    FAMILY_NOTIFY_LOGIN_OR_LOGOUT(0x66), // 通知家族成员登录或登出
    FAMILY_SET_PRIVILEGE(0x67), // 设置家族权限
    FAMILY_SUMMON_REQUEST(0x68), // 家族召唤请求

    NOTIFY_LEVELUP(0x69), // 通知等级提升
    NOTIFY_MARRIAGE(0x6A), // 通知结婚
    NOTIFY_JOB_CHANGE(0x6B), // 通知职业变更
    // SET_BUY_EQUIP_EXT(0x6C),  // 可能是额外的饰品插槽，用于其他版本？
    MAPLE_TV_USE_RES(0x6D), // Maple TV使用结果（不是空白，是一个弹窗）
    AVATAR_MEGAPHONE_RESULT(0x6E), // 头像喇叭结果（机器人无用）
    SET_AVATAR_MEGAPHONE(0x6F), // 设置头像喇叭
    CLEAR_AVATAR_MEGAPHONE(0x70), // 清除头像喇叭
    CANCEL_NAME_CHANGE_RESULT(0x71), // 取消更改名字结果
    CANCEL_TRANSFER_WORLD_RESULT(0x72), // 取消转移世界结果
    DESTROY_SHOP_RESULT(0x73), // 销毁商店结果
    FAKE_GM_NOTICE(0x74), // 假GM通知（坏家伙）
    SUCCESS_IN_USE_GACHAPON_BOX(0x75), // 成功使用扭蛋机箱
    NEW_YEAR_CARD_RES(0x76), // 新年贺卡结果
    RANDOM_MORPH_RES(0x77), // 随机变身结果
    CANCEL_NAME_CHANGE_BY_OTHER(0x78), // 由他人取消更改名字
    SET_EXTRA_PENDANT_SLOT(0x79), // 设置额外饰品插槽
    SCRIPT_PROGRESS_MESSAGE(0x7A), // 脚本进度消息
    DATA_CRC_CHECK_FAILED(0x7B), // 数据CRC检查失败
    MACRO_SYS_DATA_INIT(0x7C), // 宏系统数据初始化

    /*CStage::OnPacket*/
    SET_FIELD(0x7D), // 设置字段
    SET_ITC(0x7E), // 设置ITC
    SET_CASH_SHOP(0x7F), // 设置现金商店

    /*CField::OnPacket*/
    SET_BACK_EFFECT(0x80), // 设置背景特效
    SET_MAP_OBJECT_VISIBLE(0x81), // 设置地图对象可见性
    CLEAR_BACK_EFFECT(0x82), // 清除背景特效
    BLOCKED_MAP(0x83), // 被阻止的地图
    BLOCKED_SERVER(0x84), // 被阻止的服务器
    FORCED_MAP_EQUIP(0x85), // 强制地图装备
    MULTICHAT(0x86), // 多人聊天
    WHISPER(0x87), // 密语
    SPOUSE_CHAT(0x88), // 配偶聊天
    SUMMON_ITEM_INAVAILABLE(0x89), // 在此地图无法使用召唤物品

    FIELD_EFFECT(0x8A), // 场景效果
    FIELD_OBSTACLE_ONOFF(0x8B), // 场景障碍物开关
    FIELD_OBSTACLE_ONOFF_LIST(0x8C), // 场景障碍物开关列表
    FIELD_OBSTACLE_ALL_RESET(0x8D), // 重置所有场景障碍物
    BLOW_WEATHER(0x8E), // 吹风天气效果
    PLAY_JUKEBOX(0x8F), // 播放点唱机

    ADMIN_RESULT(0x90), // 管理员结果
    OX_QUIZ(0x91), // QUIZ（OX问答）
    GMEVENT_INSTRUCTIONS(0x92), // DESC（游戏事件说明）
    CLOCK(0x93), // 时钟
    CONTI_MOVE(0x94), // 连续移动
    CONTI_STATE(0x95), // 连续状态
    SET_QUEST_CLEAR(0x96), // 设置任务完成
    SET_QUEST_TIME(0x97), // 设置任务时间
    ARIANT_RESULT(0x98),    // thanks lrenex // ARIANT结果
    SET_OBJECT_STATE(0x99), // 设置物体状态
    STOP_CLOCK(0x9A), // 停止时钟
    ARIANT_ARENA_SHOW_RESULT(0x9B), // ARIANT竞技场显示结果
    PYRAMID_GAUGE(0x9D), // 金字塔计数器
    PYRAMID_SCORE(0x9E), // 金字塔分数
    QUICKSLOT_INIT(0x9F),//LP_QuickslotMappedInit // 快捷栏初始化
    SPAWN_PLAYER(0xA0), // 生成玩家
    REMOVE_PLAYER_FROM_MAP(0xA1), // 从地图移除玩家
    CHATTEXT(0xA2), // 聊天文本（类型0）
    CHATTEXT1(0xA3), // 聊天文本（类型1）
    CHALKBOARD(0xA4), // 黑板
    UPDATE_CHAR_BOX(0xA5), // 更新角色盒子
    SHOW_CONSUME_EFFECT(0xA6), // 显示消耗效果
    SHOW_SCROLL_EFFECT(0xA7), // 显示卷轴效果

    SPAWN_PET(0xA8), // 生成宠物
    MOVE_PET(0xAA), // 移动宠物
    PET_CHAT(0xAB), // 宠物对话
    PET_NAMECHANGE(0xAC), // 更改宠物名字
    PET_EXCEPTION_LIST(0xAD), // 宠物异常列表
    PET_COMMAND(0xAE), // 宠物命令
    SPAWN_SPECIAL_MAPOBJECT(0xAF), // 生成特殊地图对象
    REMOVE_SPECIAL_MAPOBJECT(0xB0), // 移除特殊地图对象
    MOVE_SUMMON(0xB1), // 移动召唤兽
    SUMMON_ATTACK(0xB2), // 召唤兽攻击
    DAMAGE_SUMMON(0xB3), // 召唤兽受到伤害
    SUMMON_SKILL(0xB4), // 召唤兽技能
    SPAWN_DRAGON(0xB5), // 生成龙
    MOVE_DRAGON(0xB6), // 移动龙
    REMOVE_DRAGON(0xB7), // 移除龙
    MOVE_PLAYER(0xB9), // 移动玩家
    CLOSE_RANGE_ATTACK(0xBA), // 近战攻击
    RANGED_ATTACK(0xBB), // 远程攻击
    MAGIC_ATTACK(0xBC), // 魔法攻击
    ENERGY_ATTACK(0xBD), // 能量攻击
    SKILL_EFFECT(0xBE), // 技能效果
    CANCEL_SKILL_EFFECT(0xBF), // 取消技能效果
    DAMAGE_PLAYER(0xC0), // 玩家受到伤害
    FACIAL_EXPRESSION(0xC1), // 表情符号
    SHOW_ITEM_EFFECT(0xC2), // 显示物品效果
    SHOW_CHAIR(0xC4), // 显示椅子
    UPDATE_CHAR_LOOK(0xC5), // 更新角色外观
    SHOW_FOREIGN_EFFECT(0xC6), // 显示远程效果
    GIVE_FOREIGN_BUFF(0xC7), // 给予远程增益效果
    CANCEL_FOREIGN_BUFF(0xC8), // 取消远程增益效果
    UPDATE_PARTYMEMBER_HP(0xC9), // 更新组队成员HP
    GUILD_NAME_CHANGED(0xCA), // 公会名称改变
    GUILD_MARK_CHANGED(0xCB), // 公会标志改变
    THROW_GRENADE(0xCC), // 抛掷手榴弹
    CANCEL_CHAIR(0xCD), // 取消椅子
    SHOW_ITEM_GAIN_INCHAT(0xCE), // 在聊天中显示获得物品
    DOJO_WARP_UP(0xCF), // 武道馆传送准备
    LUCKSACK_PASS(0xD0), // 幸运袋成功
    LUCKSACK_FAIL(0xD1), // 幸运袋失败
    MESO_BAG_MESSAGE(0xD2), // 金币背包消息
    UPDATE_QUEST_INFO(0xD3), // 更新任务信息
    ON_NOTIFY_HP_DEC_BY_FIELD(0xD4), // 通知字段减少HP
    PLAYER_HINT(0xD6), // 玩家提示
    MAKER_RESULT(0xD9), // 制作器结果
    KOREAN_EVENT(0xDB), // 韩国活动
    OPEN_UI(0xDC), // 打开UI
    LOCK_UI(0xDD), // 锁定UI
    DISABLE_UI(0xDE), // 禁用UI
    SPAWN_GUIDE(0xDF), // 生成引导者
    TALK_GUIDE(0xE0), // 引导者对话
    SHOW_COMBO(0xE1), // 显示连击
    COOLDOWN(0xEA), // 冷却时间
    SPAWN_MONSTER(0xEC), // 生成怪物
    KILL_MONSTER(0xED), // 击杀怪物
    SPAWN_MONSTER_CONTROL(0xEE), // 控制生成怪物
    MOVE_MONSTER(0xEF), // 移动怪物
    MOVE_MONSTER_RESPONSE(0xF0), // 移动怪物响应
    APPLY_MONSTER_STATUS(0xF2), // 应用怪物状态
    CANCEL_MONSTER_STATUS(0xF3), // 取消怪物状态
    RESET_MONSTER_ANIMATION(0xF4),//LOL? o.o // 重置怪物动画
    //Something with mob, but can't figure out00 // 与怪物有关，但无法确定
    DAMAGE_MONSTER(0xF6), // 怪物受到伤害
    ARIANT_THING(0xF9), // ARIANT相关操作
    SHOW_MONSTER_HP(0xFA), // 显示怪物HP
    CATCH_MONSTER(0xFB), // 捕捉怪物
    CATCH_MONSTER_WITH_ITEM(0xFC), // 使用物品捕捉怪物
    SHOW_MAGNET(0xFD), // 显示磁铁效果
    SPAWN_NPC(0x101), // 生成NPC
    REMOVE_NPC(0x102), // 移除NPC
    SPAWN_NPC_REQUEST_CONTROLLER(0x103), // 请求控制NPC生成
    NPC_ACTION(0x104), // NPC动作
    SET_NPC_SCRIPTABLE(0x107), // 设置NPC可脚本化
    SPAWN_HIRED_MERCHANT(0x109), // 生成雇佣商人
    DESTROY_HIRED_MERCHANT(0x10A), // 销毁雇佣商人
    UPDATE_HIRED_MERCHANT(0x10B), // 更新雇佣商人
    DROP_ITEM_FROM_MAPOBJECT(0x10C), // 从地图对象掉落物品
    REMOVE_ITEM_FROM_MAP(0x10D), // 从地图移除物品
    CANNOT_SPAWN_KITE(0x10E), // 无法生成风筝
    SPAWN_KITE(0x10F), // 生成风筝
    REMOVE_KITE(0x110), // 移除风筝
    SPAWN_MIST(0x111), // 生成迷雾
    REMOVE_MIST(0x112), // 移除迷雾
    SPAWN_DOOR(0x113), // 生成门
    REMOVE_DOOR(0x114), // 移除门
    REACTOR_HIT(0x115), // 反应堆被击中
    REACTOR_SPAWN(0x117), // 生成反应堆
    REACTOR_DESTROY(0x118), // 销毁反应堆
    SNOWBALL_STATE(0x119), // 雪球状态
    HIT_SNOWBALL(0x11A), // 击中雪球
    SNOWBALL_MESSAGE(0x11B), // 雪球消息
    LEFT_KNOCK_BACK(0x11C), // 左侧击退
    COCONUT_HIT(0x11D), // 击中椰子
    COCONUT_SCORE(0x11E), // 椰子得分
    GUILD_BOSS_HEALER_MOVE(0x11F), // 公会长老移动
    GUILD_BOSS_PULLEY_STATE_CHANGE(0x120), // 公会长老滑轮状态改变
    MONSTER_CARNIVAL_START(0x121), // 怪物嘉年华开始
    MONSTER_CARNIVAL_OBTAINED_CP(0x122), // 获得怪物嘉年华CP
    MONSTER_CARNIVAL_PARTY_CP(0x123), // 怪物嘉年华队伍CP
    MONSTER_CARNIVAL_SUMMON(0x124), // 怪物嘉年华召唤
    MONSTER_CARNIVAL_MESSAGE(0x125), // 怪物嘉年华消息
    MONSTER_CARNIVAL_DIED(0x126), // 怪物嘉年华死亡
    MONSTER_CARNIVAL_LEAVE(0x127), // 离开怪物嘉年华

    ARIANT_ARENA_USER_SCORE(0x129), // ARIANT竞技场用户得分
    SHEEP_RANCH_INFO(0x12B), // 羊牧场信息
    SHEEP_RANCH_CLOTHES(0x12C), // 羊牧场服装
    WITCH_TOWER_SCORE_UPDATE(0x12D),    // thanks lrenex // 巫师塔得分更新
    HORNTAIL_CAVE(0x12E), // 角龙头洞
    ZAKUM_SHRINE(0x12F), // 泽库姆神殿
    NPC_TALK(0x130), // NPC对话
    OPEN_NPC_SHOP(0x131), // 打开NPC商店
    CONFIRM_SHOP_TRANSACTION(0x132), // 确认商店交易
    ADMIN_SHOP_MESSAGE(0x133),//lame :P // 管理员商店消息
    ADMIN_SHOP(0x134), // 管理员商店
    STORAGE(0x135), // 仓库
    FREDRICK_MESSAGE(0x136), // Fredrick消息
    FREDRICK(0x137), // Fredrick操作
    RPS_GAME(0x138), // 石头剪刀布游戏
    MESSENGER(0x139), // 消息传递
    PLAYER_INTERACTION(0x13A), // 玩家互动

    TOURNAMENT(0x13B), // 锦标赛
    TOURNAMENT_MATCH_TABLE(0x13C), // 锦标赛匹配表
    TOURNAMENT_SET_PRIZE(0x13D), // 设置锦标赛奖品
    TOURNAMENT_UEW(0x13E), // 锦标赛未知功能
    TOURNAMENT_CHARACTERS(0x13F),//they never coded this :| // 锦标赛角色（他们从未实现这个功能）

    WEDDING_PROGRESS(0x140),//byte step, int groomid, int brideid // 结婚进度
    WEDDING_CEREMONY_END(0x141), // 结婚仪式结束

    PARCEL(0x142), // 礼包

    CHARGE_PARAM_RESULT(0x143), // 充值参数结果
    QUERY_CASH_RESULT(0x144), // 查询现金结果
    CASHSHOP_OPERATION(0x145), // 现金商店操作
    CASHSHOP_PURCHASE_EXP_CHANGED(0x146),   // found thanks to Arnah (Vertisy) // 现金商店购买经验变化
    CASHSHOP_GIFT_INFO_RESULT(0x147), // 现金商店礼物信息结果
    CASHSHOP_CHECK_NAME_CHANGE(0x148), // 检查现金商店姓名更改
    CASHSHOP_CHECK_NAME_CHANGE_POSSIBLE_RESULT(0x149), // 检查现金商店姓名更改可能性结果
    CASHSHOP_REGISTER_NEW_CHARACTER_RESULT(0x14A), // 注册新角色结果
    CASHSHOP_CHECK_TRANSFER_WORLD_POSSIBLE_RESULT(0x14B), // 检查转移世界可能性结果
    CASHSHOP_GACHAPON_STAMP_RESULT(0x14C), // 现金商店扭蛋印章结果
    CASHSHOP_CASH_ITEM_GACHAPON_RESULT(0x14D), // 现金商店现金物品扭蛋结果
    CASHSHOP_CASH_GACHAPON_OPEN_RESULT(0x14E), // 现金商店现金扭蛋打开结果

    KEYMAP(0x14F), // 键盘映射
    AUTO_HP_POT(0x150), // 自动使用HP药水
    AUTO_MP_POT(0x151), // 自动使用MP药水
    SEND_TV(0x155), // 发送电视
    REMOVE_TV(0x156), // 移除电视
    ENABLE_TV(0x157), // 启用电视
    MTS_OPERATION2(0x15B), // MTS操作2
    MTS_OPERATION(0x15C), // MTS操作
    MAPLELIFE_RESULT(0x15D), // MapleLife结果
    MAPLELIFE_ERROR(0x15E), // MapleLife错误
    VICIOUS_HAMMER(0x162), // 恶毒锤子
    VEGA_SCROLL(0x166), // VEGA卷轴
    DPT_TRACKER(0x3714), // 个人伤害统计
    // 192 原生战斗统计：OnServerOnCalcRequestResult@0x628900 下行 956(0x3BC)，包体恒为 1B 许可，勿加 subtype。
    BATTLE_STATS_RESULT(0x3BC), // 战斗统计许可（服务端→客户端，1B m_bServerOnCalc）
    // 组队/地图聚合下发：独立下行 0x3BD，避免改动 DPT_TRACKER(0x3714) 既有伤害榜子类型。
    BATTLE_STATS_PARTY(0x3BD), // 战斗统计逐队员快照（服务端→客户端，byte subtype + 队员字段）
    LIMIT_BREAK_SYNC(0x3730), // 角色破功伤害上限同步（与客户端既有 opcode 一致）
    // 窗口版现金商城同步（S10 移植）：S→C 0x3731，本表空闲；0x3730 已被 LIMIT_BREAK_SYNC 占用，勿用。
    CASHSHOP_WINDOW_SYNC(0x3731), // 窗口商城：byte resp + 载荷，详见 CashShopWindowPackets

    // 2026-11-18 天气系统：世界昼夜时钟 + 天空状态 - LP_WeatherSync。
    // 字段顺序以 org.gms.server.weather.WeatherPackets 为准，须与客户端 DLL weather.cpp 一致。
    // 0x373C 按偶请求/奇回复约定保留为 recv twin，未使用；0x373D 双端已实测空闲。
    WEATHER_SYNC(0x373D),
    // 2026-11-18 天气系统：在玩家脚下放置预览路灯 - LP_LampPreview。
    // 字段顺序以 org.gms.server.lamp.LampPackets 为准。0x373E 保留为 recv twin，未使用。
    LAMP_PREVIEW(0x373F),
    // 2026-11-20 天气现实化：9 个天空的强度档（0轻/1中/2强）下发。
    // 0x3740 保留为 recv twin，未使用；0x3741 双端实测空闲。
    WEATHER_INTENSITY(0x3741),
    // 2026-11-23 V2 P0: 气象现象强度 + 游戏日期(MMdd) + 时段/季节，独立于锁死的 0x373D/0x3741。
    // 0x3742 偶位 S→C，双端新包；客户端未注册时应静默忽略。
    WEATHER_ELEMENT(0x3742),

    WORLD_MAP_PLAYERS(0x178), // 世界地图 tooltip 玩家列表回复
    WORLD_MAP_DROP_RESULT(0x179), // 世界地图掉落查询回复（服务端→客户端）
    WORLD_MAP_QUEST_MARKS(0x17C), // 世界地图任务标记快照（可接灯泡/可交付书，服务端→客户端）
    CHAT_EMOTICON(0x3716), // Kaentake 动态聊天表情广播（服务端→客户端，charId+emoticonId）
    DAILY_CHECKIN(0x3718), // 每日签到快照（服务端→客户端）
    // 2026-11-23 192 原生 28 天每日礼物（slot2 私有协议，S→C 偶数位）：
    // respType=0 配置快照 / respType=1 领奖结果；与 C→S 0x3721 配对。
    DAILY_GIFT_SNAPSHOT(0x3722), // 每日礼物快照/领奖结果（服务端→客户端）
    EXPED_DEATH_COUNT(0x3727), // 远征队共享死亡次数，int32：-1 隐藏，0 仍可继续
    // 2026-11-21 192 魔女森林 / 突破石移植（S→C）。
    WITCH_FOREST_SNAPSHOT(0x371A), // 魔女森林状态/抽奖结果快照
    BREAKTHROUGH_STONE_SNAPSHOT(0x371C), // 突破石状态/使用结果快照
    // 2026-11-21 强化族移植（S→C）：与 RecvOpcode.ENHANCE_ACTION(0x371D) 配对。
    // 自造协议，字段顺序见 CONTRACT.md 的 EnhanceResultPacket（action/result/equipSlot/
    //   5×潜能/short spark/short soul/byte starForce/short vicious/short slots）。
    ENHANCE_RESULT(0x371E), // 通用强化结果快照
    WITCH_FOREST_BROADCAST(0x371F), // 魔女森林全服获奖广播（string name,int itemId,byte grade,byte advanced）
    WEAPON_TINT_SYNC(0x372F), // 巴西服 ColorPrism 染色同步（旧包，snapshot/result/remote table）
    // 2026-11-21 七彩棱镜中文包：S→C 0x184（指南 §3.1）。
    // 0x184 在本 Send 表空闲（0x110..0x11F 为椰子/雪球等，0x178..0x17A 为世界地图/套装）。
    COLORING_PRISM(0x184), // 七彩棱镜中文包：OPEN / DYE_LIST / DYE_MERGE

    // 2026-11-12 ⑤ 套装系统：参考 E:\MXD\扩展改动\套装系统\README.md 的 0x175/0x176/0x179。
    // 注意 0x178(376)/0x179(377) 已被 WORLD_MAP 占用，故 SET_SKILL_BONUS 改用 0x17A(378)，
    // 避免与 WORLD_MAP_DROP_RESULT 撞号；0x177(375) 留给客户端→服务端请求（见 RecvOpcode）。
    BEAUTY_RESULT(0x174),          // 美容院下行：byte respType(0 OPEN/1 DATA) + 造型槽数据
    SET_ITEM_FINAL_DAMAGE(0x175),   // short 最终伤害% + int 伤害皮肤 id
    SET_ITEM_SKILL_BONUS(0x176),    // count + {setId, enabled, mapleString}
    SET_SKILL_BONUS(0x17A),         // count + {skillId, addLevel}

    // 2026-11-23 技改方案：相对「客户端版本」基线的技能等级字段覆盖（S→C）。
    // 0x3742 recv twin 保留；0x3743 = 客户端 SIDE_MENU_SYNC 下发（int revision + maple string json）；
    SIDE_MENU_SYNC(0x3743),
    // 0x3744 保留 recv twin；选用双端均未占用的 0x3745。布局见 PacketCreator.skillStatOverride。
    SKILL_STAT_OVERRIDE(0x3745),

    // 伤害皮肤选择 UI（S→C，双端私有段 0x3746..0x3749，避开 0x3743/0x3745）
    DAMAGE_SKIN_CATALOG(0x3746),   // short + ×{int skinId, long price}
    DAMAGE_SKIN_INVENTORY(0x3747), // int active + short + ×int skinId
    DAMAGE_SKIN_RESULT(0x3748),    // byte op + byte ok + int skinId + int mesos
    DAMAGE_SKIN_BROADCAST(0x3749), // int cid + int skinId
    // 2026-12-23 天气系统 3.0：行为/物理/全职业战斗倍率与 HUD 实时摘要同步包（见 WeatherEffectPackets）
    WEATHER_EFFECT_SYNC(0x374A),
    WEATHER_LIGHTNING(0x37B0),   // int mapId + int seq + byte kind + short x,y + int damage
    // 2026-12-24 元素属性伤害系统：0x374B~0x374F 与 RecvOpcode 0x374C/0x374F 双向复用
    ELEMENT_STATE_SYNC(0x374B),     // byte activeElem, byte unlockedMask, byte equippedMask, byte resonanceCount, int cdRemainMs, ...
    ELEMENT_REMOTE_VISUAL(0x374D),  // int charId, byte activeElem, byte resonanceTier, byte triggerBurst
    ELEMENT_EQUIP_SYNC(0x374E),     // byte mode, short count, ×{byte invType, short slot, ...}
    ELEMENT_BONUS_DAMAGE(0x374F),   // int attackerId, int mobOid, byte elemCode, byte elemTag, long bonusDamage, byte isSameOrigin
    DAMAGE_SKIN(0xF7), // 登录下发玩家选择的伤害皮肤ID（0=默认BasicEff）
    // ========================================================================
    // 拍卖行（197 TMS280 移植，S→C，私有段 0x3750 起）
    // 占用情况（写完本段时核对，避免冲突）：
    //   0x3730 LIMIT_BREAK_SYNC / 0x3731 CASHSHOP_WINDOW_SYNC
    //   0x373D WEATHER_SYNC / 0x373F LAMP_PREVIEW / 0x3741 WEATHER_INTENSITY
    //   0x3742 WEATHER_ELEMENT / 0x3743 SIDE_MENU_SYNC / 0x3745 SKILL_STAT_OVERRIDE
    //   0x3746..0x3749 DAMAGE_SKIN_*
    //   0x3744 / 0x374A..0x374F 保留（recv twin / 未占用）
    //   本拍卖段：0x3750 = 模式消息回包 / 0x3751 = 列表快照 /
    //             0x3752 = 出售窗口 / 0x3753 = 完成窗口 / 0x3754 = 购买反馈
    // 与 RecvOpcode.AUCTION_ACTION(0x3751) 异表同值不冲突（方向不同）。
    // ========================================================================
    AUCTION_MESSAGE(0x3750),     // int mode + int code + int invId：通用模式消息/错误码
    AUCTION_LIST(0x3751),        // int subMode + int count + ×{条目}：首页搜索/行情快照
    AUCTION_SELL_LIST(0x3752),   // int count + ×{条目}：出售窗口快照
    AUCTION_COMPLETE_LIST(0x3753), // int count + ×{条目}：完成窗口快照
    AUCTION_BUY_RESULT(0x3754),  // int code + long price + int invId：购买反馈
    // 精灵/怪物收藏（197 TMS280 移植，S→C，私有段 0x3761 起；与 RecvOpcode.FAMILIAR_ACTION 0x3760 配对）。
    // 0x3755..0x3760 保留；FAMILIAR_LIST/RESULT 为客户端解析契约，字段布局见 FamiliarHandler 顶部注释。
    FAMILIAR_LIST(0x3761),   // int count + ×{int familiarId, string name, byte grade, byte level, int exp, int skill, int opt1, int opt2, int opt3, byte summon}
    FAMILIAR_RESULT(0x3762), // int mode + int code + int familiarId
    // 2026-12-01 金币市场（282 jar 业务引擎移植，接包层自研；lead 与客户端 subagent 已对齐 opcode）：
    // S→C 0x3763/0x3764/0x3765（0x3763+ 原为 FAMILIAR 保留空闲段）；
    // 0x3763 与 RecvOpcode.MESO_MARKET_ACTION 同值但方向不同、分表不冲突。
    MESO_MARKET_BOOK(0x3763),   // 挂单簿快照：int lastPrice + short buyCount + ×{long price,long qty,int orders} + short sellCount + ×{...}
    MESO_MARKET_RESULT(0x3764), // 操作回执：int mode + int code + string message
    MESO_MARKET_ORDERS(0x3765), // 我的订单：int count + ×{long id,int buy,long price,long count,long tradeCount,long pendingMeso,long pendingPoints,string state}
    // V 核心（197 TMS280 移植，S→C，私有段 0x3771 起；与 RecvOpcode.VCORE_ACTION 0x3770 配对）。
    // 字段布局见 VCoreHandler 顶部注释（VCORE_LIST / VCORE_RESULT）。
    VCORE_LIST(0x3771),   // int count + ×22B{vcoreid/slot/level/skill1/2/3/index} + int fragments + int availableMatrixPoints
    VCORE_RESULT(0x3772), // int action + int code + int vcoreid
    RUNE_STATE(0x3774), // 282 野外符文，固定 41 字节载荷
    // 神秘/奥术之力（197 TMS280 移植，S→C，私有段 0x3781；与 RecvOpcode.FORCE_ACTION 0x3780 配对）。
    // 布局：int arcaneForce + int authenticForce + int arcaneLevel + int authenticLevel，见 ForceHandler 顶部注释。
    FORCE_INFO(0x3781), // 神秘/奥术之力信息回包
    // 公会技能（197 TMS280 移植，S→C，私有段 0x3791 起；与 RecvOpcode.GUILD_SKILL_ACTION 0x3790 配对）。
    // 字段布局见 GuildSkillHandler 顶部注释（GUILD_SKILL_LIST / GUILD_SKILL_RESULT）。
    SOUL_VISUAL(0x375B),  // caster, skill, phase, direction, origin, seconds, hit points
    GUILD_SKILL_LIST(0x3791),   // int count + ×{int skillId, int level, long timestamp, string purchaser}
    GUILD_SKILL_RESULT(0x3792), // int mode + int code + int skillId
    // 强化卷轴品质（197 TMS280 移植，S→C，私有段 0x3795/0x3796；与 RecvOpcode.SCROLL_QUALITY_ACTION 0x3794 配对）。
    // 字段布局见 ScrollQualityHandler 顶部注释（SCROLL_QUALITY_LIST / SCROLL_QUALITY_RESULT）。
    SCROLL_QUALITY_LIST(0x3795),   // int count + ×{byte index, string name, int successRate, int need, int mask, int valuesCount, int[] values}
    SCROLL_QUALITY_RESULT(0x3796), // int mode + int code + int equipSlot
    // 装备继承回包（方案A，2026-11-26）：S→C 0x3798(14232)，与 RecvOpcode.INHERIT_ACTION(0x3797) 配对。
    // 布局：int mode（回显）+ int code（0 成功 / 1 无卷轴 / 2 无源装备 / 3 无目标装备 / 4 内部错误）。
    // 成功后另发 PacketCreator.modifyInventory(true, mods) 让客户端重建 src/dec/卷轴物品。
    INHERIT_RESULT(0x3798), // int mode + int code：装备继承结果
    // 2026-12-17 武器伤害上限突破石（197 LIMITBREAK_EFFECT 对应，S→C）。
    // 布局：int chrId + byte success + int itemId + short scrollSlot + short pos
    //       + long totalLimitBreak + long delta + Equip（走 addItemInfo 追加包尾）。
    LIMITBREAK_EFFECT(0x3799),
    // HEXA 矩阵（6 转，TMS 282.3 原生号，用户拍板；与 RecvOpcode.HEXA_ACTION 0x0490 配对）。
    // 字段布局见 HexaMatrixHandler 顶部注释（lead 拍板简化布局，非 TMS282 完整变长表）；
    // 数值来源 evidence/tms282/Tms282HexaMatrixTranslators.java:41-46，勿改。
    HEXA_MESSAGE(0x0271),               // int type + int msgType + int coreId
    HEXA_SKILL_UPDATE(0x0272),          // int skillId + int level + byte enabled + byte disabled
    HEXA_STAT_UPDATE(0x0273),           // int preset + int coreId + int s1/s2/s3
    HEXA_MATRIX_INFORMATION(0x0274),    // 开窗：skillCount+技能列表 + statCount+属性列表 + int fragments
    HEXA_MATRIX_ACTIVATE_RESULT(0x0275),// byte result（0 成功 / 非0 失败）
    HEXA_SKILL_ERDA_CONVERSION(0x0277), // 埃达转换（本版保留号段，未实现下发）
    UPDATE_HPMPAALERT(0x1000), // 更新HP/MP/EXP警报
    BAG_WINDOW(0x3725), // 2026-11-30 收纳背包 S→C 快照
    // 2026-12-10 登录配置服务端下发：4 URL + 窗口商城开关，握手后登录页阶段即发。
    // 布局：byte version(=1) + byte count(=5) + 4×writeString + byte cashshop_window_mode。
    CLIENT_CONFIG(0x37A0),
    // 2026-12-18 游戏助手排行/市场 S→C（与客户端 PacketSwitch 0x37A1..0x37A4 对齐）。
    // wire 见 MapleStory-Client/docs/features/game-helper/PROTOCOL.md。
    GAME_RANK_LIST(0x37A1),      // short page + short count + ×{int rank, int charId, string name, int job, int level, int popularity, short mapId}
    GAME_RANK_MY(0x37A2),        // byte rankType + int rank + int level + int popularity
    MARKET_SEARCH_LIST(0x37A3),  // short count + ×{int itemId, string name, long unitPrice, long avg7d, int stock, short channel, int mapId, int ownerId}
    MARKET_ITEM_DETAIL(0x37A4),  // int itemId + short channel + long price + long avg7d + int stock + int mapId + string mapName + string ownerName
    GAME_HELPER_DROP_INFO(0x37A5), // int mobId + int minQty + int maxQty + int chance(万分比) + int dropRate×100 + int mesoRate×100
    GAME_NOTICE_LIST(0x37A6),    // short count + ×{int id, string title, string publishDate}
    ANDROID_COMPANION(0x37AD), // v2, owner id, powered android and heart, packed style, equipment instance
    PET_GEAR_UPDATE(0x37AB),     // version, ownerId, slot, petUID, bodyItemId, nameTag, chatBalloon
    PET_PICKUP_RULES(0x37AA),    // version + count + itemId, kind, flags, radius, maxDy
    GAME_NOTICE_DETAIL(0x37A7),  // int id + string title + string content
    GAME_QUEST_INFO(0x37A8),     // int questId + int startNpc + int endNpc + byte canStart + byte canComplete
    // 2026-12-26 聚灵磁珠（地图吸怪状态同步，S→C）：byte active + int mapId + int ownerCid + short x,y,fh,radius + int remainSec + string ownerName
    MOB_VAC_STATE(0x37A9),
    HUNT_ASSIST(0x37AC),        // 在线挂机 v1，本人准入回执及撤销
    ;
    private int code = -2;

    SendOpcode(int code) {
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
