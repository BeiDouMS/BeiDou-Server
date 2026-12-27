/**
 * @author: Ronan
 * @event: PIERRE Battle
 * @optimized: 北斗GMS083 适配优化
 * @modified: 添加三阶段变身机制 (8900100 → 8900101 → 8900102 → 8900100)
 *
 * 变身流程:
 *   Phase 0: 8900100 HP <= 80% → 变身为 8900101，继承当前血量
 *   Phase 1: 8900101 HP <= 50% → 变身为 8900102，继承当前血量
 *   Phase 2: 8900102 HP <= 10%  → 变回 8900100，继承当前血量
 *   Phase 3: 8900100 死亡 → 通关
 *
 * 技术要点:
 *   - 使用 eim.schedule() 每500ms轮询BOSS血量
 *   - 减少新怪物HP到继承值（保持maxHP不变，HP条显示正确百分比）
 *   - 用 isTransforming 标记防止变身 killMonster 触发 monsterKilled 通关逻辑
 *   - 变身时先 spawn 新怪物（注册到 EIM mobs 列表），再 kill 旧怪物（避免 allMonstersDead 误触发）
 *   - 新形态首次刷新前继承血量
 */

var isPq = true;
const battleType = Java.type("org.gms.server.expeditions.ExpeditionType").PIERRE;
var minPlayers = battleType.getMinSize(), maxPlayers = battleType.getMaxSize();
var minLevel = battleType.getMinLevel(), maxLevel = battleType.getMaxLevel();
var entryMap = battleType.getBattleMap();
var exitMap = 105200000;
var recruitMap = 105200000;
var clearMap = 105200000;
var minMapId = 105200211;
var maxMapId = 105200211;
var eventTime = 120;     // 120 minutes
const maxLobbies = 1;

const GameConfig = Java.type('org.gms.config.GameConfig');
const LifeFactory = Java.type('org.gms.server.life.LifeFactory');


var bossId = 8900100;         // 皮埃尔 BOSS (初始形态 / 最终形态)
var treasureMobId = 8900103;  // 宝箱怪物

// === 变身配置 ===
var phase1MobId = 8900101;    // 第一阶段变身目标
var phase2MobId = 8900102;    // 第二阶段变身目标
// 第三阶段变回 bossId (8900100)

// 各形态共用本次开场的实际最大 HP。
var PHASE1_THRESHOLD = 0.80;  // 80% → 触发第一次变身
var PHASE2_THRESHOLD = 0.50;  // 50% → 触发第二次变身
var PHASE3_THRESHOLD = 0.10;  // 10%  → 触发第三次变身（变回原形）

// HP 轮询间隔（毫秒）
var HP_CHECK_INTERVAL = 500;

function init() {
    setEventRequirements();
}

function getMaxLobbies() {
    return maxLobbies;
}

function setEventRequirements() {
    var reqStr = "";
    reqStr += "\r\n   组队人数: ";
    if (maxPlayers - minPlayers >= 1) {
        reqStr += minPlayers + " ~ " + maxPlayers;
    } else {
        reqStr += minPlayers;
    }
    reqStr += "\r\n   等级要求: ";
    if (maxLevel - minLevel >= 1) {
        reqStr += minLevel + " ~ " + maxLevel;
    } else {
        reqStr += minLevel;
    }
    reqStr += "\r\n   时间限制: ";
    reqStr += eventTime + " 分钟";
    em.setProperty("party", reqStr);
}

function setEventExclusives(eim) {
    var itemSet = [];
    eim.setExclusiveItems(itemSet);
}

function setEventRewards(eim) {
    var itemSet, itemQty, evLevel, expStages, mesoStages;
    evLevel = 1;    // 战后奖励，卷轴提升成功卡随机一种
    itemSet = [5610000, 5610001];
    itemQty = [1, 1];
    eim.setEventRewards(evLevel, itemSet, itemQty);
    expStages = [];    // bonus exp given on CLEAR stage signal
    eim.setEventClearStageExp(expStages);
    mesoStages = [];    // bonus meso given on CLEAR stage signal
    eim.setEventClearStageMeso(mesoStages);
}

