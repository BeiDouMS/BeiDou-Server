// GraalJS 只替换地图、广播和静态资源。生产 monsterKilled/clearPQ 仍从 scripts-zh-CN 加载。
const empty = () => {};
const spawns = [], timers = [], released = [], victories = [];
let fakeBody = null;
const spawned = new Map(), objects = new Map();
const map = {
    getId: () => currentMap, getEventInstance: () => wrongRoom ? null : eim,
    getWorldServer: () => ({dropMessage: empty}),
    broadcastHorntailVictory: empty, broadcastPinkBeanVictory: empty,
    broadcastBalrogVictory: name => victories.push(name), broadcastZakumVictory: empty,
    killAllMonsters: empty,
    spawnFakeMonsterOnGroundBelow: mob => {fakeBody = mob;},
    getMonsterById: id => fakeBody && id === fakeBody.getId() ? fakeBody : spawned.get(id) || null,
    makeMonsterReal: mob => released.push(mob.getId()),
    killMonster: id => {
        // S9 8830006 的 revive 为 8830001，测试在地图边界代替该次重生。
        if (id !== 8830006 || !spawns.includes(id)) throw Error("Unexpected release " + id);
        spawns.push(8830001);
    },
    spawnMonsterOnGroundBelow: mob => { spawned.set(mob.getId(), mob); spawns.push(mob.getId()); }
};
const em = {getChannelServer: () => ({getMapFactory: () => ({
    getMap: () => ({getReactorById: () => ({forceHitReactor: empty})})
})})};
const eim = {
    setObjectProperty: (k, v) => objects.set(k, v), getObjectProperty: k => objects.get(k),
    getIntProperty: k => host.getIntProperty(k),
    setIntProperty: (k, v) => host.setIntProperty(k, Number(v)),
    setProperty: (k, v, previous) => previous ?
        host.setProperty(k, String(v), true) : host.setProperty(k, String(v)),
    isEventCleared: () => host.isEventCleared(), isEventDisposed: () => disposed,
    getTimeLeft: () => remaining, getMapInstance: () => map, getInstanceMap: () => map,
    getLeader: () => host.getLeader(),
    clearPQ: () => host.clearPQ(), setEventCleared: () => host.setEventCleared(),
    showClearEffect: empty, schedule: (method, delay) => timers.push({method, delay}),
    dispatchRaiseQuestMobCount: empty,
    startEventTimer: empty, stopEventTimer: empty, dropMessage: empty, broadcastDamageRanking: empty
};
const java = {awt: {Point: function Point(x, y) {this.x=x; this.y=y;}}};
const Java = {type: name => {
    if (name === "java.awt.Point") return java.awt.Point;
    if (name.endsWith("ExpeditionType")) return {[routeCode]: expedition};
    if (name.endsWith("GameConfig")) return {getServerBoolean: () => false};
    if (name.endsWith("LifeFactory")) return {getMonster: id => ({
        getId: () => id, getMobMaxHp() { return this.maxHp; }, maxHp: 1000, hp: 1000,
        setStartingHp(maxHp) { this.hp = this.maxHp = maxHp; }, isAlive() { return this.hp > 0; },
        applyAndGetHpDamage(damage, stayAlive) { this.hp = Math.max(stayAlive ? 1 : 0, this.hp - damage); },
        hasBossHPBar: () => false
    })};
    throw Error("Unmapped host API " + name);
}};
var remaining=60000, alive=false, wrongRoom=false, disposed=false;
function dispatch(name, id, killer) {
    const mob = {getId: () => id, getMap: () => map, isAlive: () => alive,
        getPosition: () => ({x: 0, y: 0}), getHp: () => 0, getMobMaxHp: () => 515000000};
    if (name === "monsterKilled") return monsterKilled(mob, eim, killer);
    if (name === "allMonstersDead") return allMonstersDead(eim, killer);
    if (name === "playerUnregistered") return playerUnregistered(eim, null);
    if (name === "clearPQ") return clearPQ(eim);
    throw Error("Unexpected callback " + name);
}
