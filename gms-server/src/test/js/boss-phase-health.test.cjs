'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const hostSource = fs.readFileSync(path.join(__dirname, 'boss-settlement-host.cjs'), 'utf8');
const scenarios = [
    ['CQ', 8920100, 105200311, [80, 65, 45, 10]],
    ['PIERRE', 8900100, 105200211, [80, 50, 10]]
];

function stage(routeCode, body, currentMap) {
    const state = {battleReady: 1, bossPhase: 0};
    const host = {
        getIntProperty: k => state[k] || 0,
        setIntProperty: (k, v) => { state[k] = v; },
        setProperty: (k, v) => { state[k] = Number(v); },
        isEventCleared: () => false
    };
    const expedition = {
        getBattleMap: () => currentMap, getFinalMob: () => body,
        getMinSize: () => 1, getMaxSize: () => 30, getMinLevel: () => 125, getMaxLevel: () => 999
    };
    const source = fs.readFileSync(path.join(__dirname, '../../../scripts-zh-CN/event', routeCode + 'Battle.js'), 'utf8');
    const room = vm.runInNewContext(hostSource + '\n' + source + '\n({map,eim,checkBossHp,monsterKilled,retryBodySpawn,timers});',
        {routeCode, currentMap, expedition, host});
    const seen = [];
    const field = new Map();
    function put(mob) {
        const id = mob.getId();
        mob.isAlive = () => mob.hp > 0;
        mob.getHp = () => mob.hp;
        mob.getPosition = () => ({x: 0, y: 0});
        mob.getMap = () => room.map;
        field.set(id, mob);
    }
    room.map.getMonsterById = id => field.get(id) || null;
    room.map.killMonster = mob => { field.delete(mob.getId()); };
    room.map.spawnMonsterOnGroundBelow = mob => {
        seen.push([mob.getId(), mob.getMobMaxHp(), mob.hp]);
        put(mob);
    };
    put({getId: () => body, getMobMaxHp: () => 7000000000, hp: 7000000000});
    return {room, state, seen, field};
}

for (const [code, body, map, thresholds] of scenarios) {
    test(code + ' 连续变身保留开场难度上限，首帧不回血，不误跳阶段', () => {
        const {room, seen, field} = stage(code, body, map);
        for (const [i, pct] of thresholds.entries()) {
            const current = field.get(body + i);
            const threshold = 70000000 * pct;
            current.hp = threshold + 1;
            room.checkBossHp(room.eim);
            assert.equal(seen.length, i);
            current.hp = threshold;
            room.checkBossHp(room.eim);
            assert.deepEqual(seen[i], [i + 1 === thresholds.length ? body : body + i + 1, 7000000000, threshold]);
            room.checkBossHp(room.eim);
            assert.equal(seen.length, i + 1);
            assert.equal(field.size, 1);
        }
    });

    test(code + ' 替身被秒杀只恢复一次 1 HP 本体', () => {
        const {room, seen, field} = stage(code, body, map);
        field.get(body).hp = 4500000000;
        room.checkBossHp(room.eim);
        const killed = field.get(body + 1);
        killed.hp = 0;
        field.clear();
        room.monsterKilled(killed, room.eim, true);
        room.monsterKilled(killed, room.eim, true);
        assert.equal(seen.length, 2);
        assert.deepEqual(seen[1], [body, 7000000000, 1]);
    });

    test(code + ' 生成异常后解除变身锁，保留旧形态', () => {
        const {room, state, field} = stage(code, body, map);
        field.get(body).hp = 4500000000;
        room.map.spawnMonsterOnGroundBelow = () => { throw Error('spawn failed'); };
        assert.throws(() => room.checkBossHp(room.eim), /spawn failed/);
        assert.equal(state.isTransforming, 0);
        assert.equal(state.bossPhase, 0);
        assert.equal(field.get(body).hp, 4500000000);
    });

    test(code + ' 满员拒绝变身不杀旧怪、不改阶段，空位恢复后能继续', () => {
        const {room, state, field, seen} = stage(code, body, map);
        const original = field.get(body);
        original.hp = 4500000000;
        const spawn = room.map.spawnMonsterOnGroundBelow;
        room.map.spawnMonsterOnGroundBelow = () => {};
        room.checkBossHp(room.eim);
        assert.equal(state.isTransforming, 0);
        assert.equal(state.bossPhase, 0);
        assert.equal(field.get(body), original);
        assert.equal(seen.length, 0);
        room.map.spawnMonsterOnGroundBelow = spawn;
        room.checkBossHp(room.eim);
        assert.deepEqual(seen[0], [body + 1, 7000000000, 4500000000]);
    });

    test(code + ' 满员时延迟恢复本体，重复击杀回调不重排，首次成功后不重复生成', () => {
        const {room, state, field, seen} = stage(code, body, map);
        field.get(body).hp = 4500000000;
        room.checkBossHp(room.eim);
        const mob = field.get(body + 1);
        mob.hp = 0;
        field.clear();
        const spawn = room.map.spawnMonsterOnGroundBelow;
        room.map.spawnMonsterOnGroundBelow = () => {};
        room.monsterKilled(mob, room.eim, true);
        room.monsterKilled(mob, room.eim, true);
        assert.equal(state.bossPhase, 1);
        assert.equal(room.timers.filter(t => t.method === 'retryBodySpawn').length, 1);
        room.map.spawnMonsterOnGroundBelow = spawn;
        room.retryBodySpawn(room.eim);
        room.retryBodySpawn(room.eim);
        assert.equal(seen.length, 2);
        assert.deepEqual(seen[1], [body, 7000000000, 1]);
    });

    test(code + ' 容量长期不足时停止重试并释放实例', () => {
        const {room, field, seen} = stage(code, body, map);
        field.get(body).hp = 4500000000;
        room.checkBossHp(room.eim);
        const mob = field.get(body + 1);
        mob.hp = 0;
        field.clear();
        room.map.spawnMonsterOnGroundBelow = () => {};
        let closed = 0;
        room.eim.getPlayers = () => ({size: () => 0});
        room.eim.dispose = () => { closed++; };
        room.monsterKilled(mob, room.eim, true);
        for (let i = 0; i < 15; i++) room.retryBodySpawn(room.eim);
        assert.equal(room.timers.filter(t => t.method === 'retryBodySpawn').length, 10);
        assert.equal(closed, 1);
        assert.equal(seen.length, 1);
    });
}