function afterSetup(eim) {
    // startEvent 在整队传送、入场扣次提交和开场通告之后执行。此前场内没有可攻击的首领。
    if (eim.isEventDisposed() || eim.isEventCleared() || eim.getTimeLeft() <= 0
            || eim.getIntProperty("battleReady") != 0) return;
    var mob = eim.getObjectProperty("openingBoss");
    eim.setObjectProperty("openingBoss", null);
    try {
        var map = eim.getMapInstance(entryMap);
        eim.restartEventTimer(eventTime * 60000);
        // 在公布怪物之前放行首击回调，避免首领登场即被击杀时漏掉通关。
        eim.setIntProperty("battleReady", 1);
        map.spawnMonsterOnGroundBelow(mob, new java.awt.Point(-131, 550));
        if (mob.isAlive() && map.getMonsterById(mob.getId()) == null) throw new Error("Boss spawn failed");
    } catch (err) {
        eim.setIntProperty("battleReady", 0);
        eim.setIntProperty("canJoin", 0);
        if (!eim.isEventDisposed() && !eim.isEventCleared()) {
            eim.dropMessage(5, "[远征队] 首领登场失败，本次战场关闭。请联系管理员核查入场记录。");
            end(eim);
        }
        throw err;
    }
    if (eim.isEventDisposed() || eim.isEventCleared()) return;
    eim.schedule("checkBossHp", HP_CHECK_INTERVAL);
    updateGateState(1);
}

function setup(channel) {
    var eim = em.newInstance("PIERRE" + channel);
    eim.setProperty("canJoin", 1);
    eim.setProperty("defeatedBoss", 0);
    eim.setProperty("treasureSpawned", 0);

    // === 变身状态初始化 ===
    eim.setProperty("bossPhase", "0");       // 0=初始8900100, 1=8900101, 2=8900102, 3=最终8900100
    eim.setProperty("isTransforming", "0");   // 变身标记，防止 killMonster 触发通关

    var level = 1;
    var battleMap = eim.getInstanceMap(entryMap);
    battleMap.resetPQ(level);
    battleMap.killAllMonsters();

    // setup 预检模板。实例各自持有待生成对象，失败时随 EIM 清理，不能串场。
    var mob = LifeFactory.getMonster(battleType.getFinalMob());
    if (mob == null || !mob.isAlive() || mob.getId() != battleType.getFinalMob()) throw new Error("Missing opening boss");
    eim.setObjectProperty("openingBoss", mob);
    eim.setIntProperty("battleReady", 0);
    // 注册时需要有效计时器，开战后重新计满时限。
    eim.startEventTimer(eventTime * 60000);
    setEventRewards(eim);
    setEventExclusives(eim);
    return eim;
}

// ============================
// === 变身核心逻辑 ===
// ============================

/**
 * HP 轮询函数 - 由 eim.schedule 定时调用
 * 检查当前BOSS血量，达到阈值时触发变身
 */
