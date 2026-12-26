const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const source = fs.readFileSync(path.join(__dirname, "../../../scripts-zh-CN/npc/HighVersionBoss.js"), "utf8");

function load({ gm=true, hp=3522200123, result="ok" }={}) {
    const seen = { lookups: [], spawn: [], messages: [], warp: [], closed: 0 };
    const mob = {
        getLevel: () => 255, getMaxHp: () => hp, isAlive: () => hp > 0,
        getObjectId: () => 23456, equals(other) { return this === other; }
    };
    const map = {
        spawnMonsterOnGroundBelow(m, pos) {
            assert.equal(m, mob);
            seen.spawn.push([pos.x, pos.y]);
        },
        getMonsterByOid(id) {
            assert.equal(id, 23456);
            return result === "gone" ? null : result === "replaced" ? {...mob} : mob;
        }
    };
    const types = {
        "java.awt.Point": class { constructor(x,y) { this.x=x; this.y=y; } },
        "java.lang.Long": { toString: String },
        "org.gms.server.life.LifeFactory": { getMonster(id) {
            seen.lookups.push(id);
            return result === "missing" ? null : mob;
        } }
    };
    const ctx = vm.createContext({ Java: {type: name => types[name]}, cm: {
        getPlayer: () => ({isGM: () => gm, getMapId: () => result === "redirect" ? 100000000 : seen.warp.at(-1)?.[0], getMap: () => map, getPosition: () => ({x: -300, y: 160})}),
        dispose: () => seen.closed++, sendSimple: text => seen.menu = text,
        sendOk: text => seen.messages.push(text), warp: (id, gate) => seen.warp.push([id, gate])
    } });
    vm.runInContext(source, ctx);
    ctx.start();
    assert.deepEqual(seen.lookups, []);
    function select(id=8880190) {ctx.action(1, 0, ctx.BOSS.findIndex(b=>b.id===id));}
    return {ctx, select, seen};
}

test("GM 校验和取消在加载前完成", () => {
    const other = load({gm:false});
    other.select();
    assert.equal(other.seen.menu, undefined);
    assert.deepEqual(other.seen.lookups, []);
    for (const args of [[0,0,0],[1,0,-1],[1,0,800],[1,0,1.5]]) {
        const {ctx,seen}=load();
        ctx.action(...args);
        assert.deepEqual(seen.lookups, []);
        assert.equal(seen.closed, 1);
    }
});
test("问号模板缺少出生血量时不入图、不报成功", () => {
    for(const opts of [{hp:0},{hp:-1},{result:"missing"}]) {
        const {seen,select,ctx} = load(opts);
        assert.match(seen.menu,/先核验血量/);
        const unknown=ctx.BOSS.filter(b=>b.hp==="?");
        assert.ok(unknown.length);
        for(const b of unknown){
            ctx.start();
            select(b.id);
            assert.match(seen.messages.at(-1),/未召唤/);
        }
        assert.deepEqual(seen.spawn, []);
    }
});
test("出生实例覆盖过期列表，保留长整数，同一回调只处理一次", () => {
    for(const id of [8880000,8880190,8880310]) {
        const {seen,select}=load({hp:9223372036854775807n});
        select(id); select(id);
        assert.deepEqual(seen.lookups,[id]);
        assert.deepEqual(seen.spawn,[[-150,160]]);
        assert.equal(seen.messages.length,1);
        assert.match(seen.messages[0],/Lv\.255 HP:9,223,372,036,854,775,807/);
    }
});
test("同模板的旧对象不能冒充本次召唤成功", () => {
    for(const result of ["gone","replaced"]) {
        const {seen,select}=load({result});
        select();
        assert.match(seen.messages[0],/未确认/);
    }
});
for (const id of [8880837,8880842]) {
    test("门口只传送并核对实际地图 " + id, () => {
        for (const result of ["ok","redirect"]) {
            const {seen,select}=load({result});
            select(id); select(id);
            assert.deepEqual(seen.warp,[[410007024,"sp"]]);
            assert.deepEqual(seen.lookups,[]);
            assert.match(seen.messages[0], result === "ok" ? /已传送/ : /未到达/);
        }
    });
}
