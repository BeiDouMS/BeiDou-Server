// Run with node --test xy_docs/xy083-artisan/boss-hooks.test.mjs.
// Read the site's scripts directly. Java, SQL, network and live server processes are not used.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const scripts = process.env.XY083_BOSS_SCRIPT_DIR || fileURLToPath(new URL('../../gms-server/scripts-zh-CN/', import.meta.url));
const labels = { H04: '阿卡伊勒', H11: '半半', H12: '皮埃尔', H13: '血腥女王', H14: '贝伦' };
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
    const members = new Set(), registered = new Set(), props = new Map(), objects = new Map(), monsters = new Map();
    const state = { cleared: false, disposed: false, started: false, timer: 0, joins: 0,
        schedules: 0, resets: 0, admitted: false, announced: false,
        effects: 0, victories: 0, clearCalls: 0, gates: [], summons: [], handoffs: [], missing: false, prompts: [], attempts: 0 };
    const eventName = key + 'Battle', channel = 2;
    const kind = { name: () => key, getMinLevel: () => code === 'H04' ? 140 : 125,
        getMaxLevel: () => 999, getMinSize: () => 6, getMaxSize: () => 30,
        getBattleMap: () => field, getLobbyMap: () => lobby, getFinalMob: () => bossId };
    const expedition = {
        isLeader: p => p === leader, getLeader: () => leader, contains: p => members.has(p),
        isInProgress: () => state.started, isRegistering: () => !state.started,
        getMemberList: () => list([...members]), addMember: p => { members.add(p); return 'ok'; },
    };
    function player(id) {
        return { id, location: lobby, level: 160, quest: 2, alive: true, instance: null,
            getMapId() { return this.location; }, isAlive() { return this.alive; },
            getLevel() { return this.level; }, getName: () => 'P' + id,
            getClient: () => ({ getChannel: () => channel }), dropMessage: noop,
            getAbstractPlayerInteraction: () => ({ gainItem() { assert.fail('no key transfers'); } }),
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
            if (!state.summons.length && m.getId() === bossId) {
                assert(state.admitted && state.announced && state.started);
                assert.equal(eim.getIntProperty('battleReady'), 1);
                if (state.spawnError === 'silent') return;
                if (state.spawnError === 'throw') throw Error('ground failure');
            }
            monsters.set(m.getId(), m);
            state.summons.push(m.getId());
            m.hp -= state.hitOnSpawn || 0;
            if (state.instantKill && m.getId() === bossId) kill(bossId);
        },
        killMonster(m, killer) { kill(m.getId(), killer != null); },
        getWorldServer: () => ({ dropMessage(kind, text) {
            assert.equal(kind, 6);
            assert(text.includes(labels[code]));
            state.victories++;
        } }),
    };
    function battle(id) { assert.equal(id, field); return map; }
    const eim = {
        setProperty: (k, v) => props.set(k, String(v)), setIntProperty: (k, v) => props.set(k, String(v)),
        getIntProperty: k => Number(props.get(k) ?? 0), getProperty: k => props.get(k),
        setObjectProperty: (k, v) => objects.set(k, v), getObjectProperty: k => objects.get(k),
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
        restartEventTimer(ms) {
            assert(state.timer > 0 && state.admitted && state.announced);
            this.stopEventTimer(); this.startEventTimer(ms); state.resets++;
        },
        getTimeLeft: () => state.timer,
        dispose() { state.disposed = true; state.timer = 0; objects.clear(); },
        schedule(name, ms) {
            assert.equal(name, 'checkBossHp'); assert.equal(ms, 500);
            assert(state.started && state.summons.length > 0);
            state.schedules++;
        },
        setEventRewards: noop, setExclusiveItems: noop, setEventClearStageExp: noop, setEventClearStageMeso: noop,
        dropMessage: noop, broadcastDamageRanking: noop, showClearEffect(id) { assert.equal(id, field); state.effects++; },
    };
    const em = {
        setProperty: noop, getProperty: () => '', getName: () => eventName,
        newInstance(name) { assert.equal(name, key + channel); state.name = name; return eim; },
        getInstance: name => !state.missing && name === state.name ? eim : null,
        getChannelServer: () => ({ getMapFactory: () => ({ getMap: () => ({
            getReactorById: id => gatePresent && id === 2118002 ? { forceHitReactor: s => state.gates.push(s) } : null,
        }) }) }),
        startInstance(exped) {
            assert.equal(exped, expedition);
            state.attempts++;
            assert.equal(event.setup(channel), eim);
            for (const p of members) {
                if (p.location === lobby) eim.registerPlayer(p);
                assert.equal(monsters.size, 0);
                assert.equal(state.schedules, 0);
            }
            assert.equal(registered.size, members.size);
            admit();
            return true;
        },
    };
    const Java = { type: name => {
        if (name === 'org.gms.config.GameConfig') return { getServerBoolean: () => false };
        if (name === 'org.gms.server.life.LifeFactory') return { getMonster: id => state.noTemplate ? null : mob(id) };
        if (name === 'org.gms.server.expeditions.ExpeditionType') return { [key]: kind };
        assert.fail(name);
    } };
    const event = load('event/' + eventName, { em, Java, java: { awt: { Point: class {} } } });
    event.init();

    function talk(p) {
        const cm = {
            getPlayer: () => p, dispose: noop,
            sendOk: text => state.prompts.push(text), sendSimple: text => state.prompts.push(text),
            isQuestStarted: id => id === 30027 && p.quest === 1,
            isQuestCompleted: id => id === 30027 && p.quest === 2,
            getEventInstance: () => p.instance,
            getExpedition(type) { assert.equal(type, kind); return members.size ? expedition : null; },
            getEventManager(name) { assert.equal(name, eventName); return em; },
            haveItem() { assert.fail('a lost key does not revoke the quest'); },
            createExpedition(type) { assert.equal(type, kind); members.add(p); return 0; },
        };
        const dialog = load('npc/' + npc, { cm, Java });
        dialog.start();
        return dialog;
    }
    function admit() {
        state.admitted = true;
        state.announced = true;
        state.started = true;
        event.afterSetup(eim);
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
        if (playerKill) {
            const valid = id === bossId && !before && !state.disposed && state.timer > 0 && state.started
                && eim.getIntProperty('isTransforming') === 0;
            assert.equal(event.monsterValue(eim, id), valid ? 1 : 0);
        }
        event.monsterKilled(target, eim, playerKill);
        if (playerKill && id === bossId && !before && state.cleared) {
            state.handoffs.push([...registered].filter(p => p.instance === eim && p.location === field).map(p => p.id));
        }
        if (wasLast) event.allMonstersDead(eim, playerKill);
    }
    return { state, member, leader, members, party, registered, monsters, event, eim, player, talk, start, kill, admit };
}

