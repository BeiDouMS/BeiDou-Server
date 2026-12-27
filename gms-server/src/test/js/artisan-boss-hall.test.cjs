const {test}=require("node:test");
const assert=require("node:assert/strict");
const fs=require("node:fs"), path=require("node:path"), vm=require("node:vm");

function load(script=9031006) {
    const state={map:910001000, level:150, alive:true, instance:null, key:2, ready:1,
        limit:2, left:1, destination:105200000, ledger:Array(60).fill(0)};
    const player={getMapId:()=>state.map, getLevel:()=>state.level, isAlive:()=>state.alive,
        getEventInstance:()=>state.instance, getQuestStatus:()=>state.key};
    const calls=[];
    const cm={getPlayer:()=>player};
    for (const fn of ["openNpc","dispose","sendOk","sendSimple","sendYesNo","warp"])
        cm[fn]=(...args)=>calls.push([fn,...args]);
    const hunts=["AKAYRUM","VONBON","PIERRE","CQ","VELLUM"];
    const hall={
        inspect(p,code) {
            assert.equal(p,player);
            if (state.failed) throw new Error("unavailable");
            const h=hunts.indexOf(code)+1;
            return [h?125:50,1,30,state.limit,state.left,state.ready,h,8,8];
        },
        destination(p,code) {
            assert.equal(p,player);
            calls.push(["lookup",code]);
            return state.destination;
        },
        history:()=>["JOIN|12-25 09:00|1","KILL|12-25 09:06|1"],
        drops:()=>Array.from({length:10},(_,i)=>1000000+i)
    };
    const workshop={
        view:()=>state.ledger,
        act(p,op,expected) {
            assert.equal(p,player);
            calls.push(["act",op,expected]);
            state.ledger[14]=op-5;
            return "OK";
        }
    };
    const ctx={cm, Java:{type:name=>name.endsWith("ArtisanBossHall")?hall:workshop}};
    vm.runInNewContext(fs.readFileSync(path.join(__dirname,"../../../scripts-zh-CN/npc",script+".js"),"utf8"),ctx);
    const all=op=>calls.filter(x=>x[0]===op);
    const click=(key,mode=1,type=4)=>ctx.action(mode,type,key);
    return {state,all,click,home:()=>ctx.start(),last:()=>all("sendSimple").at(-1)?.[1]||"",
        choose(g,i){ctx.start(); click(g+10); click(i+100);}};
}

