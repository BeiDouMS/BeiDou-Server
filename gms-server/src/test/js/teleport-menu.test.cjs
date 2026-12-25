const {test} = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");
const path = require("node:path");
const source = fs.readFileSync(path.join(__dirname, "../../../scripts-zh-CN/BeiDouSpecial/万能传送.js"),"utf8");

for (const [index, route, data] of [[0,"Boss","bossmaps"],[1,"LevelUp","monstermaps"],
        [2,"Town","townmaps"],[3,"Fuben","fubenmaps"]]) {
    test("超级传送打开 "+route+" 并复用表内价格和地图", () => {
        let menu, sub, actions=[];
        const ctx = {cm:{
            sendSelectLevel:text=>{menu=text;},
            sendNextSelectLevel:(target,text)=>{sub=[target,text];},
            getPlayer:()=>({saveLocationOnWarp:()=>actions.push("save"),getMeso:()=>2000000000}),
            gainMeso:x=>actions.push(x),
            warp:map=>actions.push(map),
            dispose:()=>actions.push("close")
        }};
        vm.runInNewContext(source,ctx);
        ctx.start();
        assert.ok(menu.includes("#L"+index+"#"));
        ctx["level"+index]();
        assert.equal(sub[0],route);
        assert.ok(ctx[data].length>0);
        ctx[data].forEach(([map,cost,label], i)=>{
            assert.ok(sub[1].includes("#L"+i+"#"+label));
            assert.ok(Number.isInteger(map) && Number.isInteger(cost) && cost>=0);
            actions=[];
            ctx["level"+route](i);
            assert.deepEqual(actions,[-cost,"save",map,"close"]);
        });
    });
}
