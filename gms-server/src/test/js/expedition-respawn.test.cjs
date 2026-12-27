'use strict';

const {test} = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const vm = require('node:vm');

const routes = {
    PIERREBattle: [105200211, 105200000], VONBONBattle: [105200111, 105200000],
    VELLUMBattle: [105200411, 105200000], CQBattle: [105200311, 105200000],
    AKAYRUMBattle: [272030400, 272030300], CygnusBattle: [271040100, 271040000],
    ZakumBattle: [280030000, 211042400], HorntailBattle: [240060000, 240050600],
    ShowaBattle: [801040100, 801040004], ScargaBattle: [551030200, 551030100],
    CWKPQ: [610030100, 610030020], BalrogBattle: [105100300, 105100100],
    BalrogBattle_Easy: [105100400, 105100100],
};
const localizedOnly = new Set(['PIERREBattle', 'VONBONBattle', 'VELLUMBattle', 'CQBattle',
    'AKAYRUMBattle', 'CygnusBattle']);

function load(locale, event, field) {
    const file = path.resolve(__dirname, '../../..', locale, 'event', event + '.js');
    const host = {
        'org.gms.server.expeditions.ExpeditionType': {[event.replace(/Battle$/, '')]: {
            getMinSize: () => 1, getMaxSize: () => 6, getMinLevel: () => 125, getMaxLevel: () => 999,
            getBattleMap: () => field, getFinalMob: () => 100
        }},
        'org.gms.config.GameConfig': {getServerBoolean: () => false},
        'org.gms.server.life.LifeFactory': {},
        'org.gms.util.PacketCreator': {removeClock: () => 'remove-clock'}
    };
    const context = vm.createContext({Java: {type(name) {assert.ok(host[name], name); return host[name];}}});
    new vm.Script(fs.readFileSync(file, 'utf8'), {filename: file}).runInContext(context);
    return context;
}

function scenario() {
    const calls = [], members = new Set();
    const eim = {
        isEventTeamLackingNow: () => members.size === 1,
        isExpeditionTeamLackingNow: () => members.size === 1,
        unregisterPlayer(player) {
            assert.ok(members.delete(player));
            calls.push([player.id, 'leave']);
            player.instance = null;
        },
        dropMessage() {},
        getPlayers() {return {size: () => members.size, get: i => Array.from(members)[i]};},
        dispose() {assert.equal(members.size, 0); calls.push(['end']);}
    };
    function add(id) {
        const p = {
            id, instance: eim, getName: () => 'p' + id,
            getEventInstance() {return this.instance;},
            sendPacket(op) {calls.push([id, op]);},
            respawn(map) {assert.equal(this.instance, null); calls.push([id, 'respawn', map]);}
        };
        members.add(p);
        return p;
    }
    return {eim, calls, members, add};
}

for (const [event, [field, exit]] of Object.entries(routes)) {
    for (const locale of localizedOnly.has(event) ? ['scripts-zh-CN'] : ['scripts-zh-CN', 'scripts']) {
        const script = load(locale, event, field);
        const name = locale + '/' + event;
        test(name + ' 双人死亡回城只清本人时钟，最后一人结束，旧回调不重复复活', () => {
            const {eim, calls, members, add} = scenario();
            const a = add(1), b = add(2);
            // Only a Boolean false prevents ChangeMapHandler from applying the map's returnMap again.
            assert.equal(script.playerRevive(eim, b), false);
            assert.deepEqual(calls, [[2, 'leave'], [2, 'remove-clock'], [2, 'respawn', exit]]);
            assert.ok(members.has(a));
            assert.equal(script.playerRevive(eim, b), false);
            assert.equal(calls.length, 3);
            assert.equal(script.playerRevive(eim, a), false);
            assert.deepEqual(calls.slice(3), [[1, 'leave'], ['end'], [1, 'remove-clock'], [1, 'respawn', exit]]);
        });
        test(name + ' 旧实例回调不能抢占新实例', () => {
            const {eim, calls, add} = scenario();
            const a = add(1);
            a.instance = {};
            assert.equal(script.playerRevive(eim, a), false);
            assert.deepEqual(calls, []);
        });
        test(name + ' 普通换图和断线不代替玩家复活', () => {
            const {eim, calls, add} = scenario();
            const a = add(1), b = add(2);
            script.changedMap(eim, b, field);
            assert.deepEqual(calls, []);
            script.changedMap(eim, b, exit);
            script.playerDisconnected(eim, a);
            assert.deepEqual(calls, [[2,'leave'], [1,'leave'], ['end']]);
        });
    }
}