for (const spec of cases) {
    const [code, , npc, npcId, lobby, field, bossId, chest, thresholds] = spec;
    test(code + ' no encounter until whole roster enters and the opening is committed', () => {
        const x = run(spec);
        assert.equal(x.event.setup(2), x.eim);
        const held = x.eim.getObjectProperty('openingBoss');
        assert.equal(held.getId(), bossId);
        for (const p of x.party) {
            x.eim.registerPlayer(p);
            assert.equal(x.monsters.size, 0);
            assert.equal(x.state.schedules, 0);
            assert.equal(x.event.monsterValue(x.eim, bossId), 0);
        }
        x.kill(bossId); // unsolicited stale callback in the admission window
        assert.equal(x.state.clearCalls, 0);
        assert.deepEqual(x.state.summons, []);
        x.state.timer -= 12345;
        x.admit();
        assert.equal(x.monsters.get(bossId), held);
        assert.equal(x.eim.getObjectProperty('openingBoss'), null);
        assert.equal(x.state.timer, 120 * 60000);
        x.event.afterSetup(x.eim); // an accidental second signal cannot create a duplicate
        assert.equal(x.state.resets, 1);
        assert.equal(x.state.schedules, thresholds ? 1 : 0);
        assert.deepEqual(x.state.summons, [bossId]);
        x.kill(bossId);
        assert.deepEqual(x.state.handoffs, [[1, 2, 3, 4, 5, 6]]);
    });

    test(code + ' instance owns the staged mob, stale start cannot leak across instances', () => {
        const x = run(spec), y = run(spec);
        x.event.setup(2);
        y.event.setup(2);
        const first = x.eim.getObjectProperty('openingBoss'), second = y.eim.getObjectProperty('openingBoss');
        assert.notEqual(first, second);
        x.eim.dispose();
        x.event.afterSetup(x.eim);
        assert.equal(x.state.resets, 0);
        assert.deepEqual(x.state.summons, []);
        assert.equal(y.eim.getObjectProperty('openingBoss'), second);
        for (const p of y.party) y.eim.registerPlayer(p);
        y.state.admitted = y.state.announced = y.state.started = true;
        x.event.afterSetup(y.eim); // same event script, another instance
        assert.equal(y.monsters.get(bossId), second);
        assert.equal(x.monsters.size, 0);
    });

    test(code + ' missing template fails before admission, spawn failures release all players', () => {
        const x = run(spec);
        x.state.noTemplate = true;
        assert.throws(() => x.event.setup(2), /Missing opening boss/);
        assert.equal(x.state.timer, 0);
        assert.equal(x.state.joins, 0);
        for (const reason of ['silent', 'throw']) {
            const y = run(spec);
            y.event.setup(2);
            for (const p of y.party) y.eim.registerPlayer(p);
            y.state.spawnError = reason;
            assert.throws(y.admit, /Boss spawn failed|ground failure/);
            assert(y.state.disposed);
            assert.equal(y.state.timer, 0);
            assert.equal(y.state.schedules, 0);
            assert.equal(y.registered.size, 0);
            assert.equal(y.state.clearCalls, 0);
            assert(y.party.every(p => p.instance === null && p.location !== field));
        }
    });

    test(code + ' immediate first hit can clear without reopening the gate', () => {
        const x = run(spec);
        x.event.setup(2);
        for (const p of x.party) x.eim.registerPlayer(p);
        x.state.instantKill = true;
        x.admit();
        assert.deepEqual(x.state.handoffs, [[1, 2, 3, 4, 5, 6]]);
        assert.equal(x.state.victories, 1);
        assert.equal(x.state.schedules, 0);
        assert.equal(x.state.timer, 300000);
        assert.deepEqual(x.state.gates, [0]);
    });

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
            const index = (lobby - 105200500) / 100;
            const story = 30009 + index;
            const front = load('portal/roota' + ['first', 'second', 'third', 'forth'][index] + 'Door');
            const noQuest = { ...pi, isQuestCompleted: () => false };
            assert.equal(front.enter(noQuest), false);
            assert.equal(front.enter({ ...noQuest, isQuestActive: id => id === story + 1 }), false);
            assert.equal(front.enter({ ...noQuest, isQuestStarted: id => id === 30027 }), true);
            assert.equal(front.enter(pi), true);
            assert.equal(front.enter({ ...noQuest, isQuestActive: id => id === story }), true);
            assert.equal(warp, lobby);
            portal.enter({ ...pi, isQuestActive: id => id === story });
            assert.equal(target, undefined);
            assert.equal(warp, field - 1);
        }
        portal.enter(pi);
        assert.deepEqual(target, [npcId, npc]);
        const x = run(spec);
        x.talk(x.leader).action(0, 0, 1);
        assert.match(x.state.prompts[0], /6 至 30 人/);
        assert(x.state.prompts[0].includes(code === 'H04' ? '140' : '125'));
        assert.equal(x.members.size, 0);
        if (code !== 'H04') {
            x.leader.quest = 0;
            x.talk(x.leader).action(1, 0, 1);
            assert.equal(x.members.size, 0);
            x.leader.quest = 1;
        }
        x.start();
        assert.deepEqual(x.state.gates, [1]);
    });

    test(code + ' wrong map, dead, underlevel or no quest before registration', () => {
        for (const invalid of ['map', 'alive', 'level', 'quest']) {
            if (code === 'H04' && invalid === 'quest') continue;
            const x = run(spec);
            if (invalid === 'map') x.leader.location = field;
            if (invalid === 'alive') x.leader.alive = false;
            if (invalid === 'level') x.leader.level = code === 'H04' ? 139 : 124;
            if (invalid === 'quest') x.leader.quest = 0;
            x.talk(x.leader).action(1, 0, 1);
            assert.equal(x.members.size, 0, invalid);
            assert.equal(x.state.attempts, 0, invalid);
        }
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
        assert.equal(x.state.clearCalls, 0);
        assert.equal(x.state.victories, 0);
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

    if (thresholds) {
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

    test(code + ' reentry across the active, absent and expired instance states', () => {
        const x = run(spec);
        x.start();
        x.talk(x.player(200));
        assert.equal(x.state.joins, 6);
        for (const p of [x.member, x.leader]) {
            x.event.playerDisconnected(x.eim, p);
            p.location = lobby;
            x.talk(p);
            assert.equal(p.instance, x.eim);
        }
        assert.equal(x.state.attempts, 1);
        x.event.changedMap(x.eim, x.member, lobby);
        x.member.location = lobby;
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

    test(code + ' no lobby reactor does not break the clear timer', () => {
        const x = run(spec, false);
        x.start();
        x.kill(bossId);
        assert.deepEqual(x.state.gates, []);
        assert.equal(x.state.timer, 300000);
        assert.equal(x.state.handoffs.length, 1);
    });
}

test('battle metadata and daily entries cover all five script names', () => {
    const dir = new URL('../../gms-server/src/main/java/org/gms/server/expeditions/', import.meta.url);
    const types = readFileSync(new URL('ExpeditionType.java', dir), 'utf8');
    const limits = readFileSync(new URL('ExpeditionBossLog.java', dir), 'utf8');
    for (const [code, name, , , lobby, field, mob] of cases) {
        assert(types.includes(name + '(' + [code === 'H04' ? 140 : 125, lobby, field, mob].join(', ') + ')'));
        assert(limits.includes(name + '(0, 1, false)'));
    }
});

test('HighVersionBoss direct entry and selection require GM permission', () => {
    let gm = false;
    const prompts = [], warps = [], spawns = [];
    const player = { isGM: () => gm, getPosition: () => ({ x: 5, y: -7 }),
        getMap: () => ({ spawnMonsterOnGroundBelow(...args) { spawns.push(args); } }) };
    const cm = { getPlayer: () => player, dispose: noop, sendSimple: t => prompts.push(t),
        sendOk: t => assert(!t.includes('操作失败')), warp: (...args) => warps.push(args) };
    const ctx = load('npc/HighVersionBoss', { cm, Java: { type: () => ({}) } });
    const warp = ctx.BOSS.findIndex(b => b.map === 410007024);
    const spawn = ctx.BOSS.findIndex(b => !b.map);
    assert(warp >= 0 && spawn >= 0);
    ctx.start();
    ctx.showList();
    ctx.action(1, 0, warp);
    assert.equal(prompts.length, 0);
    gm = true;
    ctx.start();
    assert.equal(prompts.length, 1);
    gm = false;
    ctx.action(1, 0, spawn);
    ctx.action(1, 0, warp);
    assert.deepEqual([spawns, warps], [[], []]);
    gm = true;
    ctx.start();
    ctx.action(1, 0, spawn);
    ctx.action(1, 0, spawn);
    ctx.start();
    ctx.action(1, 0, warp);
    ctx.action(1, 0, warp);
    assert.deepEqual(spawns, [[ctx.BOSS[spawn].id, 155, -7]]);
    assert.deepEqual(warps, [[410007024, 'sp']]);
});

test('court guides and gatekeepers explain permanent access without granting an item', () => {
    for (const id of [1064002, 1064004, 1064005, 1064006, 1064007, 1064008, 1064016]) {
        let guide;
        const cm = { sendOk: text => { guide = text; }, dispose: noop };
        load('npc/' + id, { cm }).start();
        assert.match(guide, /125.*30013.*30027.*遗失/);
        assert.doesNotMatch(guide, /暂未开放/);
    }
});

test('Akayrum story instance is separate from the expedition', () => {
    const portal = load('portal/check_Portal6');
    let selected;
    portal.enter({ isQuestActive: id => id === 31178, openNpc: (...args) => { selected = args; } });
    assert.deepEqual(selected, [2144000, 'AkayrumFS']);
    const ctx = load('npc/AkayrumFS');
    assert.equal(ctx.EventName, 'AkayrumFSB');
    assert.notEqual(ctx.EventName, 'AKAYRUMBattle');
});

test('quest 30008 uses the S9 quest API and never restarts an active or completed 30029', () => {
    for (const status of [0, 1, 2]) {
        const calls = [];
        const qm = {
            getQuestStatus: id => { assert.equal(id, 30029); return status; },
            forceStartQuest: (...args) => calls.push(args), dispose: noop,
            sendNext: noop, sendNextPrev: noop, sendAcceptDecline: noop, sendOk: noop,
        };
        const dialogue = load('quest/30008', { qm });
        for (let i = 0; i <= 10; i++) dialogue.start(1, 0, 0);
        assert.deepEqual(calls, status === 0 ? [[], [30029]] : [[]]);
    }
});
