const {test} = require("node:test");
const assert = require("node:assert/strict");
const vm = require("node:vm");
const fs = require("node:fs");
const path = require("node:path");

for (const locale of ["scripts", "scripts-zh-CN"])
for (const [mode, fieldId, bodyId] of [["",105100300,8830000],["_Easy",105100400,8830007]]) {
    const filename=path.resolve(__dirname, "../../../"+locale+"/event/BalrogBattle"+mode+".js");
    const script=new vm.Script(fs.readFileSync(filename, "utf8"), {filename});
    test(locale+" "+fieldId+" 频道、旧组队、实到和释放定时器",()=>{
        const props={}, reset=[], timers=[];
        let name;
        const map={resetPQ:n=>reset.push(n),getPortal:()=>0};
        const state={
            getInstanceMap:()=>map,getMapInstance:()=>map,
            setProperty:(k,v)=>props[k]=v,setIntProperty:(k,v)=>props[k]=v,
            setExclusiveItems(){},setEventRewards(){},setEventClearStageExp(){},
            startEventTimer:n=>timers.push(n),schedule:(method,n)=>timers.push([method,n])
        };
        const ctx=vm.createContext({em:{newInstance:key=>{name=key;return state;}},
            Java:{type:()=>({getServerBoolean:()=>false})}});
        script.runInContext(ctx);
        ctx.setup(3);
        assert.equal(name,mode?"BalrogEasy3":"Balrog3");
        assert.equal(props.canJoin,1);
        assert.deepEqual(reset,[1,1]);
        assert.deepEqual(timers,[["releaseLeftClaw",60000],3600000]);
        for (const id of [0,fieldId]) ctx.playerEntry(state,{getMapId:()=>id,getId:()=>id,changeMap(){}});
        assert.equal(props.admitted_0,undefined);
        assert.equal(props["admitted_"+fieldId],1);
        ctx.setup(2,4);
        assert.equal(name,"Balrog4");
        assert.deepEqual(reset,[1,1,2,2]);
    });
    function setup(){
        const ctx=vm.createContext({Java:{type:()=>({getServerBoolean:()=>false})}});
        script.runInContext(ctx);
        const flags=new Map(), body={};
        const seen={unlock:0,effects:0,clears:0,seals:0,quests:[],broadcast:0};
        const state={
            active:true,time:10000,cleared:false,
            getTimeLeft(){return this.time;},
            isEventDisposed(){return !this.active;},
            isEventCleared(){return this.cleared;},
            setProperty(k,v){const old=flags.get(k); flags.set(k,v); return old??null;},
            setIntProperty(k,v){flags.set(k,v);},
            getIntProperty(k){return Number(flags.get(k)??0);},
            getLeader(){return {getName:()=>"leader"};},
            showClearEffect(){seen.effects++;},
            clearPQ(){seen.clears++; this.cleared=true;},
            dispatchRaiseQuestMobCount(id,field){assert.equal(field,fieldId);seen.quests.push(id);},
            schedule(method,delay){assert.equal(method,"spawnSealedBalrog");assert.equal(delay,10000);seen.seals++;}
        };
        const map={
            getId:()=>fieldId,getEventInstance:()=>state,
            getMonsterById(id){assert.equal(id,bodyId);return body;},
            makeMonsterReal(mob){assert.equal(mob,body);seen.unlock++;},
            broadcastBalrogVictory(){seen.broadcast++;}
        };
        function kill(part,killer=true,field=map){
            ctx.monsterKilled({getId:()=>bodyId+part,getMap:()=>field,isAlive:()=>false},state,killer);
        }
        return {seen,kill,state,map};
    }
    for(const first of [1,2]) test(fieldId+" 双爪顺序与重复死亡 "+first,()=>{
        const {seen,kill,state}=setup();
        kill(0);kill(first);kill(first);kill(0);
        assert.equal(seen.unlock,0);
        assert.equal(seen.clears,0);
        kill(3-first);kill(3-first);kill(1);
        assert.equal(seen.unlock,1);
        assert.equal(seen.clears,0);
        kill(0);kill(0);
        assert.equal(state.cleared,true);
        assert.deepEqual(seen,{unlock:1,effects:1,clears:1,seals:1,
            quests:mode?[8830010]:[8830003,9101003],broadcast:1});
    });
    test(fieldId+" 清场、过期、异实例不能解封或通关",()=>{
        const {seen,kill,state,map}=setup();
        kill(1,false);kill(2,false);
        kill(1,true,{...map,getEventInstance:()=>({})});kill(2);
        assert.equal(seen.unlock,0);
        state.time=0;kill(1);kill(0);
        state.active=false;state.time=1200;kill(1);kill(0);
        assert.equal(seen.unlock,0);assert.equal(seen.effects,0);assert.equal(seen.clears,0);
    });
}

for (const locale of ["scripts", "scripts-zh-CN"]) for (const easy of [false,true]) {
    test(locale+" 报名、选场、重连和过期名单 "+(easy?"简单":"普通"),()=>{
        const types={BALROG_NORMAL:{}, BALROG_EASY:{}};
        const key=easy?"BalrogBattle_Easy":"BalrogBattle";
        const choice=easy?2:1;
        const route=easy?types.BALROG_EASY:types.BALROG_NORMAL;
        Object.assign(route,{getMinLevel:()=>50,getMaxLevel:()=>999,getMinSize:()=>3});
        const player={getId:()=>7,getName:()=>"member",getLevel:()=>150,getClient:()=>({getChannel:()=>2}),
            isAlive:()=>true,getEventInstance:()=>null};
        let leader=true, active, admitted=false, count=3, created=0, started=0,joined=0;
        const run={contains:()=>true,isLeader:()=>leader,isRegistering:()=>leader,isInProgress:()=>!leader,
            getMemberList:()=>({size:()=>count}),getLeader:()=>({getId:()=>5})};
        const em={getName:()=>key,getProperty:()=>"",setProperty(){},
            startInstance:x=>{assert.equal(x,run);started++;return true;},
            getInstance:n=>{
                assert.equal(n,easy?"BalrogEasy2":"Balrog2");
                return {isEventCleared:()=>false,getTimeLeft:()=>999,getLeaderId:()=>5,
                    getIntProperty:k=>(k==="canJoin"||k==="admitted_7"&&admitted)?1:0,
                    registerPlayer:p=>{assert.equal(p,player);joined++;}};
            }};
        const cm={getPlayer:()=>player,getExpedition:type=>type===route?active:null,
            getEventManager:n=>{assert.equal(n,key);return em;},
            createExpedition:type=>{assert.equal(type,route);created++;return 0;},
            sendSimple(){},sendOk(){},dispose(){}};
        const file=path.resolve(__dirname,"../../../"+locale+"/npc/1061014.js");
        const npc=new vm.Script(fs.readFileSync(file,"utf8"),{filename:file});
        function open(){
            const ctx=vm.createContext({cm,Java:{type:()=>types}});
            npc.runInContext(ctx);ctx.start();return n=>ctx.action(1,4,n);
        }
        open()(7);assert.equal(created,0);
        let click=open();click(choice);click(1);assert.equal(created,1);
        active=run;
        click=open();click(2);count=2;click(0);assert.equal(started,0);
        count=3;click=open();click(2);active={...run};click(0);assert.equal(started,0);
        active=run;click=open();click(2);click(0);assert.equal(started,1);
        leader=false;open();assert.equal(joined,0);admitted=true;open();assert.equal(joined,1);
    });
}
