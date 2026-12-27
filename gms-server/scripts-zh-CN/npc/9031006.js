// 9031000 → 25。组队与传送分别确认。报名、扣次、掉落与追货均由原服务端处理。
var hall = Java.type("org.gms.server.artisan.ArtisanBossHall");
var workshop = Java.type("org.gms.server.artisan.ArtisanWorkshop");
var phase, group, selected, actions, page, items;
var groups = ["经典远征", "经典组队战", "时空与鲁塔", "尚未开放"];
// v1.3 的推荐等级不覆盖 S9 的原生准入条件。
var recommended = {BALROG_EASY:50,BALROG_NORMAL:50,LATANICA:65,PAPULATUS:80,ZAKUM:100,SCARGA:105,HORNTAIL:130,PINKBEAN:150};
var rows = [
    ["BALROG_NORMAL",0,"B01 巨魔蝙蝠怪","普通","蝙蝠怪之墓前找 #p1061014# 报名。"],
    ["ZAKUM",0,"B04 扎昆","普通","先过祭坛门。任务 100200 已接或完成，100201 已完成，携带 #t4001017#。进门后找 #p2030013#。"],
    ["HORNTAIL",0,"B08 暗黑龙王","普通","从龙穴外找 #p2081005#，需变身或 #t4001086#。通过洞穴试炼后找 #p2083004#。"],
    ["PINKBEAN",0,"B09 品克缤","普通","到遗忘的黄昏找 #p2141001# 报名，按原战场顺序击破神像。"],
    ["SCARGA",0,"B05/B06 暴力熊与心疤狮王","联合战","队长带 #t4032246#，在主题公园找 #p9270047# 报名。"],
    ["PAPULATUS",1,"B03 帕普拉图斯","普通","到时间通道，由队长从钟楼门进入。任务 6361 至 6363 进行期间，入口可能转往剧情。"],
    ["LATANICA",1,"B02 幽灵船长","普通","携带 #t4000381#，在幽灵船由队长从船长室入口发起。"],
    ["AKAYRUM",2,"H04 阿卡伊勒","普通","到时间神殿，走黑暗祭坛的正式远征入口。","胡须","支配者吊坠"],
    ["VONBON",2,"H11 半半","普通","世界树第一扇门。任务 30009 进行中会先进入剧情。","怀表齿片","鲁塔上衣"],
    ["PIERRE",2,"H12 皮埃尔","普通","世界树第二扇门。任务 30010 进行中会先进入剧情。","小丑布片","鲁塔裤装"],
    ["CQ",2,"H13 血腥女王","普通","世界树第三扇门。任务 30011 进行中会先进入剧情。","王冠饰片","鲁塔职业帽"],
    ["VELLUM",2,"H14 贝伦","普通","世界树第四扇门。任务 30012 进行中会先进入剧情。","龙牙","法弗纳武器"],
    ["BALROG_EASY",0,"B01 巨魔蝙蝠怪","简单","蝙蝠怪之墓前找 #p1061014#，选择简单难度。"],
    ["",3,"扎昆、暗黑龙王","混沌","当前仅有远征类型，缺独立战场与报名入口。"],
    ["",3,"B07 克雷塞尔、独立狮王","普通","缺正式报名路径。可到经典远征参加主题公园联合战。"],
    ["",3,"H16 戴米安","普通","战斗阶段与结算尚未接通，暂不接受报名。"],
    ["",3,"希纳斯","普通","还没有可用的正式远征类型。"],
    ["",3,"鲁塔四王","混沌","目前仅开放普通难度。"]
];

