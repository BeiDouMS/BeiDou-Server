const {test} = require("node:test");
const assert = require("node:assert/strict");
const vm = require("node:vm");
const fs = require("node:fs");
const path = require("node:path");

for (const [mode, fieldId, bodyId] of [["",105100300,8830000],["_Easy",105100400,8830007]]) {
    const filename=path.resolve(__dirname, "../../../scripts-zh-CN/event/BalrogBattle"+mode+".js");
    const script=new vm.Script(fs.readFileSync(filename, "utf8"), {filename});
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
