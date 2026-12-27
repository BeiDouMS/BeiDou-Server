// Node built-ins only. Run from gms-server with node --test src/test/js/jobs-legacy.test.cjs.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { test } = require('node:test');

function session(id, job, level) {
    const filename = path.resolve(__dirname, '../../../scripts-zh-CN',
        id ? 'quest/' + id + '.js' : 'BeiDouSpecial/快速转职.js');
    const s = {
        job, level, disposed: false, started: false, completed: false, progress: 0,
        full: false, refuse: false, items: new Set(), equipped: new Set(),
        awards: [], consumed: [], opened: [], warps: [], jobs: [], skills: new Map()
    };
    const api = {
        getPlayer: () => api, getChar: () => api,
        getJobId: () => s.job, getLevel: () => s.level,
        changeJobById(value) { s.jobs.push(value); s.job = value; },
        getSkillLevel: key => s.skills.get(key.id ?? key) || 0,
        changeSkillLevel: (key, value) => s.skills.set(key.id ?? key, value),
        dropMessage() {}, sendOk(text) { s.ok = text; },
        sendYesNo(text) { s.confirm = text; }, sendNext(text) { s.next = text; },
        sendSimple(text) { s.menu = text; }, dispose() { s.disposed = true; },
        openNpc(value) { assert(s.disposed); s.opened.push(value); },
        isQuestStarted(value) { assert.equal(value, id); return s.started; },
        isQuestCompleted(value) { assert.equal(value, id); return s.completed; },
        forceStartQuest() { assert(!s.started && !s.completed); s.started = true; return true; },
        forceCompleteQuest() {
            assert(s.started && !s.completed);
            assert.equal(s.jobs.length, 1);
            s.started = false;
            s.completed = true;
            return true;
        },
        getQuestProgressInt(value, mob) {
            assert.equal(value, 2642); assert.equal(mob, 6230600); return s.progress;
        },
        warp(map) { assert(s.started); s.warps.push(map); },
        haveItem: key => s.items.has(key),
        haveItemWithId: (key, worn) => s.items.has(key) || (worn && s.equipped.has(key)),
        canHold(key, amount) { assert.equal(amount, 1); return !s.full; },
        gainItem(key, amount) {
            if (amount === -1) {
                assert(s.items.delete(key)); s.consumed.push(key); return;
            }
            assert.equal(amount, 1);
            assert(!s.full && !s.items.has(key));
            if (!s.refuse) { s.items.add(key); s.awards.push(key); }
        }
    };
    const ctx = vm.createContext(id ? { qm: api } : {
        cm: api, Java: { type: name => {
            // 只模拟脚本到 Java 的调用。授予、已学和缺模板校验另由 VCoreSpecialTest 覆盖。
            const grants = {
                434: [400041006, 400041021, 400041042, 400041075],
                2218: [400021012, 400021046, 400021073, 400021095]
            };
            if (name === 'org.gms.service.VCoreCatalog') return {
                learned(actor) {
                    assert.equal(actor, api);
                    return {isEmpty: () => !(grants[s.job] || []).some(key => api.getSkillLevel(key) > 0)};
                }
            };
            if (name === 'org.gms.service.VCoreService') return {
                grantFifth(actor, expectedJob) {
                    assert.equal(actor, api);
                    assert.equal(expectedJob, s.job);
                    assert.ok(s.level >= 200);
                    const missing = grants[s.job].filter(key => api.getSkillLevel(key) === 0);
                    for (const key of missing) api.changeSkillLevel(key, 1);
                    return missing.length;
                }
            };
            assert.equal(name, 'org.gms.client.SkillFactory');
            return { getSkill: key => ({id:key, getMaxLevel: () => 25}) };
        } }
    });
    new vm.Script(fs.readFileSync(filename, 'utf8'), { filename }).runInContext(ctx);
    s.start = (mode = 1, type = 0) => ctx.start(mode, type, 0);
    s.end = (mode = 1, type = 0) => ctx.end(mode, type, 0);
    s.reply = (mode = 1, type = 0, choice = 0) => ctx.action(mode, type, choice);
    s.showMenu = () => { s.start(); s.reply(); };
    return s;
}

