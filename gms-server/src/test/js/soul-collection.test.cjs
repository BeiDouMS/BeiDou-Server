const {test} = require("node:test");
const assert = require("node:assert/strict");
const vm = require("node:vm");
const fs = require("node:fs");
const path = require("node:path");

function source(file) {
    return fs.readFileSync(path.join(__dirname, "../../../scripts-zh-CN", file), "utf8");
}
function open(count = 10) {
    const calls = [];
    const pool = { fragment: () => 2431710, first: () => 2591155, rare: () => 2591163 };
    const player = { getInventory: () => ({getItem: () => null}) };
    const classes = {
        InventoryType: {EQUIPPED: -1},
        SoulCollection: {
            pools: () => ({get: () => pool, size: () => 19}),
            count: () => count,
            redeem: (chr, id, n) => { calls.push([id,n]); return 2591163; }
        },
        SoulRules: {marble: id => ({name: () => "orb-" + id})}
    };
    const actions = [], context = {
        cm: {
            getPlayer: () => player, sendSimple: s => actions.push(s), sendYesNo: s => actions.push(s),
            sendOk: s => actions.push(s), dispose: () => {}
        },
        Java: {type: name => classes[name.split(".").pop()]}
    };
    vm.runInNewContext(source("npc/9031009.js"), context);
    context.start();
    return {run: context.action, calls, actions};
}
test("展示九种结果，确认一次只兑换一枚", () => {
    const t = open();
    t.run(1,4,0);
    assert.equal(t.actions.at(-1).match(/orb-/g).length,9);
    t.run(1,1,-1);
    t.run(1,1,-1);
    assert.deepEqual(t.calls,[[2431710,10]]);
});
test("换页、跨页伪造、未满十枚、拒绝与迟到的选单都不消耗", () => {
    for (const msg of [[1,4,8],[0,1,-1],[1,4,0],[1,5,0]]) {
        const t = open();
        t.run(1,4,0); t.run(...msg);
        assert.equal(t.calls.length,0);
    }
    const t = open(9);
    t.run(1,4,101); t.run(1,4,7); t.run(1,1,-1);
    assert.equal(t.calls.length,0);
    const invalid = open();
    invalid.run(1,4,8); invalid.run(1,1,-1);
    assert.equal(invalid.calls.length,0);
});
test("五转补发只授予已加载且未学的技能，老角色保留等级", () => {
    const changes = [];
    const actor = {getSkillLevel: s => s.id === 400011001 ? 25 : 0,
        changeSkillLevel: (s, l, m) => changes.push([s.id,l,m])};
    const calls = [];
    const env = {cm:{getPlayer:()=>actor}, Java:{type: name => {
        assert.equal(name, "org.gms.service.VCoreService");
        return {grantFifth(player, job) {
            assert.equal(player, actor);
            calls.push(job);
            // 独立验证脚本委托参数、返回值和已有等级。相同用例另在生产 Java 服务直接执行。
            const ids = job === 112 ? [400011001,400011027,400011073,400011124] : [];
            const templates = ids.map(id => id === 400011027 ? null : {id, getMaxLevel:()=>25});
            const missing = templates.filter(s => s && !player.getSkillLevel(s));
            for (const s of missing) player.changeSkillLevel(s,1,s.getMaxLevel());
            return missing.length;
        }};
    }}};
    vm.runInNewContext(source("BeiDouSpecial/快速转职.js"), env);
    assert.equal(env.grantFifthJobSkills(112),2);
    assert.deepEqual(changes,[[400011073,1,25],[400011124,1,25]]);
    assert.equal(env.grantFifthJobSkills(-1234),0);
    assert.deepEqual(calls,[112,-1234]);
});