function checkBossHp(eim) {
    // 事件已结束或已通关，停止监控
    if (eim.isEventDisposed() || eim.isEventCleared() || eim.getTimeLeft() <= 0) return;

    var phase = eim.getIntProperty("bossPhase");
    // 最终阶段不再变身
    if (phase >= 3) return;

    // 获取当前阶段的怪物ID
    var currentMobId = getBossIdByPhase(phase);
    var map = eim.getMapInstance(entryMap);
    var boss = map.getMonsterById(currentMobId);

    // BOSS不存在或已死亡，停止监控
    if (boss == null || !boss.isAlive()) return;

    var hp = boss.getHp();
    var maxHp = boss.getMobMaxHp();
    if (maxHp <= 0) return;

    var hpPercent = hp / maxHp;

    // 检查变身阈值
    if (phase == 0 && hpPercent <= PHASE1_THRESHOLD) {
        transformBoss(eim, boss, phase1MobId, 1);
    } else if (phase == 1 && hpPercent <= PHASE2_THRESHOLD) {
        transformBoss(eim, boss, phase2MobId, 2);
    } else if (phase == 2 && hpPercent <= PHASE3_THRESHOLD) {
        transformBoss(eim, boss, bossId, 3);
    }

    // 继续监控（除非已进入最终阶段）
    phase = eim.getIntProperty("bossPhase");
    if (phase < 3 && !eim.isEventDisposed()) {
        eim.schedule("checkBossHp", HP_CHECK_INTERVAL);
    }
}

/**
 * 根据阶段获取对应怪物ID
 */
function getBossIdByPhase(phase) {
    if (phase == 0) return bossId;       // 8900100
    if (phase == 1) return phase1MobId;  // 8900101
    if (phase == 2) return phase2MobId;  // 8900102
    if (phase == 3) return bossId;       // 8900100 (最终)
    return bossId;
}

// 替身被击杀时地图可能暂时满员。保留本场返回信息，单次排队，成功后释放。
function retryBodySpawn(eim) {
    if (eim.isEventDisposed() || eim.isEventCleared() || eim.getTimeLeft() <= 0) return;
    var defeated = eim.getObjectProperty("returnFromPhase");
    if (defeated == null) return;
    if (transformBoss(eim, defeated, bossId, 3, true)) {
        eim.setObjectProperty("returnFromPhase", null);
        return;
    }
    var retries = eim.getIntProperty("bodySpawnRetries");
    if (retries >= 10) {
        eim.setObjectProperty("returnFromPhase", null);
        end(eim);
        return;
    }
    eim.setIntProperty("bodySpawnRetries", retries + 1);
    eim.schedule("retryBodySpawn", 1000);
}

// 整场使用开场本体的实际血量上限。各形态的模板上限可能与本体完全不同。
// 替身在两次轮询间被击杀时，只能由击杀回调恢复 1 HP 本体。
function transformBoss(eim, oldBoss, newMobId, newPhase, restoreBody) {
    if (eim.isEventDisposed() || eim.isEventCleared() || eim.getTimeLeft() <= 0
            || eim.getIntProperty("isTransforming") != 0) return;

    var maxHp = oldBoss.getMobMaxHp();
    var inheritedHp = restoreBody ? 1 : oldBoss.getHp();
    if (maxHp <= 0 || inheritedHp <= 0) return;
    var map = eim.getMapInstance(entryMap);
    var oldPos = oldBoss.getPosition();
    var newMob = LifeFactory.getMonster(newMobId);
    if (newMob == null) return;

    // 必须先初始化，再注册到地图。首帧血条和第一次技能判定均应使用继承值。
    newMob.setStartingHp(maxHp);
    if (inheritedHp < maxHp) newMob.applyAndGetHpDamage(maxHp - inheritedHp, true);

    eim.setIntProperty("isTransforming", 1);
    try {
        map.spawnMonsterOnGroundBelow(newMob, new java.awt.Point(oldPos.x, oldPos.y));
        // 达到容量上限时 spawnMonster 可能直接返回。必须确认本次生成的实例已入场。
        if (newMob.isAlive() && map.getMonsterById(newMobId) != newMob) return false;
        if (oldBoss.isAlive()) map.killMonster(oldBoss, null, false);
        eim.setIntProperty("bossPhase", newPhase);
    } finally {
        eim.setIntProperty("isTransforming", 0);
    }

    var messages = {
        1: "[远征队] 皮埃尔吸收了黑暗能量，变身为第二形态！",
        2: "[远征队] 皮埃尔进入了狂暴状态，小心！",
        3: "[远征队] 皮埃尔恢复了原形，做最后的挣扎！"
    };
    eim.dropMessage(5, messages[newPhase] || "[远征队] 皮埃尔变了！");
    return true;
}

