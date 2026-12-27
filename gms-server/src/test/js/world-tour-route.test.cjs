const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

function run(id = 9000020, map = 104000000, saved = -1, folder = 'scripts-zh-CN') {
    const state = {map, saved, meso: 30440, fare: 30440, calls: [], text: [], disposed: false};
    const player = {
        getMapId: () => state.map, peekSavedLocation: () => state.saved,
        worldTourFare: () => state.fare,
        travelClassicTour: (...args) => {state.calls.push(args); return true;},
        travelWorldTour: (...args) => {state.calls.push(args); return true;}
    };
    const send = s => state.text.push(s);
    const script = {cm: {
        numberWithCommas: String, getMapId: () => state.map, getMeso: () => state.meso, getPlayer: () => player,
        sendSimple: send, sendOk: send, sendNext: send, sendNextPrev: send, sendYesNo: send,
        dispose: () => {state.disposed = true;}
    }};
    vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../../..',folder,'npc',id+'.js'),'utf8'),script);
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

for (const folder of ['scripts','scripts-zh-CN']) {
    test(folder+' guide always quotes an actual return and rejects stale choices', () => {
        for (const [ticket,destination] of [[-1,100000000],[104000000,104000000]]) {
            const x = run(9000020,800000000,ticket,folder);
            assert.doesNotMatch(x.text[0], /#m-1#/);
            x.input(4,0); x.input(); x.input();
            assert.deepEqual(x.calls,[[800000000,destination,0,0,true]]);
        }
        const y = run(9000020,800000000,-1,folder);
        y.input(4,0); y.saved = 100000000; y.input();
        assert.deepEqual(y.calls,[]);
        const desk = run(9110000,740000000,-1,folder);
        assert.match(desk.text[0], /\r\n/);
        desk.saved = 100000000;
        desk.input(1);
        assert.deepEqual(desk.calls,[]);
        const directions = run(9330014,740000100,-1,folder);
        assert.match(directions.text[0],/↑.*9110000/s);
        assert.ok(directions.disposed);
    });
}
test('legacy guide preserves assigned flat fares and cancels a stale booking', () => {
    for (const [origin,destination,cost] of [[104000000,800000000,3000],[541000000,550000000,10000]]) {
        const x = run(9000020,origin,-1,'scripts');
        x.input(); x.input(4,0); x.input(); x.input(); x.input();
        assert.deepEqual(x.calls,[[origin,destination,cost]]);
        const y = run(9000020,origin,-1,'scripts');
        y.input(); y.input(4,0); y.input(); y.map++; y.input();
        assert.deepEqual(y.calls,[]);
    }
});

test('legacy guide back, cancel and low balance never pay early', () => {
    const back = run(9000020,104000000,-1,'scripts');
    back.input(); back.input(4,0); back.input(); back.input(0,0,0);
    assert.deepEqual(back.calls,[]);
    assert.equal(back.disposed,false);
    back.input(); back.input();
    assert.deepEqual(back.calls,[[104000000,800000000,3000]]);
    for (const reason of ['balance','cancel','invalid']) {
        const x = run(9000020,541000000,-1,'scripts');
        x.input();
        if (reason === 'balance') x.meso = 9999;
        x.input(4,reason === 'invalid' ? 1 : 0,reason === 'cancel' ? 0 : 1);
        x.input(); x.input();
        assert.equal(x.disposed,true);
        assert.deepEqual(x.calls,[]);
    }
});
