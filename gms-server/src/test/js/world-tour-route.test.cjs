const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

function run(id = 9000020, map = 104000000, saved = -1) {
    const state = {map, saved, meso: 30440, fare: 30440, calls: [], text: [], disposed: false};
    const player = {
        peekSavedLocation: () => state.saved,
        worldTourFare: () => state.fare,
        travelWorldTour: (...args) => {state.calls.push(args); return true;}
    };
    const send = s => state.text.push(s);
    const script = {cm: {
        getMapId: () => state.map, getMeso: () => state.meso, getPlayer: () => player,
        sendSimple: send, sendOk: send, sendNext: send, sendNextPrev: send, sendYesNo: send,
        dispose: () => {state.disposed = true;}
    }};
    vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../../../scripts-zh-CN/npc',id+'.js'),'utf8'),script);
    script.start();
    state.input = (type = 0, choice = 0, mode = 1) => script.action(mode,type,choice);
    return state;
}

test('travel, fare and repeat confirmation', () => {
    const x = run();
    x.input();
    assert.match(x.text.at(-1), /#L5#.*西门町.*30,440/);
    x.input(4,5);
    assert.match(x.text.at(-1), /站口平台.*↑/);
    x.input(); x.input(); x.input();
    assert.deepEqual(x.calls,[[104000000,740000000,0,30440,false]]);
});

for (const [name,mutate] of Object.entries({
    moved: x => x.map++,
    price: x => x.fare--,
    broke: x => x.meso--,
    cancel: x => x.input(0,0,0),
    type: x => x.input(4)
})) test('deny ' + name, () => {
    const x = run();
    x.input(); x.input(4,5); x.input(); mutate(x); x.input();
    assert.deepEqual(x.calls,[]);
    assert.ok(x.disposed);
});

test('invalid menu cannot resume', () => {
    for (const choice of [-1, 6, 1.5]) {
        const x = run();
        x.input(); x.input(4,choice); x.input(); x.input();
        assert.ok(x.disposed);
        assert.deepEqual(x.calls,[]);
    }
});

test('existing world tour roundtrip and stale return token', () => {
    for (const stale of [false,true]) {
        const x = run(9000020,701000000,104000000);
        x.input(4,0);
        if (stale) x.saved++;
        x.input();
        assert.deepEqual(x.calls,stale ? [] : [[701000000,104000000,0,0,true]]);
    }
});

test('return desk only accepts yes/no in town, exactly once', () => {
    const x = run(9110000,740000000,104000000);
    x.input(1); x.input(1);
    assert.deepEqual(x.calls,[[740000000,104000000,0,0,true]]);
    for (const [map, type, mode] of [[740000100,1,1],[740000000,0,1],[740000000,1,0]]) {
        const y = run(9110000,map);
        y.input(type,0,mode);
        assert.deepEqual(y.calls,[]);
    }
});

test('station directs to physical exit', () => {
    const x = run(9330014,740000100);
    assert.match(x.text.at(-1),/↑.*9110000/s);
    assert.ok(x.disposed);
    assert.deepEqual(x.calls,[]);
});
