const assert = require("node:assert/strict");
const { readFileSync } = require("node:fs");
const { join } = require("node:path");
const test = require("node:test");
const vm = require("node:vm");

for (const scripts of ["scripts", "scripts-zh-CN"]) {
    test(scripts + " only releases Pink Bean after all 15 guardian deaths", () => {
        const props = new Map([["stage", "1"]]);
        const waiting = new Set([8820019, 8820020, 8820021, 8820022, 8820023]);
        const active = new Map();
        let lateTimers = 0;
        let body = true, releases = 0, offerings = 0, timers = 0, expired = false;
        const field = {
            getAllPlayers: () => ({isEmpty: () => false, get: () => ({})}), getEventInstance: () => eim, getId: () => 270050100,
            countMonster: () => active.size,
            getMonsterById(id) {
                if (id === 8820000) return body ? {} : null;
                return waiting.has(id) ? { getId: () => id, getMap: () => field, getPosition: () => ({}) } : null;
            },
            spawnMonsterOnGroundBelow(m) { active.set(m.id, m); },
            killMonster(id) {
                if (id === 8820000) { releases++; body = false; }
                else assert.ok(waiting.delete(id));
            },
            getReactorById: () => ({getPosition: () => ({})}),
            spawnItemDrop(_, __, item) { assert.equal(item.id, 4001193); offerings++; }
        };
        const eim = {
            getProperty: k => props.get(k) ?? null, getIntProperty: k => Number(props.get(k) || 0),
            setIntProperty: (k,v) => props.set(k, String(v)),
            setProperty(k, v) { const old = props.get(k); props.set(k,v); return old ?? null; },
            getMapInstance: () => field, getTimeLeft: () => expired ? 0 : 10000,
            isEventDisposed: () => false, isEventCleared: () => false, dropMessage: () => {},
            schedule(fn, ms) { assert.equal(fn, "startWave"); if (ms === 1000) lateTimers++; else { assert.equal(ms, 15000); timers++; } },
            getPlayers: () => ({get: () => ({})})
        };
        const host = vm.createContext({rm: {getReactor: () => ({getMap: () => field})}, Java: {type(name) {
            if (name.endsWith("GameConfig")) return {getServerBoolean: () => false};
            if (name.endsWith("LifeFactory")) return { getMonster: id => ({
                id, getId: () => id, getMap: () => field, isAlive: () => active.has(id)
            }) };
            if (name.endsWith(".Item")) return class { constructor(id) { this.id = id; } };
            throw Error(name);
        }}});
        for (const file of ["event/PinkBeanBattle.js", "reactor/2708000.js"])
            vm.runInContext(readFileSync(join(__dirname, "../../..", scripts, file), "utf8"), host);
        for (let wave = 1; wave <= 5; wave++) {
            host.hit();
            if (wave === 3) {
                waiting.delete(8820022);
                host.startWave(eim);
                assert.equal(active.size, 0);
                assert.equal(lateTimers, 1);
                assert.equal(props.has("pbWave3"), false);
                waiting.add(8820022);
            }
            host.startWave(eim);
            host.startWave(eim);
            assert.equal(active.size, wave);
            for (const [id, mob] of active) {
                host.hit();
                assert.equal(releases, 0);
                active.delete(id);
                waiting.add(id + 17);
                host.monsterKilled(mob, eim, false);
                assert.equal(offerings, 0);
                host.monsterKilled(mob, eim, true);
                host.monsterKilled(mob, eim, true);
            }
            assert.equal(timers, Math.min(4, wave));
            assert.equal(offerings, wave === 5 ? 1 : 0);
        }
        expired = true;
        host.hit();
        assert.equal(releases, 0);
        expired = false;
        host.hit();
        host.hit();
        assert.equal(releases, 1);
    });
}