function menu(next) {
    phase = next;
    actions = {};
}
function link(id, text) {
    actions[id] = true;
    return "#L"+id+"##b"+text+"#k#l\r\n";
}
function end(text) {
    phase = "end";
    if (text) cm.sendOk(text);
    cm.dispose();
}
function start() {
    menu("home");
    group = -1;
    selected = -1;
    page = 0;
    items = [];
    var s = "#e匠人街 · 首领大厅#n\r\n查看挑战条件和战利品。前往入口不扣挑战次数。\r\n";
    for (var i=0; i<groups.length; i++) s += link(10+i,groups[i]);
    if (street(cm.getPlayer())) {
        s += "\r\n"+link(1,"快速前往时间神殿 · 140 级")+link(2,"快速前往世界树 · 125 级");
    } else s += "\r\n#d当前可查看攻略、掉落与记录。前往报名处请先回匠人街。#k\r\n";
    cm.sendSimple(s+link(5,"我的匹配与队伍")+link(3,"查询古树钥匙与追货资格")+link(4,"返回工坊"));
}
function list() {
    menu("list");
    var s = "#e"+groups[group]+"#n\r\n";
    for (var i=0; i<rows.length; i++) {
        var row = rows[i];
        if (row[1] === group) s += link(100+i,row[2]+"　"+row[3]);
    }
    cm.sendSimple(s+link(99,"返回首领大厅"));
}
function hasKey(p) {
    var status = p.getQuestStatus(30027);
    return status === 1 || status === 2;
}
function street(p) {
    return p.getMapId() === 910001000 && p.isAlive() && p.getEventInstance() == null;
}
function quick(id) {
    // 保留原向导的公共大厅快捷入口，不可进入候战房或战斗房。
    var p = cm.getPlayer();
    if (!street(p)) { end("请先回到匠人街，复活并退出活动后再出发。"); return; }
    if (id === 1 && p.getLevel() >= 140) {
        end(); cm.warp(272030300,"sp");
    } else if (id === 2 && p.getLevel() >= 125 && hasKey(p)) {
        end(); cm.warp(105200000,"sp");
    } else end("请确认等级和古树钥匙任务资格。");
}
function allowance(a) {
    if (a[3] === -2) return "队长门独立准入，不使用远征日限。";
    if (a[3] === -1) return "远征日限总开关已关闭。";
    if (a[3] === 0) return "当前远征未设日限。";
    return "今日剩余 "+a[4]+" / "+a[3]+" 次，服务器零点重置。";
}
function progress(a,row,ledger) {
    if (!ledger || ledger.length !== 60) return "工坊记录暂不可用。\r\n";
    var k = 30+6*(a[6]-1);
    return "本日有效首胜 "+(ledger[k+5]?"已结算":"未结算")+"　追货 "+
        (ledger[k+3]?"本周已结算":ledger[14]===a[6]?"已指定":"未指定")+"\r\n"+
        row[5]+" ×"+ledger[k+1]+"　"+row[6]+"图纸 ×"+ledger[k+2]+
        (ledger[k+4]?"　已灌注":"")+"\r\n"+
        "追货图纸 "+a[7]+"%　保底 "+ledger[k]+" / "+a[8]+"\r\n";
}
function detail(note) {
    var row = rows[selected], p = cm.getPlayer();
    menu("detail");
    var s = "#e"+row[2]+" · "+row[3]+"#n\r\n"+(note?"#r"+note+"#k\r\n":"");
    if (!row[0]) { cm.sendSimple(s+"暂未开放。"+row[4]+"\r\n"+link(98,"返回列表")); return; }
    var a = hall.inspect(p,row[0]);
    if (!a || a.length!==9) { end("无法读取报名条件，请退出活动并重新打开大厅。"); return; }
    s += a[0]+" 级起　"+a[1]+" 至 "+a[2]+" 人"+
        (recommended[row[0]]?"　建议 "+recommended[row[0]]+" 级":"")+"\r\n"+allowance(a)+"\r\n"+row[4]+"\r\n";
    var reason = "";
    if (!a[5]) reason = "本频道未开放该战场。";
    else if (p.getLevel()<a[0]) reason = "等级不足。";
    else if (a[6]>1 && !hasKey(p)) reason = "请先接取古树钥匙任务 30027。";
    else if (a[3]>0 && a[4]===0) reason = "今日次数已用完。";
    else if (!street(p)) reason = "请回匠人街再出发。";
    if (reason) s += "#r"+reason+"#k\r\n";
    if (a[6]) {
        var ledger = workshop.view(p), k = 30+6*(a[6]-1);
        s += progress(a,row,ledger);
        if (!reason && ledger && ledger.length===60 && !ledger[k+3] && !ledger[k+5] && ledger[14]!==a[6]) {
            s += link(41,"指定追货 · "+row[5]);
        }
    }
    if (!reason) s += link(45,"组队招募与自动匹配")+link(40,"前往原入口，由原规则核验报名");
    s += link(42,"查看常规掉落");
    if (a[3]!==-2) s += link(43,"我的远征记录");
    if (a[6]) s += link(44,"追货、合同与首胜规则");
    cm.sendSimple(s+link(98,"返回列表"));
}
function loot() {
    menu("loot");
    var s = "#e"+rows[selected][2]+" · 常规掉落#n\r\n";
    var code = rows[selected][0];
    if (rows[selected][1] === 2 || code === "ZAKUM" || code === "PINKBEAN")
        s += "本首领额外掉落每日限一次机会，凌晨 4 点重置。分配按该场首领的共享、独立或混合配置执行。\r\n";
    if (code === "PIERRE" || code === "CQ")
        s += "含战后宝箱。击败首领后记得击破宝箱。\r\n";
    if (!items.length) s += "没有可展示的常规掉落数据。请查看工坊追货及原副本奖励。\r\n";
    else {
        s += "第 "+(page+1)+" / "+Math.ceil(items.length/8)+" 页。不含任务和全局掉落。\r\n";
        for (var i=page*8; i<Math.min(items.length,page*8+8); i++) s += "· #t"+items[i]+"#\r\n";
    }
    if (page>0) s += link(46,"上一页");
    if ((page+1)*8<items.length) s += link(47,"下一页");
    cm.sendSimple(s+link(97,"返回首领详情"));
}
function records() {
    menu("records");
    var s = "#e"+rows[selected][2]+" · 本角色最近记录#n\r\n";
    var labels = {JOIN:"参与远征",KILL:"击杀记录",ENTER:"进入",EXIT:"离场",TIMEOUT:"超时",FAIL:"失败",LEAVE:"退出"};
    var recent = hall.history(cm.getPlayer(),rows[selected][0]);
    if (!recent.length) s += "暂无个人记录。\r\n";
    for (var i=0; i<recent.length; i++) {
        var fields = String(recent[i]).split("|");
        if (fields.length===3 && labels[fields[0]]) s += fields[1]+"　频道 "+fields[2]+"　"+labels[fields[0]]+"\r\n";
    }
    cm.sendSimple(s+"击破首个部件并不代表通关，首胜以工坊结算为准。\r\n"+
        link(97,"刷新并返回详情"));
}
var matchTicket=0, matchPage=0, offers=[], leavePartyId=0;
function matchApi() { return Java.type("org.gms.server.artisan.ArtisanBossMatch"); }
function matchName(value) {
    return String(value).replace(/[#\x00-\x1f]/g, "");
}
function matchNotice(value) {
    var labels={WAITING:"已登记。可关闭对话，稍后从大厅打开“我的匹配”。",
        PAIRED:"双方都确认后才会组队。",CONFIRMED:"已确认，请等对方回应。",
        CANCELLED:"已退出匹配。原队伍保持不变。",JOINED:"组队成功。队长可继续招人，成员自行前往原入口报名。",
        CHANGED:"组队未完成。若已建立队伍，可继续招募或主动离队。",STALE:"预约已变化或超时，请重新选择。",
        GATE:"请复核全队等级、任务、道具、剩余次数、频道入口及队伍空位。",
        BUSY:"请确认全队在本频道匠人街，且已退出其他活动、交易和匹配。加入他人时须未组队。"};
    return labels[String(value)] || "暂不可用，请稍后再试。";
}
function matchTitle(code) {
    for (var i=0;i<rows.length;i++) if (rows[i][0]===String(code)) return rows[i][2]+" · "+rows[i][3];
    return "";
}
function matchScreen(note, mine) {
    var p=cm.getPlayer(), api=matchApi(), state=api.status(p);
    menu("match");
    matchTicket=0;
    offers=[];
    var s="#e首领组队 · 本频道#n\r\n"+(note?"#d"+note+"#k\r\n":"");
    if (state.length) {
        matchTicket=Number(state[2]);
        s+=matchTitle(state[1])+"　剩余 "+state[3]+" 秒\r\n"+
            (String(state[0])==="APPLY"?"正在等待符合条件的队长。\r\n":
            "队长 "+matchName(state[4])+"　Lv."+state[5]+"　"+state[6]+"/6 人\r\n");
        if (state[7]) {
            s+="申请人 "+matchName(state[7])+"　Lv."+state[8]+"\r\n";
            if (String(state[0])==="PAIR") {
                s+=String(state[9])==="1"?"对方已确认。\r\n":"等待双方确认。\r\n";
                s+=link(53,"确认与对方组队");
            } else s+=String(state[0])==="COMMIT"?"正在组队，请稍候。\r\n":"已确认，等待对方。\r\n";
        } else if (String(state[0])!=="APPLY") s+=String(state[0])==="AUTO"?"正在自动匹配。\r\n":"正在公开招募。\r\n";
        s+=link(52,"刷新状态");
        if (String(state[0])!=="COMMIT") s+=link(54,"撤销匹配 · 不解散队伍");
    } else if (api.reserved(p)) {
        s+="你的队长正在招募。请联系队长取消，或通过组队栏离队。\r\n";
    } else {
        if (mine || selected<0) s+="没有等待中的匹配。可从首领详情发起。\r\n";
        else if (street(p)) {
            var code=rows[selected][0];
            s+=matchTitle(code)+"\r\n";
            if (!p.getParty() || p.isPartyLeader()) {
                s+="3 分钟内寻找一名队友，配对后 30 秒内双方确认。\r\n";
                s+=link(50,"发布招募 · 我当队长")+link(51,"自动匹配 · 接受分配队长");
                if (!p.getParty()) {
                    offers=api.browse(p,code);
                    if (matchPage*4>=offers.length) matchPage=0;
                    if (!offers.length) s+="暂无公开队伍。\r\n";
                    for(var i=matchPage*4;i<Math.min(offers.length,matchPage*4+4);i++) {
                        var team=offers[i];
                        s+=link(200+i%4,"申请加入 "+matchName(team[4])+"　Lv."+team[5]+"　"+team[6]+"/6");
                    }
                    if(matchPage>0) s+=link(55,"上一页");
                    if((matchPage+1)*4<offers.length) s+=link(56,"下一页");
                }
                s+=link(52,"刷新招募");
            } else s+="已有队伍，请由队长继续招募。\r\n";
        } else s+="组队请先回到匠人街。\r\n";
        if (p.getParty() && street(p)) s+=link(57,"离开当前队伍");
    }
    s+="仅组队，不传送、不报名、不扣次。离开匠人街、换线或队伍改变将撤销匹配。\r\n";
    if(selected>=0) s+=link(97,"返回首领详情");
    cm.sendSimple(s+link(99,"返回大厅"));
}
function matchAction(key) {
    var p=cm.getPlayer(), api=matchApi();
    if (key===57) {
        if(!p.getParty()) { matchScreen("",true);return; }
        leavePartyId=p.getParty().getId();
        phase="leave";
        cm.sendYesNo("确定退出当前队伍吗？队长离开后将移交队长，单人队伍将解散。");
        return;
    }
    if (key===55 || key===56) matchPage+=key===55?-1:1;
    var result="";
    if (key===53 || key===54) {
        result=matchNotice(key===53?api.confirm(p,matchTicket):api.cancel(p,matchTicket));
    } else if(key===50 || key===51 || key>=200) {
        var mode=key===50?"POST":key===51?"AUTO":"JOIN";
        var id=mode==="JOIN"?Number(offers[matchPage*4+key-200][2]):0;
        var text=Java.to(["首领已配对。请在 30 秒内刷新大厅或打开 @artisan boss → 我的匹配并确认。",
            "匹配已结束。已成立的队伍会保留，可继续招募或主动离队。",
            "首领组队成功。请自行前往原入口报名。",
            "对方已确认。请刷新首领大厅或打开 @artisan boss → 我的匹配。"],"java.lang.String[]");
        result=matchNotice(api.request(p,rows[selected][0],mode,id,text));
    }
    matchScreen(result,selected<0);
}
function action(mode,type,selection) {
    if (phase==="end") return;
    if (mode!==1) { end(); return; }
    try {
        if (phase==="leave") {
            phase="end";
            if(type!==1) { end();return; }
            end(matchApi().leave(cm.getPlayer(),leavePartyId)?"已退出队伍。":"队伍或活动已改变，请重新确认。");
            return;
        }
        if (phase==="travel" || phase==="hunt") {
            var travel = phase==="travel";
            phase="end";
            if (type!==1) { end(); return; }
            var p=cm.getPlayer(), row=rows[selected];
            if (!street(p)) { end("角色状态或所在地图已改变。"); return; }
            var destination=hall.destination(p,row[0]);
            if (destination<=0) { end("入口未开放，或准入条件和剩余次数已变化。未发起挑战。"); return; }
            if (travel) {
                end(); cm.warp(destination,0);
            } else {
                var a=hall.inspect(p,row[0]);
                if (a.length!==9 || a[6]<1 || a[6]>5) { end("此战场无法指定追货。"); return; }
                var result=String(workshop.act(p,5+a[6],-1));
                detail(result==="OK"?"已指定追货。":"未能指定，请核对本周追货与今日首胜记录。");
            }
            return;
        }
        if (type!==4 || !actions[selection]) { end(); return; }
        if (selection===99) { start(); return; }
        if (phase==="home") {
            if (selection===5) { matchScreen("",true); return; }
            if (selection===1 || selection===2) { quick(selection); return; }
            if (selection===3) {
                menu("info");
                cm.sendSimple("任务 30027　"+(hasKey(cm.getPlayer())?"已取得资格":"未接取")+
                    "\r\n125 级并完成 30013 后找 #p1064004# 接取古树钥匙任务。接取或完成均有效，无需重复消耗钥匙。"+
                    "\r\n先完成进行中的剧情战，正式远征才计算追货。\r\n"+link(99,"返回大厅"));
                return;
            }
            if (selection===4) { end(); cm.openNpc(9031000); return; }
            group=selection-10;
            list(); return;
        }
        if (selection===98) { list(); return; }
        if (selection===97) { detail(""); return; }
        if (phase==="match") { matchAction(selection);return; }
        if (phase==="list") { selected=selection-100; detail(""); return; }
        if (phase==="loot") { page += selection===46 ? -1 : 1; loot(); return; }
        if (phase!=="detail") { end(); return; }
        if (selection===40 || selection===41) {
            phase=selection===40?"travel":"hunt";
            cm.sendYesNo(rows[selected][2]+(selection===40?
                "\r\n仅将本人送至原入口，不会替队伍报名或扣次。确定出发吗？":
                "\r\n覆盖原追货目标。入场前指定，本次有效首胜结算。确定指定吗？"));
        } else if (selection===45) {
            matchPage=0;
            matchScreen("",false);
        } else if (selection===42) {
            items=hall.drops(rows[selected][0]);
            page=0;
            loot();
        } else if (selection===43) records();
        else if (selection===44) {
            menu("rules");
            cm.sendSimple("每日 4 点重置工坊首胜。周一 4 点重置追货，阿卡伊勒每周一次，鲁塔四王共享一次。\r\n"+
                "入场前先指定。每目标当天首场有效胜利可抵勤务。追货结算必得 1 份专材，另抽图纸。每周最多两份合同，有余量时追货另得 2 印。\r\n"+
                "在场至少六成并留到结算。满 30 秒的战斗，前后半段均需伤害首领或有效治疗队友。\r\n"+link(97,"返回详情"));
        } else end();
    } catch (err) {
        end("首领记录或入口暂不可用，请重新打开大厅核对进度。");
    }
}
