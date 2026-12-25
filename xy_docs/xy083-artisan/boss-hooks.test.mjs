// Run with node --test xy_docs/xy083-artisan/boss-hooks.test.mjs.
// Read the site's scripts directly. Java, SQL, network and live server processes are not used.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const scripts = process.env.XY083_BOSS_SCRIPT_DIR || fileURLToPath(new URL('../../gms-server/scripts-zh-CN/', import.meta.url));
const patched = process.env.XY083_BOSS_EXPECT_FIXES === '1';
const cases = [
    // code, expedition, NPC name, NPC ID, staging area, battle map, boss ID, chest, HP percentages at changes
    ['H04', 'AKAYRUM', 'akayrumbattle', 1104209, 272030300, 272030400, 8860000],
    ['H11', 'VONBON', 'bbbattle', 1064005, 105200500, 105200111, 8910100],
    ['H12', 'PIERRE', 'paebattle', 1064006, 105200600, 105200211, 8900100, 8900103, [80, 50, 10]],
    ['H13', 'CQ', 'nwbattle', 1064007, 105200700, 105200311, 8920100, 8920106, [80, 65, 45, 10]],
    ['H14', 'VELLUM', 'blbattle', 1064008, 105200800, 105200411, 8930100],
];
const noop = () => {};
const list = values => ({ size: () => values.length, get: i => values[i] });
function load(relativePath, globals = {}) {
    const filename = join(scripts, relativePath + '.js');
    const ctx = vm.createContext(globals);
    vm.runInContext(readFileSync(filename, 'utf8'), ctx, { filename, timeout: 2000 });
    return ctx;
}

