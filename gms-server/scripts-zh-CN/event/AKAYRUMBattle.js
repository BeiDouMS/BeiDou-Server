/**
 * @author: Ronan
 * @event: AKAYRUM Battle
 * @optimized: 北斗GMS083 适配优化
 */

var isPq = true;
const battleType = Java.type("org.gms.server.expeditions.ExpeditionType").AKAYRUM;
var minPlayers = battleType.getMinSize(), maxPlayers = battleType.getMaxSize();
var minLevel = battleType.getMinLevel(), maxLevel = battleType.getMaxLevel();
var entryMap = battleType.getBattleMap();
var exitMap = 272030300;
var recruitMap = 272030300;
var clearMap = 272030300;

var minMapId = 272030400;
var maxMapId = 272030400;

var eventTime = 120;     // 120 minutes

const maxLobbies = 1;

const GameConfig = Java.type('org.gms.config.GameConfig');
const LifeFactory = Java.type('org.gms.server.life.LifeFactory');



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
        map.spawnMonsterOnGroundBelow(mob, new java.awt.Point(-65, -195));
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
    updateGateState(1);
}

function setup(channel) {
    var eim = em.newInstance("AKAYRUM" + channel);
    eim.setProperty("canJoin", 1);
    eim.setProperty("defeatedBoss", 0);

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

/**
 * 处理玩家进入远征副本事件 - 当玩家进入远征副本时触发
 * @param {ExpeditionInstanceManager} eim - 远征副本实例管理器
 * @param {Player} player - 进入副本的玩家对象
 * @returns {void}
 * @description 当玩家进入副本时发送系统消息，并将玩家传送到副本入口地图
 */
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

/**
 * 处理玩家切换地图事件 - 当玩家在远征副本中切换地图时触发
 * @param {ExpeditionInstanceManager} eim - 远征副本实例管理器
 * @param {Player} player - 触发事件的玩家对象
 * @param {number} mapid - 玩家切换到的地图ID
 * @returns {void}
 * @description 当玩家切换到副本允许范围外的地图时，执行玩家移除逻辑
 */
function changedMap(eim, player, mapid) {
    if (mapid < minMapId || mapid > maxMapId) {
        partyPlayersCheck(eim, player);
    }
}

function changedLeader(eim, leader) {}

function playerDead(eim, player) {}

/**
 * 处理玩家复活事件 - 当玩家在远征副本中复活时触发
 * @param {ExpeditionInstanceManager} eim - 远征副本实例管理器
 * @param {Player} player - 触发事件的玩家对象
 * @returns {void}
 */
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

/**
 * 处理玩家断线事件 - 当玩家在远征副本中断开连接时触发
 * @param {ExpeditionInstanceManager} eim - 远征副本实例管理器
 * @param {Player} player - 触发事件的玩家对象
 * @returns {void}
 */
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
    eim.dropMessage(5, "[远征队] 恭喜！你们成功击败了 阿卡伊勒！");
    updateGateState(0);
    eim.startEventTimer(300000); // 通关后5分钟强制清场，注意此时无法重连
}

function isAKAYRUM(mob) {
    var mobid = mob.getId();
    return (mobid == 8860000);
}

function monsterKilled(mob, eim, hasKiller) {
    if (!hasKiller || eim.getIntProperty("battleReady") != 1 || eim.isEventDisposed() || eim.isEventCleared() || eim.getTimeLeft() <= 0 || mob.isAlive()) return;
    var map = mob.getMap();
    if (map == null || map.getId() != entryMap || map.getEventInstance() != eim) return;
    if (isAKAYRUM(mob) && eim.getIntProperty("defeatedBoss") == 0) {
        eim.setIntProperty("defeatedBoss", 1);
        eim.showClearEffect(mob.getMap().getId());
        clearPQ(eim);
        if (eim.isEventCleared()) finishDamageRanking(eim);

        if (eim.isEventCleared()) map.getWorldServer().dropMessage(6, "[远征凯旋] 远征队成功击败了阿卡伊勒！");
    }
}

function allMonstersDead(eim) {}

function cancelSchedule() {}

function updateGateState(newState) {    // thanks Conrad for noticing missing gate update
    var lobby = em.getChannelServer().getMapFactory().getMap(272030300);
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

/**
 * 检测队伍人数是否满足最低人数要求
 * @param {ExpeditionInstanceManager} eim - 远征副本实例管理器
 * @param {Player} player - 触发事件的玩家对象
 * @returns {void}
 */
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