// ============================
// === 原始逻辑（带变身拦截）===
// ============================

function playerEntry(eim, player) {
    eim.dropMessage(5, "[远征队] " + player.getName() + " 已进入副本地图。");
    var map = eim.getMapInstance(entryMap);
    player.changeMap(map, map.getPortal(0));

    // 开启伤害记录
    if (!eim.isEventCleared() && eim.getIntProperty("damageRankingFinished") == 0
            && GameConfig.getServerBoolean("damage_ranking")) {
        eim.startDamageRecording();
        player.dropMessage(6, "当前副本已开启伤害统计。");
    }

}

// 战斗计时和领奖计时共用超时回调。按实例只结算一次，领奖阶段不再累计伤害。
function finishDamageRanking(eim) {
    if (eim.setProperty("damageRankingFinished", "1", true) != null) return;
    try {
        eim.broadcastDamageRanking();
    } finally {
        eim.clearDamage();
    }
}

function scheduledTimeout(eim) {
    if (eim.isEventDisposed()) return;
    try {
        if (!eim.isEventCleared()) finishDamageRanking(eim);
    } finally {
        end(eim);
    }
}

function changedMap(eim, player, mapid) {
    if (mapid < minMapId || mapid > maxMapId) {
        partyPlayersCheck(eim, player);
    }
}

function changedLeader(eim, leader) {}

function playerDead(eim, player) {}

function playerRevive(eim, player) {
    if (player.getEventInstance() != eim) return false;
    partyPlayersCheck(eim, player);
    // The event has already unregistered this player. Skip the generic field return.
    if (player.getEventInstance() == null) {
        player.sendPacket(Java.type("org.gms.util.PacketCreator").removeClock());
        player.respawn(exitMap);
    }
    return false;
}

function playerDisconnected(eim, player) {
    partyPlayersCheck(eim, player);
}

function leftParty(eim, player) {}

function disbandParty(eim) {}

function monsterValue(eim, mobId) {
    // 经验回调早于通关回调，替身、宝箱和小怪不得写本场唯一击杀审计。
    return eim.getIntProperty("battleReady") == 1 && mobId == battleType.getFinalMob()
        && !eim.isEventDisposed() && !eim.isEventCleared()
        && eim.getTimeLeft() > 0 && eim.getIntProperty("isTransforming") == 0 ? 1 : 0;
}

function playerUnregistered(eim, player) {}

function playerExit(eim, player) {
    eim.unregisterPlayer(player);
    player.changeMap(exitMap, 0);
}

function end(eim) {
    var party = eim.getPlayers();
    for (var i = 0; i < party.size(); i++) {
        playerExit(eim, party.get(i));
    }
    eim.dispose();
}

function giveRandomEventReward(eim, player) {
    eim.giveEventReward(player);
}

function clearPQ(eim) {
    eim.stopEventTimer();
    eim.setEventCleared();
    eim.setProperty("canJoin", 0);  // 禁止后续玩家进入
    eim.dropMessage(5, "[远征队] 恭喜！你们成功击败了 皮埃尔！");
    updateGateState(0);
    eim.startEventTimer(300000); // 通关后5分钟强制清场，注意此时无法重连
}

function isPierre(mob) {
    return mob.getId() == bossId;
}

/**
 * 怪物被击杀回调
 *
 * 关键：变身期间 (isTransforming=1) 的 killMonster 也会触发此回调
 *       必须用 isTransforming 标记拦截，否则变身时杀8900100会误触发通关
 *
 * 只有最终阶段(phase 3)的 8900100 被玩家击杀才触发通关
 * 初始阶段(phase 0)的 8900100 被玩家直接击杀也触发通关（玩家伤害够高，没等变身就打死）
 */