// Keep this double narrow. Any newly used Java method must be checked against its implementation.
function run([code, key, npc, npcId, lobby, field, bossId], gatePresent = true) {
    const members = new Set(), registered = new Set(), props = new Map(), monsters = new Map();
    const state = { cleared: false, disposed: false, started: false, timer: 0, joins: 0,
        effects: 0, victories: 0, clearCalls: 0, gates: [], summons: [], handoffs: [], missing: false };
    const eventName = key + 'Battle', channel = 2;
    const kind = { name: () => key, getMinLevel: () => code === 'H04' ? 140 : 125,
        getMaxLevel: () => 999, getMinSize: () => 6 };
    const expedition = {
        isLeader: p => p === leader, getLeader: () => leader, contains: p => members.has(p),
        isInProgress: () => state.started, isRegistering: () => !state.started,
        getMemberList: () => list([...members]), addMember: p => { members.add(p); return 'ok'; },
    };
    function player(id) {
        return { id, location: lobby, level: 160, key: true, instance: null,
            getLevel() { return this.level; }, getName: () => 'P' + id,
            getClient: () => ({ getChannel: () => channel }), dropMessage: noop,
            getAbstractPlayerInteraction: () => ({ gainItem(item, amount) {
                assert.equal(item, 4033611);
                assert(amount === 0);
            } }),
            changeMap(dst) { this.location = typeof dst === 'number' ? dst : dst.getId(); },
        };
    }
    const party = [1, 2, 3, 4, 5, 6].map(player), [leader, member] = party;
    function mob(id) {
        return { hp: 100, getId: () => id, getMap: () => map, isAlive() { return this.hp > 0; },
            getHp() { return this.hp; }, getMobMaxHp: () => 100, addHp(delta) { this.hp += delta; },
            applyAndGetHpDamage(delta, stayAlive) {
                assert.equal(stayAlive, true);
                if (this.hp <= 0) return null;
                const applied = Math.min(this.hp - 1, delta);
                this.hp -= applied;
                return applied;
            },
            getPosition: () => ({ x: 20, y: 30 }), hasBossHPBar: () => true, broadcastMobHpBar: noop };
    }
    const map = {
        getId: () => field, getPortal: () => 0, resetPQ: noop, killAllMonsters: () => monsters.clear(),
        getMonsterById: id => monsters.get(id),
        getEventInstance: () => eim,
        spawnMonsterOnGroundBelow(m) {
            monsters.set(m.getId(), m);
            state.summons.push(m.getId());
            m.hp -= state.hitOnSpawn || 0;
        },
        killMonster(m, killer) { kill(m.getId(), killer != null); },
        broadcastZakumVictory() { state.victories++; },
    };
    function battle(id) { assert.equal(id, field); return map; }
    const eim = {
        setProperty: (k, v) => props.set(k, String(v)), setIntProperty: (k, v) => props.set(k, String(v)),
        getIntProperty: k => Number(props.get(k) ?? 0), getProperty: k => props.get(k),
        getInstanceMap: battle, getMapInstance: battle, getPlayers: () => list([...registered]),
        registerPlayer(p) {
            if (registered.has(p) || state.disposed) return;
            registered.add(p); p.instance = this; state.joins++;
            event.playerEntry(this, p);
        },
        unregisterPlayer(p) { event.playerUnregistered(this, p); registered.delete(p); p.instance = null; },
        isExpeditionTeamLackingNow: () => registered.size <= 1,
        isEventCleared: () => state.cleared, isEventDisposed: () => state.disposed,
        setEventCleared() { state.clearCalls++; state.cleared = true; },
        startEventTimer(ms) { state.timer = ms; }, stopEventTimer() { state.timer = 0; },
        getTimeLeft: () => state.timer, dispose() { state.disposed = true; },
        schedule(name, ms) { assert.equal(name, 'checkBossHp'); assert.equal(ms, 500); },
        setEventRewards: noop, setExclusiveItems: noop, setEventClearStageExp: noop, setEventClearStageMeso: noop,
        dropMessage: noop, broadcastDamageRanking: noop, showClearEffect(id) { assert.equal(id, field); state.effects++; },
    };
    const em = {
        setProperty: noop, getProperty: () => '', completeQuest: noop,
        newInstance(name) { assert.equal(name, key + channel); state.name = name; return eim; },
        getInstance: name => !state.missing && name === state.name ? eim : null,
        getChannelServer: () => ({ getMapFactory: () => ({ getMap: () => ({
            getReactorById: id => gatePresent && id === 2118002 ? { forceHitReactor: s => state.gates.push(s) } : null,
        }) }) }),
        startInstance(exped) {
            assert.equal(exped, expedition);
            assert.equal(event.setup(channel), eim);
            state.started = true;
            for (const p of members) if (p.location === lobby) eim.registerPlayer(p);
            event.afterSetup(eim);
            return true;
        },
    };
    const Java = { type: name => {
        if (name === 'org.gms.config.GameConfig') return { getServerBoolean: () => false };
        if (name === 'org.gms.server.life.LifeFactory') return { getMonster: mob };
        if (name === 'org.gms.server.expeditions.ExpeditionType') return { [key]: kind };
        assert.fail(name);
    } };
    const event = load('event/' + eventName, { em, Java, java: { awt: { Point: class {} } } });
    event.init();

    function talk(p) {
        const cm = {
            getPlayer: () => p, sendOk: noop, sendSimple: noop, dispose: noop,
            getEventInstance: () => p.instance,
            getExpedition(type) { assert.equal(type, kind); return members.size ? expedition : null; },
            getEventManager(name) { assert.equal(name, eventName); return em; },
            haveItem(id) { assert.equal(id, 4033611); return p.key; },
            createExpedition(type) { assert.equal(type, kind); members.add(p); return 0; },
        };
        const dialog = load('npc/' + npc, { cm, Java });
        dialog.start();
        return dialog;
    }
    function start() {
        talk(leader).action(1, 0, 1);
        for (const p of party.slice(1)) talk(p);
        const startDialog = talk(leader);
        startDialog.action(1, 0, 2);
        startDialog.action(1, 0, 0);
        assert.equal(state.joins, 6);
        assert(party.every(p => p.instance === eim && p.location === field));
        assert.deepEqual(state.summons, [bossId]);
        assert.equal(state.timer, 120 * 60000);
    }
    // Observe an eligible *script* transition. This is not the Java participation or grant test.
    function kill(id, playerKill = true) {
        const target = monsters.get(id) || mob(id);
        monsters.delete(id);
        target.hp = -1; // Monster.disposeMapObject
        const wasLast = monsters.size === 0; // EIM decides this before calling the script.
        const before = state.cleared;
        event.monsterKilled(target, eim, playerKill);
        if (playerKill && id === bossId && !before && state.cleared) {
            state.handoffs.push([...registered].filter(p => p.instance === eim && p.location === field).map(p => p.id));
        }
        if (wasLast) event.allMonstersDead(eim, playerKill);
    }
    return { state, member, leader, members, party, registered, monsters, event, eim, player, talk, start, kill };
}

