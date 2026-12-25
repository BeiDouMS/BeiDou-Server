// Node built-ins only. Run from gms-server with node --test src/test/js/jobs-npc.test.cjs.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { test } = require('node:test');

const scripts = new Map([1013000, 1056000, 2020011, 2081400].map(id => {
    const filename = path.resolve(__dirname, '../../../scripts-zh-CN/npc', id + '.js');
    return [id, new vm.Script(fs.readFileSync(filename, 'utf8'), { filename })];
}));

function dialog(npc, job, level) {
    const s = {
        job, level, full: false, refuseItem: false, disposed: 0,
        messages: [], jobs: [], items: new Set(), equipped: new Set(), awards: [],
        quests: new Set(), completed: new Set(), learned: [], partyItems: new Set()
    };
    // Intentionally expose only real numeric S9 APIs. getJob() would be a Job object.
    const cm = {
        getPlayer: () => cm,
        getJobId: () => s.job,
        getLevel: () => s.level,
        changeJobById: id => { s.jobs.push(id); s.job = id; },
        sendYesNo: text => s.messages.push(['confirm', text]),
        sendSimple: text => s.messages.push(['menu', text]),
        sendOk: text => s.messages.push(['ok', text]),
        sendNext: text => s.messages.push(['next', text]),
        sendNextPrev: text => s.messages.push(['prev', text]),
        dispose: () => s.disposed++,
        haveItem: id => s.items.has(id),
        haveItemWithId: (id, worn) => s.items.has(id) || (worn && s.equipped.has(id)),
        canHold: (id, amount) => amount === 1 && !s.full,
        gainItem(id, amount) {
            if (amount === -1) {
                assert(s.items.delete(id));
                return;
            }
            assert.equal(amount, 1);
            assert(!s.full);
            if (!s.refuseItem) {
                s.items.add(id);
                s.awards.push(id);
            }
        },
        getRemainingSp: () => 0,
        getSkillLevel: () => 0,
        teachSkill: id => s.learned.push(id),
        gotPartyQuestItem: id => s.partyItems.has(id),
        setPartyQuestItemObtained: id => s.partyItems.add(id),
        removePartyQuestItem: id => s.partyItems.delete(id),
        isQuestStarted: id => s.quests.has(id),
        isQuestCompleted: id => s.completed.has(id),
        startQuest: id => s.quests.add(id),
        completeQuest: id => s.completed.add(id)
    };
    const ctx = vm.createContext({ cm, Java: { type: () => ({ getServerBoolean: () => false }) } });
    scripts.get(npc).runInContext(ctx);
    s.start = () => ctx.start();
    s.reply = (mode = 1, type = 1, selection = -1) => ctx.action(mode, type, selection);
    s.last = () => s.messages.at(-1);
    s.askAdvance = () => {
        s.start();
        if (npc === 2020011 && s.job === 432 && s.level >= 70) {
            assert.equal(s.last()[0], 'menu');
            s.reply(1, 4, 0);
        }
    };
    return s;
}

const stages = [
    [1013000, 2001, 2200, 10, 1372005], [1013000, 2200, 2210, 20],
    [1013000, 2210, 2211, 30], [1013000, 2211, 2212, 40],
    [1013000, 2212, 2213, 50], [1013000, 2213, 2214, 60],
    [1013000, 2214, 2215, 80], [1013000, 2215, 2216, 100],
    [1013000, 2216, 2217, 120], [1013000, 2217, 2218, 160],
    [1056000, 0, 430, 10, 1332000], [1056000, 430, 431, 20, 1342000],
    [1056000, 431, 432, 30, 1132021], [2020011, 432, 433, 70],
    [2081400, 433, 434, 120]
];

for (const [npc, from, to, level, gift] of stages) {
    test(npc + ' / ' + from + ' → ' + to + ' / Lv' + level, () => {
        const early = dialog(npc, from, level - 1);
        early.start();
        assert(early.disposed);
        assert.deepEqual(early.jobs, []);
        assert.deepEqual(early.awards, []);

        const exact = dialog(npc, from, level);
        exact.askAdvance();
        assert.equal(exact.last()[0], 'confirm');
        assert.deepEqual(exact.jobs, []);
        assert.deepEqual(exact.awards, []);
        exact.reply();
        assert(exact.disposed);
        exact.reply();
        assert.deepEqual(exact.jobs, [to]);
        assert.deepEqual(exact.awards, gift ? [gift] : []);

        for (const reply of [[0, 1], [-1, 1], [1, 4], [2, 1]]) {
            const cancel = dialog(npc, from, 200);
            cancel.askAdvance();
            cancel.reply(...reply);
            assert(cancel.disposed);
            cancel.reply();
            assert.deepEqual(cancel.jobs, []);
            assert.deepEqual(cancel.awards, []);
        }

        for (const stale of [{job: to}, {level: level - 1}]) {
            const changed = dialog(npc, from, 200);
            changed.askAdvance();
            Object.assign(changed, stale);
            changed.reply();
            assert(changed.disposed);
            assert.deepEqual(changed.jobs, []);
            assert.deepEqual(changed.awards, []);
        }
    });
}

test('高等级龙神每次确认只走一段，十转封顶', () => {
    const evan = dialog(1013000, 2001, 200);
    for (const [, , to] of stages.slice(0, 10)) {
        evan.start();
        evan.reply();
        evan.reply();
        assert.equal(evan.job, to);
    }
    evan.start();
    assert.equal(evan.last()[0], 'ok');
    evan.reply();
    assert.deepEqual(evan.jobs, stages.slice(0, 10).map(row => row[2]));
});