test('快速转职各段只调用主线 NPC，禁用职业尾号推导', () => {
    for (const [job, npc] of [
        ...[2001, 2200, 2210, 2211, 2212, 2213, 2214, 2215, 2216, 2217, 2218].map(j => [j, 1013000]),
        [430, 1056000], [431, 1056000], [432, 2020011], [433, 2081400]
    ]) {
        for (const level of [1, 200]) {
            const s = session(0, job, level);
            s.start();
            if (job === 2218 && level >= 200) {
                s.reply();
                assert.match(s.menu, /#L1013000#查看龙神转职进度/);
                s.reply(1, 4, npc);
            }
            s.reply(1, 4, job + 1);
            assert.deepEqual(s.opened, [npc]);
            assert.deepEqual(s.jobs, []);
            assert.equal(s.skills.size, 0);
        }
    }
    const s = session(0, 0, 10);
    s.showMenu();
    assert.match(s.menu, /#L430#双刀/);
    s.reply(1, 4, 430);
    s.reply(1, 4, 430);
    assert.deepEqual(s.opened, [1056000]);
    assert.deepEqual(s.jobs, []);
});

test('快速菜单不接受取消、伪造、过期职业或重放，保留普通职业等级规则', () => {
    for (const args of [[0, 4, 430], [-1, 4, 100], [1, 1, 100], [1, 4, 434], [1, 4, 2200]]) {
        const s = session(0, 0, 260);
        s.showMenu();
        s.reply(...args);
        s.reply(1, 4, 100);
        assert.deepEqual(s.opened, []);
        assert.deepEqual(s.jobs, []);
    }
    const changed = session(0, 0, 200);
    changed.showMenu();
    changed.job = 2001;
    changed.reply(1, 4, 100);
    assert.deepEqual(changed.jobs, []);
    for (const [job, next, lv] of [[0, 200, 8], [0, 400, 10], [400, 420, 30], [420, 421, 70]]) {
        for (const level of [lv - 1, lv]) {
            const s = session(0, job, level);
            s.showMenu();
            s.reply(1, 4, next);
            s.reply(1, 4, next);
            assert.deepEqual(s.jobs, level === lv ? [next] : []);
        }
    }
});

test('龙神终转 2218 在 200 级才增加五转入口，禁止按尾号变为其他职业', () => {
    const earlier = session(0, 2218, 199);
    earlier.start();
    earlier.reply(1, 4, 2219);
    assert.deepEqual(earlier.opened, [1013000]);
    assert.equal(earlier.skills.size, 0);
    const ready = session(0, 2218, 200);
    ready.showMenu();
    assert.match(ready.menu, /#L2219#.*5#k转/);
    assert.doesNotMatch(ready.menu, /#L2220#/);
    ready.reply(1, 4, 2219);
    ready.reply(1, 4, 2219);
    assert.deepEqual(ready.jobs, []);
    assert.deepEqual([...ready.skills.keys()], [400021012, 400021046, 400021073, 400021095]);
});

test('434 五转、六转选项仅派发既有技能，未学五转不能跳六转', () => {
    const v = [400041006, 400041021, 400041042, 400041075];
    for (const level of [199, 200]) {
        const s = session(0, 434, level);
        s.showMenu();
        assert.match(s.menu, /#L435#.*5#k转/);
        assert.doesNotMatch(s.menu, /#L436#/);
        s.reply(1, 4, 435);
        assert.deepEqual(s.jobs, []);
        assert.deepEqual([...s.skills.keys()], level === 200 ? v : []);
        if (level === 200) {
            assert.deepEqual([...s.skills.values()], [1,1,1,1]);
            s.skills.set(v[0], 25);
            s.showMenu();
            s.reply(1, 4, 435);
            assert.equal(s.skills.get(v[0]), 25);
        }
    }
    for (const level of [259, 260]) {
        const s = session(0, 434, level);
        s.showMenu();
        s.reply(1, 4, 436);
        assert.equal(s.skills.size, 0);
        s.skills.set(v[0], 25);
        s.showMenu();
        assert.match(s.menu, /#L436#/);
        s.reply(1, 4, 436);
        assert.deepEqual(s.jobs, []);
        assert.deepEqual([...s.skills.keys()], level === 260 ? [v[0], 4361500, 4361504] : [v[0]]);
    }
});

const stages = [
    [2363, 400, 430, 10, 1332000], [2369, 430, 431, 20, 1342000], [2374, 431, 432, 30, 1132021],
    [2623, 0, 430, 10, 1332000, 4032616], [2638, 430, 431, 20, 1342000],
    [2642, 431, 432, 30, 1132021], [1447, 432, 433, 70, 1142109, 4031059],
    [1457, 433, 434, 120, 1142110, 4031517], [1457, 411, 412, 120, 1142110, 4031518],
    [1457, 421, 422, 120, 1142110, 4031517]
];

for (const [id, from, to, level, reward, required] of stages) {
    function ready() {
        const s = session(id, from, level);
        s.started = true;
        s.progress = 99;
        if (required) s.items.add(required);
        return s;
    }
    test('旧任务 ' + id + ' / ' + from + ' → ' + to + ' 要求职业、等级、接取和当前确认', () => {
        for (const change of [{level: level - 1}, {job: 2001}, {started: false}, {completed: true}]) {
            const s = ready();
            s.end();
            assert(s.confirm);
            Object.assign(s, change);
            s.end(1, 1);
            assert.deepEqual(s.jobs, []);
            assert.deepEqual(s.awards, []);
            assert.deepEqual(s.consumed, []);
        }
        for (const args of [[0, 1], [-1, 1], [1, 4]]) {
            const s = ready();
            s.end();
            s.end(...args);
            s.end(1, 1);
            assert.deepEqual(s.jobs, []);
            assert.deepEqual(s.awards, []);
            assert(!s.completed);
        }
        const s = ready();
        s.end(1, 1);
        assert.deepEqual(s.jobs, []);
        s.end();
        s.end(1, 1);
        s.end(1, 1);
        assert(s.completed);
        assert.deepEqual(s.jobs, [to]);
        assert.deepEqual(s.awards, [reward]);
        assert.deepEqual(s.consumed, required ? [required] : []);
    });
    test('旧任务 ' + id + ' / ' + from + '→' + to + ' 背包满、拒发、已装备、缺少材料', () => {
        for (const failure of [{full: true}, {refuse: true}]) {
            const s = ready();
            s.end();
            Object.assign(s, failure);
            s.end(1, 1);
            assert(s.started && !s.completed);
            assert.deepEqual(s.jobs, []);
            assert.deepEqual(s.consumed, []);
        }
        const s = ready();
        s.full = true;
        s.equipped.add(reward);
        s.end();
        s.end(1, 1);
        assert.deepEqual(s.awards, []);
        assert.deepEqual(s.jobs, [to]);
        if (required) {
            const missing = ready();
            missing.end();
            missing.items.clear();
            missing.end(1, 1);
            assert.deepEqual(missing.jobs, []);
            assert.deepEqual(missing.awards, []);
        }
    });
}

test('双刀接任务沿用原图和任务道具，重复接取不会直接晋升', () => {
    for (const [id, job, , level] of stages) {
        const s = session(id, job, level);
        s.start();
        if (id === 1457) s.start(1, 1);
        s.start();
        assert(s.started && !s.completed);
        const map = {2623: 910350000, 2638: 910350300, 1447: 211040401}[id];
        assert.deepEqual(s.warps, map ? [map] : []);
        assert.deepEqual(s.awards, id === 2623 ? [4032616] : []);
        assert.deepEqual(s.jobs, []);
        const early = session(id, job, level - 1);
        early.start();
        assert(!early.started);
        assert.deepEqual(early.awards, []);
    }
    const full = session(2623, 0, 10);
    full.full = true;
    full.start();
    assert(!full.started);
    assert.deepEqual(full.warps, []);
    const kills = session(2642, 431, 30);
    kills.start();
    kills.progress = 98;
    kills.end();
    kills.end(1, 1);
    assert.deepEqual(kills.jobs, []);
    assert(kills.started && !kills.completed);
});

for (const [id, from, to, level] of [[22131, 2210, 2211, 30], [22132, 2213, 2214, 60], [22133, 2216, 2217, 120]]) {
    test('旧龙神任务 ' + id + ' 不允许越级、跳段、取消后提交或重复转职', () => {
        for (const change of [{level: level - 1}, {job: 2001}, {started: true}, {completed: true}]) {
            const s = session(id, from, level);
            s.start();
            Object.assign(s, change);
            s.start(1, 1);
            assert.deepEqual(s.jobs, []);
        }
        const s = session(id, from, level);
        s.start();
        s.start(0, 1);
        s.start(1, 1);
        assert.deepEqual(s.jobs, []);
        s.start();
        s.start(1, 1);
        s.start(1, 1);
        assert(s.completed);
        assert.deepEqual(s.jobs, [to]);
    });
}