for (const spec of cases) {
    const [code, , npc, npcId, lobby, field, bossId, chest, thresholds] = spec;
    test(code + ' portal, creation, cancel and first entry', () => {
        const portal = load(code === 'H04' ? 'portal/in_cygnusAK' : 'portal/rootaNext');
        let target, warp;
        const pi = { getPlayer: () => ({ getMapId: () => lobby }), isQuestActive: () => false,
            isQuestStarted: () => false, isQuestCompleted: id => id === 30027,
            openNpc(id, script) { target = [id, script]; }, playerMessage: noop, playPortalSound: noop,
            warp(id) { warp = id; } };
        if (code !== 'H04') {
            portal.enter({ ...pi, isQuestCompleted: () => false });
            assert.equal(target, undefined);
            portal.enter({ ...pi, isQuestActive: id => id === 30009 });
            assert.equal(target, undefined);
            assert.equal(warp, field - 1);
        }
        portal.enter(pi);
        assert.deepEqual(target, [npcId, npc]);
        const x = run(spec);
        x.talk(x.leader).action(0, 0, 1);
        assert.equal(x.members.size, 0);
        if (code !== 'H04') {
            x.leader.key = false;
            x.talk(x.leader).action(1, 0, 1);
            assert.equal(x.members.size, 0);
            x.leader.key = true;
        }
        x.start();
        assert.deepEqual(x.state.gates, [1]);
    });

    test(code + ' true clear, remaining participants, duplicate and chest', () => {
        const x = run(spec);
        x.start();
        x.kill(bossId + 99);
        assert.equal(x.state.cleared, false);
        x.event.changedMap(x.eim, x.party[2], lobby);
        x.event.playerDisconnected(x.eim, x.party[3]);
        x.event.playerRevive(x.eim, x.party[4]);
        assert.equal(x.registered.size, 3);
        x.kill(bossId);
        assert.deepEqual(x.state.handoffs, [[1, 2, 6]]);
        assert.equal(x.eim.getIntProperty('canJoin'), 0);
        assert.equal(x.state.timer, 300000);
        if (chest) {
            assert.deepEqual(x.state.summons, [bossId, chest]);
            x.kill(chest);
        }
        x.kill(bossId);
        assert.equal(x.state.effects, 1);
        assert.equal(x.state.victories, 1);
        assert.equal(x.state.clearCalls, 1);
        assert.deepEqual(x.state.gates, [1, 0]);
        assert.equal(x.state.summons.length, chest ? 2 : 1);
        assert.equal(x.state.handoffs.length, 1);
        x.event.scheduledTimeout(x.eim);
        assert.equal(x.registered.size, 0);
        assert.equal(x.state.disposed, true);
    });

    test(code + ' no killer and timeout never authorize handoff', () => {
        const x = run(spec);
        x.start();
        x.kill(bossId, false);
        assert.deepEqual(x.state.handoffs, []);
        const y = run(spec);
        y.start();
        y.event.scheduledTimeout(y.eim);
        assert.equal(y.state.disposed, true);
        assert.equal(y.state.cleared, false);
        assert.equal(y.registered.size, 0);
    });

    if (thresholds) test(code + ' transformation removals, final body and chest', () => {
        const x = run(spec);
        x.start();
        let id = bossId;
        for (const [i, hp] of thresholds.entries()) {
            x.monsters.get(id).hp = hp;
            x.event.checkBossHp(x.eim);
            id = i === thresholds.length - 1 ? bossId : bossId + i + 1;
            assert.equal(x.monsters.get(id).hp, hp);
            assert.equal(x.state.cleared, false);
            assert.equal(x.eim.getIntProperty('isTransforming'), 0);
        }
        x.kill(bossId);
        assert.equal(x.state.handoffs.length, 1);
        assert.equal(x.state.summons.at(-1), chest);
        x.kill(chest);
        assert.equal(x.state.clearCalls, 1);
    });

    if (patched && thresholds) {
        function atPhase(phase) {
            const x = run(spec);
            x.start();
            for (let index = 0; index < phase; index++) {
                x.monsters.get(bossId + index).hp = thresholds[index];
                x.event.checkBossHp(x.eim);
                assert.equal(x.state.cleared, false);
                assert.deepEqual([...x.monsters.keys()], [bossId + index + 1]);
            }
            return x;
        }

        for (let phase = 1; phase < thresholds.length; phase++) {
            const form = bossId + phase;
            test(code + ' lethal hit on form ' + form + ' restores one 1 HP body, then one chest', () => {
                const x = atPhase(phase);
                // A second hit might arrive after spawn but before HP inheritance.
                x.state.hitOnSpawn = 5;
                x.kill(form);
                x.state.hitOnSpawn = 0;
                assert.equal(x.eim.getIntProperty('bossPhase'), thresholds.length);
                assert.equal(x.eim.getIntProperty('isTransforming'), 0);
                assert.equal(x.monsters.get(bossId).hp, 1);
                assert.equal(x.monsters.get(bossId).getMobMaxHp(), 100);
                assert.deepEqual([...x.monsters.keys()], [bossId]);
                x.event.checkBossHp(x.eim);
                x.kill(form); // stale callback
                assert.equal(x.state.summons.length, phase + 2);
                assert.equal(x.state.clearCalls, 0);
                assert.deepEqual(x.state.handoffs, []);
                x.kill(bossId);
                assert.deepEqual(x.state.handoffs, [[1, 2, 3, 4, 5, 6]]);
                assert.deepEqual([...x.monsters.keys()], [chest]);
                x.kill(chest);
                x.kill(form);
                assert.equal(x.state.clearCalls, 1);
                assert.equal(x.state.summons.length, phase + 3);
                assert.equal(x.state.timer, 300000);
            });
        }

        test(code + ' no restored body after scripted removal, wrong phase, timeout or disposal', () => {
            for (const reason of ['removal', 'phase', 'transform', 'expired', 'disposed', 'foreign']) {
                const x = atPhase(1);
                if (reason === 'phase') x.eim.setIntProperty('bossPhase', 2);
                if (reason === 'transform') x.eim.setIntProperty('isTransforming', 1);
                if (reason === 'expired') x.state.timer = 0;
                if (reason === 'disposed') x.event.scheduledTimeout(x.eim);
                if (reason === 'foreign') x.monsters.get(bossId + 1).getMap().getEventInstance = () => ({});
                x.kill(bossId + 1, reason !== 'removal');
                assert.deepEqual(x.state.summons, [bossId, bossId + 1], reason);
                assert.equal(x.state.clearCalls, 0, reason);
                assert.deepEqual(x.state.handoffs, [], reason);
            }
            for (const noKiller of [true, false]) {
                const x = atPhase(0);
                if (!noKiller) x.state.timer = 0;
                x.kill(bossId, !noKiller);
                assert.equal(x.state.clearCalls, 0);
                assert.deepEqual(x.state.summons, [bossId]);
            }
        });
    }

    test(code + ' reentry across the active, absent and expired instance states', t => {
        const x = run(spec);
        x.start();
        x.talk(x.player(200));
        assert.equal(x.state.joins, 6);
        for (const p of [x.member, x.leader]) {
            x.event.playerDisconnected(x.eim, p);
            p.location = lobby;
            if (!patched && p === x.leader) {
                x.talk(p);
                t.diagnostic('Original leader reentry: ' + (p.instance ? 'entered' : 'refused'));
                continue;
            }
            if (!patched && code === 'H13' && p === x.member && !x.state.disposed) {
                // The old dialogue uses the display name instead of the CQ prefix.
                try { x.talk(p); } catch (err) {
                    assert.match(err.message, /getIntProperty/);
                    t.diagnostic('Original CQ reentry used a missing instance');
                    continue;
                }
            } else x.talk(p);
            assert.equal(p.instance, x.eim);
        }
        if (!patched) return;
        x.event.changedMap(x.eim, x.member, lobby);
        x.state.missing = true;
        x.talk(x.member);
        assert.equal(x.member.instance, null);
        x.state.missing = false;
        x.state.timer = 0;
        x.talk(x.member);
        assert.equal(x.member.instance, null);
        x.state.timer = 60000;
        x.member.instance = 'other expedition';
        x.talk(x.member);
        assert.equal(x.member.instance, 'other expedition');
        x.member.instance = null;
        x.kill(bossId);
        x.talk(x.member);
        assert.equal(x.member.instance, null);
    });

    if (patched) test(code + ' no lobby reactor does not break the clear timer', () => {
        const x = run(spec, false);
        x.start();
        x.kill(bossId);
        assert.deepEqual(x.state.gates, []);
        assert.equal(x.state.timer, 300000);
        assert.equal(x.state.handoffs.length, 1);
    });
}