for (const [npc, from, to, level, gift] of stages.filter(row => row[4])) {
    test(gift + ' 背包满、发奖失败、重试及历史装备', () => {
        const player = dialog(npc, from, level);
        player.start();
        player.full = true;
        player.reply();
        assert.match(player.last()[1], /空位/);
        player.full = false;
        player.reply();
        assert.deepEqual(player.jobs, []);
        player.refuseItem = true;
        player.start();
        player.reply();
        assert.deepEqual(player.jobs, []);
        assert.deepEqual(player.awards, []);
        player.refuseItem = false;
        player.start();
        player.reply();
        assert.deepEqual(player.jobs, [to]);
        assert.deepEqual(player.awards, [gift]);

        for (const location of ['items', 'equipped']) {
            const legacy = dialog(npc, from, level);
            legacy[location].add(gift);
            legacy.full = true;
            legacy.start();
            legacy.reply();
            assert.deepEqual(legacy.awards, []);
            assert.deepEqual(legacy.jobs, [to]);
        }
    });
}

test('非目标职业、已满转双刀不进入普通飞侠加一分支', () => {
    for (const [npc, jobs] of [
        [1013000, [0, 2000, 2201, 434, 2218]], [1056000, [400, 420, 432, 433, 434, 2001]],
        [2020011, [430, 431, 433, 434]], [2081400, [400, 410, 420, 430, 431, 432, 434]]
    ]) {
        for (const job of jobs) {
            const s = dialog(npc, job, 200);
            s.completed.add(6934);
            s.items.add(4031058);
            s.start();
            assert(s.disposed);
            s.reply();
            assert.equal(s.job, job);
            assert.deepEqual(s.awards, []);
            assert.deepEqual(s.learned, []);
        }
    }
});

test('双刀引导指向 70 级与 120 级 NPC', () => {
    const second = dialog(1056000, 432, 55);
    second.start();
    assert.match(second.last()[1], /70.*2020011/);
    const third = dialog(2020011, 432, 70);
    third.askAdvance();
    third.reply();
    assert.match(third.last()[1], /120.*2081400/);
});

test('双刀 70 级仍能申请扎昆资格，取消、非法选择、重复选择均不转职', () => {
    for (const reply of [[0, 4, 0], [-1, 4, 0], [1, 4, 5], [1, 1, 0], [1, 4, 1]]) {
        const s = dialog(2020011, 432, 70);
        s.start();
        s.reply(...reply);
        assert(s.disposed);
        s.reply();
        assert.deepEqual(s.jobs, []);
        assert.equal(s.quests.has(100200), reply[2] === 1);
    }
    const repeated = dialog(2020011, 432, 70);
    repeated.askAdvance();
    repeated.reply(1, 4, 0);
    repeated.reply();
    assert.deepEqual(repeated.jobs, []);
});

test('普通飞侠三转与扎昆资格保留', () => {
    for (const job of [410, 420]) {
        const s = dialog(2020011, job, 70);
        s.items.add(4031058);
        s.start();
        s.reply(1, 4, 0);
        s.reply(1, 0);
        s.reply();
        assert.deepEqual(s.jobs, [job + 1]);
        assert(!s.items.has(4031058));
    }
    const thief = dialog(2020011, 410, 70);
    thief.start();
    thief.reply(1, 4, 1);
    assert(thief.quests.has(100200));
    assert.deepEqual(thief.jobs, []);
});

for (const item of [4031057, 4031058]) {
    test('普通飞侠携带 ' + item + ' 申请扎昆许可不进入试炼或消耗项链', () => {
        for (const job of [410, 420]) {
            for (const reply of [[1, 4, 1], [0, 4, 1], [1, 1, 1], [1, 4, 9]]) {
                const s = dialog(2020011, job, 70);
                s.items.add(item);
                s.start();
                assert.equal(s.last()[0], 'menu');
                s.reply(...reply);
                assert(s.disposed);
                s.reply();
                assert.equal(s.quests.has(100200), reply[0] === 1 && reply[1] === 4 && reply[2] === 1);
                assert(s.items.has(item));
                assert.equal(s.partyItems.size, 0);
                assert.deepEqual(s.jobs, []);
            }
        }
    });
}

test('普通飞侠四转保留 6934、技能书空间与技能补学', () => {
    for (const [job, learned, review] of [
        [411, [4120002, 4120005, 4121006], [4121008, 4121004]],
        [421, [4220002, 4220005, 4221007], [4221004, 4221001]]
    ]) {
        const s = dialog(2081400, job, 120);
        s.start();
        assert(s.disposed);
        s.completed.add(6934);
        s.full = true;
        s.start();
        s.reply();
        assert.deepEqual(s.jobs, []);
        s.full = false;
        s.start();
        s.reply();
        s.reply();
        assert.deepEqual(s.jobs, [job + 1]);
        assert.deepEqual(s.awards, [2280003]);
        assert.deepEqual(s.learned, learned);
        s.start();
        s.reply(1, 4, 0);
        assert.deepEqual(s.learned, learned.concat(review));
    }
});

test('一转预告起步武器，双刀说明装备条件与主副手顺序', () => {
    const dagger = dialog(1056000, 0, 10);
    dagger.start();
    assert.match(dagger.last()[1], /1332000.*12 级.*敏捷 25.*运气 25.*先穿上短刀/);
    dagger.reply();
    assert.match(dagger.last()[1], /1332000.*12 级.*敏捷 25.*运气 25/);
    const wand = dialog(1013000, 2001, 10);
    wand.start();
    assert.match(wand.last()[1], /1372005/);
});
