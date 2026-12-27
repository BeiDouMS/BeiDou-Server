const {test}=require("node:test");
const assert=require("node:assert/strict");
const fs=require("node:fs"), path=require("node:path"), vm=require("node:vm");

function fixture(locale) {
    const state={room:[],party:null,street:true,ready:true};
    const player={getParty:()=>state.party,isPartyLeader:()=>true,getLevel:()=>150,
        getMapId:()=>state.street?910001000:100000000,isAlive:()=>true,getQuestStatus:()=>2,getEventInstance:()=>null};
    const calls=[];
    const cm={getPlayer:()=>player};
    for(const fn of ["sendOk","sendSimple","sendYesNo","dispose","warp"])
        cm[fn]=(...args)=>calls.push([fn,...args]);
    const hall={inspect:()=>[50,6,30,2,2,state.ready?1:0,0,0,0],destination:()=>105100100};
    const waiting=["POST","BALROG_NORMAL","81","180","One", "150","1","","","0"];
    const paired=["PAIR","BALROG_NORMAL","91","30","One","150","1","Two","149","0"];
    const match={
        status:()=>state.room,
        reserved:()=>false,
        browse:()=>Array.from({length:6},(_,i)=>waiting.map((v,k)=>k===2?String(81+i):v)),
        request(p,code,mode,id,messages){
            assert.equal(p,player);
            assert.equal(messages.length,4);
            calls.push(["request",code,mode,id]);
            state.room=mode==="POST"?waiting:paired;
            return mode==="POST"?"WAITING":"PAIRED";
        },
        confirm(p,id){
            assert.equal(p,player);
            calls.push(["confirm",id]);
            state.room=["ACCEPTED",...paired.slice(1)];
            return "CONFIRMED";
        },
        cancel(p,id){
            assert.equal(p,player);
            calls.push(["cancel",id]);
            state.room=[];
            return "CANCELLED";
        },
        leave(p,id){calls.push(["leave",id]);return true;}
    };
    const ctx={cm,Java:{type:n=>n.endsWith("ArtisanBossHall")?hall:n.endsWith("ArtisanBossMatch")?match:{},
        to:(a,t)=>{assert.equal(t,"java.lang.String[]");return a;}}};
    vm.runInNewContext(fs.readFileSync(path.join(__dirname,"../../..",locale,"npc/9031006.js"),"utf8"),ctx);
    function click(key,type=4,mode=1){ctx.action(mode,type,key);}
    function start(){ctx.start();}
    function last(){return calls.at(-1)?.[1]||"";}
    function open(){start();click(10);click(100);click(45);}
    return {state,calls,click,start,last,open,all:name=>calls.filter(c=>c[0]===name)};
}

for(const locale of ["scripts","scripts-zh-CN"]) {
    test(locale+" 招募、关闭对话、首页查看、撤销，不发起报名或传送",()=>{
        const d=fixture(locale);
        d.open();
        assert.match(d.last(),/#L50#/);
        d.click(50);
        assert.deepEqual(d.all("request"),[["request","BALROG_NORMAL","POST",0]]);
        assert.match(d.last(),/#L54#/);
        d.click(0,4,0);
        assert.equal(d.all("cancel").length,0);
        d.start();d.click(5);d.click(54);
        assert.deepEqual(d.all("cancel"),[["cancel",81]]);
        assert.equal(d.all("warp").length,0);
    });
    test(locale+" 手动加入分页后仍使用服务端预约号，同一确认只执行一次",()=>{
        const d=fixture(locale);
        d.open();d.click(56);
        assert.match(d.last(),/#L55#/);
        assert.doesNotMatch(d.last(),/#L202#/);
        d.click(201);
        assert.deepEqual(d.all("request"),[["request","BALROG_NORMAL","JOIN",86]]);
        assert.match(d.last(),/#L53#/);
        d.click(53);
        assert.doesNotMatch(d.last(),/#L53#/);
        d.click(53);
        assert.deepEqual(d.all("confirm"),[["confirm",91]]);
        assert.equal(d.all("warp").length,0);
    });
    test(locale+" 自动匹配可刷新、拒绝，离队需针对同一队伍二次确认",()=>{
        const d=fixture(locale);
        d.open();d.click(51);d.click(52);d.click(54);
        assert.deepEqual(d.all("request"),[["request","BALROG_NORMAL","AUTO",0]]);
        assert.deepEqual(d.all("cancel"),[["cancel",91]]);
        d.state.party={getId:()=>74};
        d.start();d.click(5);d.click(57);
        assert.equal(d.all("leave").length,0);
        d.state.party={getId:()=>85};
        d.click(0,1);
        assert.deepEqual(d.all("leave"),[["leave",74]]);
    });
    test(locale+" 关闭路线、错误选择与错误对话类型不能越过菜单",()=>{
        for(const invalid of ["remote","unavailable","forged","wrong-type"]) {
            const d=fixture(locale);
            d.state.street=invalid!=="remote";
            d.state.ready=invalid!=="unavailable";
            d.open();
            if(invalid==="forged") d.click(53);
            else d.click(50,invalid==="wrong-type"?1:4);
            assert.equal(d.all("request").length,0);
            assert.equal(d.all("confirm").length,0);
            assert.equal(d.all("warp").length,0);
        }
    });
}
