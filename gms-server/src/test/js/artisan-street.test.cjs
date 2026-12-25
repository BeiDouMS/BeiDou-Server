const {test}=require("node:test");
const assert=require("node:assert/strict");
const fs=require("node:fs"), path=require("node:path"), vm=require("node:vm");
function load(script, opts={}) {
    const calls=[], ledger=Array(60).fill(0), stock=Array(34).fill(0);
    stock[17]=572;
    const player={
        getMapId:()=>opts.map??910001000, getLevel:()=>opts.level??150,
        isAlive:()=>opts.alive??true, getEventInstance:()=>opts.event??null,
        getQuestStatus:key=>{assert.equal(key,30027);return opts.quest??1;},
        getArtisan:()=>({streetReturn:()=>101000000}), isGM:()=>!!opts.gm,
        getMeso:()=>10, getCashShop:()=>({getCash:()=>20})
    };
    const ws={view:()=>ledger,productionView:()=>stock,depart:()=>!!opts.town};
    const cm={getPlayer:()=>player,getNpc:()=>opts.npc??9031000};
    for(const method of ["warp","openNpc","dispose","playPortalSound","sendSimple","sendYesNo","sendOk"])
        cm[method]=(...args)=>calls.push([method,...args]);
    for(const method of ["act","produce"]) ws[method]=(p,...args)=>{
        assert.equal(p,player);calls.push([method,...args]);return "OK";
    };
    const ctx={cm,Java:{type:()=>ws}};
    vm.runInNewContext(fs.readFileSync(path.join(__dirname,"../../../scripts-zh-CN",script+".js"),"utf8"),ctx);
    const all=k=>calls.filter(row=>row[0]===k);
    return {ctx,cm,ledger,all,start:()=>ctx.start(),click:id=>ctx.action(1,4,id),yes:()=>ctx.action(1,1,0)};
}
test("普通角色看不到调试召唤，伪造选择也无效",()=>{
    const main=load("npc/9900001");
    main.start();assert.doesNotMatch(main.all("sendSimple")[0][1],/#L6#/);
    main.click(6);assert.deepEqual(main.all("openNpc"),[]);
    main.start();main.click(76);assert.deepEqual(main.all("openNpc"),[["openNpc",9031000]]);
});
test("只允许从合规城镇进入，返回原城镇",()=>{
    for(const town of [true,false]) {
        const d=load("npc/9031000",{map:101000000,town});
        d.start();d.click(23);
        assert.deepEqual(d.all("warp"),town?[["warp",910001000,"sp"]]:[]);
    }
    const d=load("npc/9031000");
    d.start();d.click(24);assert.deepEqual(d.all("warp"),[["warp",101000000,0]]);
});
test("向导只送原大厅，等级、任务、死亡或活动状态不符不传",()=>{
    for(const [id,opts,map] of [[1,{level:140},272030300],[1,{level:139}],[2,{level:125},105200000],
        [2,{quest:2},105200000],[2,{level:124}],[2,{quest:0}],[2,{quest:-1}],[2,{quest:3}],
        [1,{alive:false}],[2,{event:{}}],[2,{map:101000000}]]) {
        const d=load("npc/9031006",opts);d.start();d.click(id);d.click(id);
        assert.deepEqual(d.all("warp"),map?[["warp",map,"sp"]]:[]);
    }
});
test("今日首胜或本周锁定后不能再次指定，图纸仍可灌注",()=>{
    for(const slot of [33,35]) {
        const d=load("npc/9031000");d.ledger[slot]=1;d.start();d.click(20);d.click(30);
        assert.doesNotMatch(d.all("sendSimple").at(-1)[1],/#L6#/);
        d.click(6);d.yes();assert.equal(d.all("act").length,0);
        d.start();d.click(20);d.click(30);d.click(11);d.yes();d.yes();
        assert.deepEqual(d.all("act"),[["act",11,-1]]);
    }
});
for(const offset of [1,2,3,4,5,7,8,10,11,12,13,14,15,16]) {
    const npc=9031000+offset;
    test("数字 NPC "+npc+" 跳转工坊且保留工种",()=>{
        const d=load("npc/"+npc);d.start();
        assert.deepEqual(d.all("openNpc"),[["openNpc",npc,"ArtisanStreet"]]);
        const menu=load("npc/ArtisanStreet",{npc});menu.start();
        const titles={1:"炼药与补给",2:"采集与加工",3:"锻造与镶嵌",4:"锻造与镶嵌",5:"炼金",
            7:"回收与补差",8:"工坊总览",10:"采集与加工",11:"回收与补差",12:"主手升星",
            13:"采集与加工",14:"炼金",15:"工坊总览",16:"工坊总览"};
        assert.ok(menu.all("sendSimple")[0][1].includes("匠人街 · "+titles[offset]));
    });
}
test("取消、无效选择和重复确认不会多次生产",()=>{
    const d=load("npc/ArtisanStreet",{npc:9031002});
    d.start();d.click(100);d.ctx.action(0,1,0);d.yes();assert.equal(d.all("produce").length,0);
    d.start();d.click(900);d.yes();assert.equal(d.all("produce").length,0);
    d.start();d.click(100);d.yes();d.yes();
    assert.deepEqual(d.all("produce"),[["produce","MINE",572,-1]]);
});
test("采集口打开生产菜单，离开口只允许街内存活角色使用",()=>{
    for(const [name,method] of [["gatherTuto","openNpc"],["out_profession","warp"]])
        for(const opts of [{},{event:{}},{alive:false},{map:100000000}]) {
            const d=load("portal/"+name,opts);d.ctx.enter(d.cm);
            assert.equal(d.all(method).length,Object.keys(opts).length?0:1);
        }
});
