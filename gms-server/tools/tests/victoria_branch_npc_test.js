// Run with node gms-server/tools/tests/victoria_branch_npc_test.js
// Exercise the actual NPC scripts with a conversation stub. No game or database writes.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const routes = [
    [1002000, 104000000, 104010100, [102000000, 100000000, 101000000, 103000000, 120000000]],
    [1012000, 100000000, 100010001, [104000000, 102000000, 101000000, 103000000, 120000000]],
    [1022001, 102000000, 102040100, [104000000, 100000000, 101000000, 103000000, 120000000]]
];
const fares = [1000, 1000, 800, 1000, 800];
let sessions = 0;

for (const dir of ["scripts", "scripts-zh-CN"]) {
    for (const [npc, origin, target, oldMaps] of routes) {
        const guide = npc === 1002000;
        const filename = path.resolve(__dirname, "../..", dir, "npc", npc + ".js");
        const script = new vm.Script(fs.readFileSync(filename, "utf8"), {filename});
        function open(initial = {}, travel = true) {
            sessions++;
            const state = {
                map: origin, alive: true, event: null, job: 100, balance: 0, ...initial,
                warps: [], payments: [], closed: false
            };
            const cm = {
                getMapId: () => state.map,
                getPlayer: () => ({isAlive: () => state.alive}),
                getEventInstance: () => state.event,
                getJobId: () => state.job,
                getMeso: () => state.balance,
                gainMeso: amount => state.payments.push(amount),
                warp: (...args) => state.warps.push(args),
                dispose: () => { state.closed = true; },
                sendNext: text => { state.next = text; },
                sendYesNo: text => { state.prompt = text; },
                sendSimple: text => { state.menu = text; }
            };
            const context = vm.createContext({cm});
            script.runInContext(context);
            context.start();
            context.action(1, 0, -1);
            state.pick = i => context.action(1, 4, i);
            state.confirm = (mode = 1) => context.action(mode, 1, -1);
            if (guide && travel) state.pick(1);
            return state;
        }
        function stopped(state) {
            assert.equal(state.closed, true);
            assert.deepEqual(state.warps, []);
            assert.deepEqual(state.payments, []);
        }
        const free = dir === "scripts" ? /free/ : /免费/;
        const trip = open();
        assert.match(trip.menu, /#L5#/);
        assert.match(trip.menu, free);
        trip.pick(5);
        assert.match(trip.prompt, free);
        assert.deepEqual(trip.warps, []);
        trip.confirm();
        assert.equal(trip.closed, true);
        assert.deepEqual(trip.warps, [[target, 0]]);
        assert.deepEqual(trip.payments, []);

        for (const mode of [0, -1]) {
            const cancel = open();
            cancel.pick(5);
            cancel.confirm(mode);
            stopped(cancel);
        }
        for (const bad of [-1, 6, 999, 2.5]) {
            const invalid = open();
            invalid.pick(bad);
            stopped(invalid);
        }
        for (const blocked of [{map: 910000000}, {event: {}}, {alive: false}]) {
            for (const step of ["menu", "selection", "confirmation"]) {
                const state = open(step === "menu" ? blocked : {});
                if (step === "menu") assert.doesNotMatch(state.menu, /#L5#/);
                if (step === "selection") Object.assign(state, blocked);
                state.pick(5);
                if (step === "confirmation") {
                    Object.assign(state, blocked);
                    state.confirm();
                }
                stopped(state);
            }
        }

        for (const job of [0, 100]) {
            oldMaps.forEach((id, i) => {
                const price = fares[i] / (job === 0 ? 10 : 1);
                const paid = open({job, balance: price});
                assert.ok(paid.menu.includes("#L" + i + "##m" + id + "#"));
                paid.pick(i);
                assert.ok(paid.prompt.includes("#m" + id + "#"));
                paid.confirm();
                assert.deepEqual(paid.payments, [-price]);
                assert.deepEqual(paid.warps, [guide ? [id] : [id, 0]]);
                assert.equal(paid.closed, true);
            });
        }
        const poor = open();
        poor.pick(0);
        poor.confirm();
        stopped(poor);
        if (guide) {
            const info = open({}, false);
            info.pick(0);
            assert.ok(info.menu.includes("#L5##m120000000#"));
            info.pick(5);
            assert.ok(info.next);
            assert.equal(info.prompt, undefined);
            assert.deepEqual(info.warps, []);
            const invalid = open({}, false);
            invalid.pick(5);
            stopped(invalid);
        }
    }
}
console.log("Victoria NPC tests passed for 6 scripts in " + sessions + " conversations.");