test("工坊分别打开首领和收藏，只发起一次跳转",()=>{
    for (const [key,npc] of [[25,9031006],[26,9031009]]) {
        const d=load(9031000);
        d.home(); assert.match(d.last(),new RegExp("#L"+key+"#"));
        d.click(key);d.click(key);
        assert.deepEqual(d.all("openNpc"),[["openNpc",npc]]);
    }
});
test("只展示真实组别，野外首领不入大厅，未接通不给挑战和掉落按钮",()=>{
    for (const [g,n] of [[0,6],[1,2],[2,5],[3,5]]) {
        const d=load();d.home();d.click(10+g);
        assert.equal((d.last().match(/#L1\d\d#/g)||[]).length,n);
        assert.doesNotMatch(d.last(),/野外|红蜗牛王|蜗牛王|树妖王|浮士德/);
    }
    const d=load();d.choose(3,15);
    assert.match(d.last(),/戴米安/);assert.doesNotMatch(d.last(),/#L4[0123]#/);
    d.click(40);d.click(1,1,1);assert.equal(d.all("warp").length,0);
});
test("阻止伪造跨组选择，拒绝错误响应类型",()=>{
    const d=load();d.home();d.click(10);d.click(108);d.click(40);d.click(1,1,1);
    assert.equal(d.all("warp").length,0);assert.equal(d.all("lookup").length,0);
    d.choose(2,8);d.click(40);d.click(1,1,4);assert.equal(d.all("lookup").length,0);
});
test("确认后复核街区、死亡、活动和服务端门禁，拒绝重复确认",()=>{
    for (const change of [{map:101000000},{alive:false},{instance:{}},{destination:0},{}]) {
        const d=load();d.choose(2,8);assert.match(d.last(),/今日剩余 1 \/ 2/);
        d.click(40);assert.equal(d.all("warp").length,0);Object.assign(d.state,change);
        d.click(1,1,1);d.click(1,1,1);
        assert.deepEqual(d.all("warp"),Object.keys(change).length?[]:[["warp",105200000,0]]);
    }
    const d=load();d.choose(2,8);d.click(40);d.click(0,0,1);d.click(1,1,1);
    assert.equal(d.all("lookup").length,0);
});
test("缺钥匙、等级不足、次数耗尽、战场失效、查询失败均无跳转",()=>{
    for (const change of [{key:0},{level:124},{left:0},{ready:0},{failed:true}]) {
        const d=load();Object.assign(d.state,change);d.choose(2,8);
        assert.doesNotMatch(d.last(),/#L4[01]#/);d.click(40);d.click(0,1,1);
        assert.deepEqual(d.all("warp"),[]);
    }
});
test("组队门不展示虚假日限，掉落页与记录可返回",()=>{
    const d=load();d.state.limit=-2;d.choose(1,5);assert.match(d.last(),/独立准入/);
    assert.doesNotMatch(d.last(),/#L43#/);
    d.click(42);assert.match(d.last(),/#t1000007#/);assert.doesNotMatch(d.last(),/#t1000008#/);
    d.click(47);assert.match(d.last(),/#t1000009#/);assert.doesNotMatch(d.last(),/#L47#/);
    d.click(46);d.click(97);assert.match(d.last(),/帕普拉图斯/);
    d.state.limit=0;d.choose(0,1);assert.match(d.last(),/未设日限/);
    d.click(43);assert.match(d.last(),/12-25 09:06/);assert.match(d.last(),/首个部件/);
    d.click(97);d.click(98);d.click(99);assert.match(d.last(),/首领大厅/);
});
test("五个追货目标按原账本顺序选择，日结和周锁无二次指定",()=>{
    for(let i=0;i<5;i++){
        const d=load();d.choose(2,7+i);d.click(41);
        assert.equal(d.all("act").length,0);
        d.click(1,1,1);d.click(1,1,1);
        assert.deepEqual(d.all("act"),[["act",6+i,-1]]);assert.deepEqual(d.all("warp"),[]);
        for(const field of [3,5]){
            const e=load();e.state.ledger[30+i*6+field]=1;e.choose(2,7+i);
            assert.doesNotMatch(e.last(),/#L41#/);
        }
    }
});

test("仅皮埃尔与血腥女王提示战后宝箱，翻页后依然可见",()=>{
    for(let i=7;i<=11;i++){
        const d=load(); d.choose(2,i); d.click(42);
        for(let page=0;page<2;page++){
            if(page) d.click(47);
            assert.equal(d.last().includes("含战后宝箱"),i===9 || i===10);
            assert.match(d.last(),/每日限一次机会/);
        }
    }
});

function runScript(folder,file,ctx) {
    vm.runInNewContext(fs.readFileSync(path.join(__dirname,"../../../scripts-zh-CN",folder,file+".js"),"utf8"),ctx);
    return ctx;
}
for (const [npc,key,label] of [[9270047,"Scarga","暴力熊与心疤狮王"],[2141001,"PinkBean","品克缤"],[1061014,"Balrog","巨魔蝙蝠怪"]]) {
    test(key+" 报名员显示正确名称，只允许本场已入场的队员回归",()=>{
        let name, currentMap, level, message, joined=0, missing=false, cleared=false, inProgress=false;
        const props={};
        const map={getPortal:()=>0,resetPQ:v=>level=v,spawnMonsterOnGroundBelow(){}};
        const player={getLevel:()=>150,getClient:()=>({getChannel:()=>3}),getName:()=>"test",
            getId:()=>7,getMapId:()=>currentMap,isAlive:()=>true,getEventInstance:()=>null,
            changeMap:()=>currentMap=ev.entryMap};
        const run={getMapInstance:()=>map,getInstanceMap:()=>map,registerPlayer:p=>{assert.equal(p,player);joined++},
            setProperty:(k,v)=>props[k]=v,setIntProperty:(k,v)=>props[k]=v,getIntProperty:k=>props[k]||0,
            isEventCleared:()=>cleared,getTimeLeft:()=>3000,getLeaderId:()=>5,
            setEventRewards(){},setExclusiveItems(){},setEventClearStageExp(){},setEventClearStageMeso(){},
            schedule(){},startEventTimer(){},dropMessage(){}};
        const em={getName:()=>key+"Battle",newInstance:k=>{name=k;return run},getInstance:k=>missing||k!==name?null:run,getProperty:()=>""};
        const expedition={isInProgress:()=>true,isLeader:()=>false,contains:()=>true,isRegistering:()=>false,
            getLeader:()=>({getId:()=>5})};
        const cm={getPlayer:()=>player,getExpedition:type=>type && inProgress?expedition:null,getEventManager:()=>em,
            sendSimple:t=>message=t,sendOk:t=>message=t,dispose(){}};
        const bounds={getMinLevel:()=>1,getMaxLevel:()=>999};
        const Java={type:t=>t.endsWith("ExpeditionType")?{BALROG_NORMAL:bounds,SCARGA:bounds,PINKBEAN:bounds}
            :t.endsWith("GameConfig")?{getServerBoolean:()=>false}
            :t.endsWith("LifeFactory")?{getMonster:()=>({disableDrops(){}})}:function Point(){}};
        const ev=runScript("event",key+"Battle",{em,Java});
        ev.setup(3); assert.equal(name,key+"3"); assert.equal(level,1);
        const open=()=>runScript("npc",npc,{cm,Java}).start();
        open(); assert.ok(message.includes(label));
        if(key==="Scarga")assert.doesNotMatch(message,/蝙蝠/);
        inProgress=true;
        open(); assert.equal(joined,0);
        ev.playerEntry(run,player);
        missing=true; open(); missing=false;
        cleared=true; open(); cleared=false;
        props.canJoin=0; open(); props.canJoin=1;
        assert.equal(joined,0);
        open(); assert.equal(joined,1);
        if(key==="Balrog"){
            ev.setup(2,4);assert.equal(name,"Balrog4");assert.equal(level,2);
        }
    });
}
