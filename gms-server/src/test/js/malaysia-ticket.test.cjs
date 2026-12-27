const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const DEPART = 540000000, TRANSFER = 541000000, TOWN = 550000000, LOCAL = 551000000;
const PORT = 104000000;

// These fixtures only verify the menu protocol and exact S9 calls.
// The script has no direct warp, wallet update or destructive ticket read.
function visit(locale, map, ticket = -1) {
    const st = {map, ticket, meso: 42000, messages: [], calls: [], disposed: 0, ok: true};
    const p = {
        peekSavedLocation(key) {
            assert.equal(key, 'WORLDTOUR');
            return st.ticket;
        },
        travelMalaysia(...args) { st.calls.push(['local', ...args]); return st.ok; },
        travelWorldTour(...args) { st.calls.push(['ticket', ...args]); return st.ok; }
    };
    const send = type => text => st.messages.push([type,text]);
    const script = {cm: {
        getPlayer: () => p, getMapId: () => st.map, getMeso: () => st.meso,
        sendSimple: send('menu'), sendNext: send('next'), sendYesNo: send('confirm'), sendOk: send('notice'),
        numberWithCommas: n => n.toLocaleString('en-US'),
        dispose: () => st.disposed++
    }};
    const file = path.join(__dirname, '../../..', locale, 'npc/9201135.js');
    vm.runInNewContext(fs.readFileSync(file, 'utf8'), script, {filename: file});
    script.start();
    st.input = (type, choice=0, mode=1) => script.action(mode,type,choice);
    return st;
}

for (const locale of ['scripts', 'scripts-zh-CN']) {
    test(locale+' paid routes keep the original fares, slots and yes/no protocol', () => {
        for (const [from,to,slot,fare] of [[DEPART,TOWN,0,42000],[TOWN,LOCAL,2,10000],[LOCAL,TOWN,4,10000]]) {
            const st = visit(locale, from, PORT);
            assert.equal(st.messages[0][0], 'menu');
            assert.ok(st.messages[0][1].includes('#L0##m'+to+'#'));
            st.input(4);
            assert.equal(st.messages[1][0], 'confirm');
            assert.ok(st.messages[1][1].includes(fare.toLocaleString('en-US')));
            assert.deepEqual(st.calls, []);
            st.input(1);
            st.input(1);
            assert.deepEqual(st.calls, [['local',from,to,slot,fare]]);
            assert.equal(st.disposed,1);
        }
    });

    test(locale+' free ticket return goes to the quoted map once, including local origin', () => {
        for (const map of [PORT,DEPART,950000200]) {
            const st = visit(locale,TOWN,map);
            st.meso = 0;
            assert.ok(st.messages[0][1].includes('#L1##m'+map+'#'));
            st.input(4,1);
            assert.equal(st.messages[1][0], 'next');
            st.input(0);
            st.input(0);
            assert.deepEqual(st.calls, [['ticket',TOWN,map,0,0,true]]);
            assert.equal(st.disposed,1);
        }
    });

    test(locale+' no ticket keeps the original free shuttle and portal', () => {
        const st = visit(locale,TOWN);
        st.input(4,1);
        st.input(0);
        assert.deepEqual(st.calls, [['local',TOWN,TRANSFER,4,0]]);
        assert.equal(st.disposed,1);
    });

    test(locale+' failures do not consume a ticket or attempt another trip', () => {
        for (const [from, choice] of [[TOWN,1],[DEPART,0],[LOCAL,0]]) {
            const st = visit(locale,from,PORT);
            st.ok = false;
            st.input(4,choice);
            st.input(choice===1?0:1);
            st.input(4,0);
            assert.equal(st.ticket,PORT);
            assert.equal(st.calls.length,1);
            assert.equal(st.messages.at(-1)[0],'notice');
            assert.equal(st.disposed,1);
        }
    });

    test(locale+' reject changed map, stale ticket, insufficient balance and cancellation', () => {
        for (const mutation of [s=>s.map++,s=>s.ticket++,s=>s.meso=9999,s=>s.input(1,0,0),s=>s.input(0)]) {
            const st = visit(locale,TOWN,PORT);
            st.input(4);
            mutation(st);
            st.input(1);
            assert.deepEqual(st.calls,[]);
            assert.equal(st.disposed,1);
        }
        for (const ticket of [-1,PORT]) {
            const st = visit(locale,TOWN,ticket);
            st.input(4,1);
            st.ticket = ticket===-1 ? PORT : -1;
            st.input(0);
            assert.deepEqual(st.calls,[]);
            assert.equal(st.disposed,1);
        }
    });

    test(locale+' invalid menu callbacks cannot resume or charge', () => {
        for (const [map,type,choice,mode] of [
            [PORT,4,0,1],[TOWN,0,1,1],[TOWN,4,-1,1],[TOWN,4,2,1],
            [DEPART,4,1,1],[LOCAL,4,1,1],[TOWN,4,0.5,1],[TOWN,4,1,0]
        ]) {
            const st = visit(locale,map,PORT);
            st.input(type,choice,mode);
            st.input(4);
            st.input(1);
            assert.deepEqual(st.calls,[]);
            assert.equal(st.disposed,1);
        }
        const st = visit(locale,TOWN,PORT);
        st.input(4,1);
        st.input(1);
        st.input(0);
        assert.deepEqual(st.calls,[]);
        assert.equal(st.disposed,1);
    });

    test(locale+' invalid ticket cannot silently trigger the free shuttle', () => {
        for (const ticket of [TOWN,-2,0,999999999,1.5]) {
            const st = visit(locale,TOWN,ticket);
            assert.ok(!st.messages[0][1].includes('#L1#'));
            st.input(4,1);
            st.input(0);
            assert.deepEqual(st.calls,[]);
            assert.equal(st.disposed,1);
        }
    });
}