function monsterKilled(mob, eim, hasKiller) {
    if (!hasKiller || eim.getIntProperty("battleReady") != 1 || eim.isEventDisposed() || eim.getTimeLeft() <= 0 || mob.isAlive()) return;
    var map = mob.getMap();
    if (map == null || map.getId() != entryMap || map.getEventInstance() != eim) return;
    // 两次检查间击杀当前替身，沿用变身流程以 1 HP 回到本体，仍须玩家最后一击。
    var phase = eim.getIntProperty("bossPhase");
    if (phase > 0 && phase < 3) {
        if (eim.getIntProperty("isTransforming") == 0 && !eim.isEventCleared()
                && mob.getId() == getBossIdByPhase(phase)
                && map.getMonsterById(bossId) == null && map.getMonsterById(mob.getId()) == null) {
            if (eim.getObjectProperty("returnFromPhase") != null) return;
            eim.setObjectProperty("returnFromPhase", mob);
            retryBodySpawn(eim);
        }
        return;
    }
    // 变身期间的 killMonster 不处理
    if (eim.getIntProperty("isTransforming") == 1) return;

    // BOSS击杀：触发通关 + 伤害排名
    // 只有 8900100 的死亡触发通关（无论phase 0还是phase 3）
    if (isPierre(mob) && eim.getIntProperty("defeatedBoss") == 0) {
        eim.setIntProperty("defeatedBoss", 1);
        eim.showClearEffect(mob.getMap().getId());
        clearPQ(eim);
        if (eim.isEventCleared()) finishDamageRanking(eim);
        if (eim.isEventCleared()) map.getWorldServer().dropMessage(6, "[远征凯旋] 远征队成功击败了皮埃尔！");
    }

    // 宝箱击杀：仅提示，不触发通关逻辑
    if (mob.getId() == treasureMobId) {
        eim.dropMessage(5, "[远征队] 宝箱已被击破！");
    }
}

/**
 * 所有怪物死亡时触发
 *
 * 关键：变身期间不触发此逻辑
 *       因为变身时先spawn新怪物再kill旧怪物，mobs列表不为空，
 *       EIM 内部不会调用 allMonstersDead，但保险起见也加标记拦截
 */
function allMonstersDead(eim) {
    // 变身期间不处理
    if (eim.getIntProperty("isTransforming") == 1) return;

    // BOSS被击杀后（defeatedBoss=1），首次触发时召唤宝箱怪物
    // 宝箱被击杀后再次触发时，treasureSpawned=1 阻止重复召唤
    if (eim.getIntProperty("defeatedBoss") == 1 && eim.getIntProperty("treasureSpawned") == 0) {
        eim.setIntProperty("treasureSpawned", 1);
        var map = eim.getMapInstance(entryMap);
        var treasureMob = LifeFactory.getMonster(treasureMobId);
        map.spawnMonsterOnGroundBelow(treasureMob, new java.awt.Point(-131, 550));
        eim.dropMessage(5, "[远征队] 神秘的宝箱出现了！");
    }
}

function cancelSchedule() {}

function updateGateState(newState) {
    var lobby = em.getChannelServer().getMapFactory().getMap(105200000);
    var gate = lobby == null ? null : lobby.getReactorById(2118002);
    if (gate != null) {
        gate.forceHitReactor(newState);
    }
}

function dispose(eim) {
    if (!eim.isEventCleared()) {
        updateGateState(0);
    }
}

function partyPlayersCheck(eim, player) {
    if (eim.isExpeditionTeamLackingNow(true, minPlayers, player)) {
        eim.unregisterPlayer(player);
        eim.dropMessage(5, "[远征队] 队长已退出远征或者队伍人数不足最低要求，无法继续。");
        end(eim);
        return false;
    } else {
        eim.dropMessage(5, "[远征队] " + player.getName() + " 已离开副本。");
        eim.unregisterPlayer(player);
        return true;
    }
}
