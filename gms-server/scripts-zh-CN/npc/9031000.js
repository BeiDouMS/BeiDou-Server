// 匠人街 910001000。@artisan 共用此入口。操作在确认后交给服务端重新核价。
var workshop = Java.type("org.gms.server.artisan.ArtisanWorkshop");
var targets = [
    ["H04 阿卡伊勒","胡须","支配者吊坠","任一项链槽（只算一次）",12,6],
    ["H11 半半","怀表齿片","鲁塔上衣","上衣或套服",8,8],
    ["H12 皮埃尔","小丑布片","鲁塔裤装","下装或套服",8,8],
    ["H13 血腥女王","王冠饰片","鲁塔职业帽","帽子",8,8],
    ["H14 贝伦","龙牙","法弗纳武器","主手",8,8]
];
var stages = ["起步","W01 宝石","W02 铂金","W02a 紫金枫叶","W02b 传说","W03 革命",
    "W04 寻宝","W04a 皇家","W04b 女皇","W05 巨匠","W06 埃苏","W07 神秘"];
var state, phase, pending, expected;

function link(id, label) { return "#L"+id+"##b"+label+"#k#l\r\n"; }
function end(text) {
    phase = "end";
    if (text) cm.sendOk(text);
    cm.dispose();
}
function start() {
    phase = "home";
    pending = 0;
    expected = -1;
    state = workshop.view(cm.getPlayer());
    if (!state || state.length !== 60) {
        end("工坊暂不可用。请先退出活动、复活后再来。");
        return;
    }
    var s = state;
    var picked = s[14] ? targets[s[14]-1][0] : "未选";
    cm.sendSimple("#e匠人街 · 试作工坊#n　　#b"+stages[s[1]]+"　D"+s[0]+"#k\r\n"+
        "日活 "+s[2]+"/100　今日勤务 "+s[3]+"/2　周勤务 "+s[4]+"/10\r\n"+
        "周箱 "+s[5]+"/5　体力 "+s[12]+"/900　工费 "+s[8]+" 万\r\n"+
        "邮票 "+s[6]+"　枫叶 "+s[7]+"　升级石 "+s[9]+"　锻造石 "+s[10]+"\r\n"+
        "远征印 "+s[11]+"　星之石 "+s[15]+"　追货 "+picked+"\r\n\r\n"+
        link(s[13]<0 ? 1 : 2, s[13]<0 ? "接取狩猎勤务" : "狩猎勤务　"+s[13]+"/60　交单")+
        (s[13]===60 && s[26]<2 ? link(16,"改交后勤合同　远征印 1　周合同 "+s[26]+"/2") : "")+
        link(3,"主手打造　D 等级")+link(4,"主手进阶　W 系列")+
        link(20,"首领追货、保底与图纸灌注")+link(21,"材料来源和部位效果")+
        link(25,"首领大厅 · 条件、次数、掉落与追货")+link(26,"灵魂收藏")+link(27,"属性解锁、附魔与增幅")+
        (cm.getPlayer().getMapId()===910001000
          ? link(22,"采集、炼制、锻造、回收与主手升星")+link(24,"离开匠人街")
          : link(23,"从普通城镇前往匠人街")));
}
function confirm(op, text) {
    pending = op;
    phase = "confirm";
    cm.sendYesNo(text+"\r\n\r\n确定继续吗？");
}
function action(mode,type,selection) {
    if (phase==="end") return;
    if (mode!==1) { end(); return; }
    var s=state, i, k, h, text;
    if (phase==="confirm") {
        if (type!==1) { end(); return; }
        phase="end";
        var r=String(workshop.act(cm.getPlayer(),pending,expected));
        var messages={
            OK:"已登记。输入 @artisan 可随时查看。",
            WRONG:"请先装备主手，并在副本外操作。",
            LIMIT:"已经达到上限，或本周该家族已经追货。",
            SHORT:"尚未满足等级、勤务、材料或体力条件。未扣除材料。",
            CHANGED:"预览后阶段发生变化，请重新打开工坊。",
            DUTY:"勤务已结算。日活首次达到 60 时自动开箱，每周最多五箱。",
            FORGED:"主手打造完成，换同部位装备仍保留。",
            ATTUNED:"进阶完成。新档替换旧档加值，原装备保留。",
            LEARNED:"图纸已灌注。穿上对应部位装备时四维各增加 2。",
            REFRESH:"制作已保存。请重登刷新属性，无需重复制作。",
            ERROR:"账本暂不可用，请稍后重新打开确认进度。"
        };
        end(messages[r] || messages.ERROR);
        return;
    }
    if (type!==4) { end(); return; }
    if (phase==="home") {
        if (selection===27) {
            end(); cm.openNpc(9031000,"xy083_element");
        } else if (selection===25) {
            end(); cm.openNpc(9031006);
        } else if (selection===26) {
            end(); cm.openNpc(9031009);
        } else if (selection===22 && cm.getPlayer().getMapId()===910001000) {
            end(); cm.openNpc(9031000,"ArtisanStreet");
        } else if (selection===23) {
            if (!workshop.depart(cm.getPlayer())) { end("请回普通城镇再前往匠人街。"); return; }
            end(); cm.warp(910001000,"sp");
        } else if (selection===24 && cm.getPlayer().getMapId()===910001000 && cm.getPlayer().getEventInstance()==null) {
            var town=cm.getPlayer().getArtisan().streetReturn();
            end(); cm.warp(town,0);
        } else if (selection===1 && s[13]<0) {
            confirm(1,"击杀 60 只普通怪，等级不低于自身减 20，门槛最高为 120 级。按最高伤害归属，副本和首领除外。\r\n在当前频道完成并交单。未交计数重登、换线或凌晨 4 点重置。");
        } else if (selection===2 && s[13]===60) {
            confirm(2,"领取升级石 2、锻造石 1、邮票 2、枫叶 35 和工费 12 万。当天首次狩猎加勤务合计 60 活跃。");
        } else if (selection===16 && s[13]===60 && s[26]<2) {
            confirm(16,"消耗本次 60 只狩猎记录，换 1 远征印。本次不计勤务和活跃。与定向首领共用每周两个合同名额。");
        } else if (selection===3 && s[0]<6) {
            expected=s[0];
            confirm(3,"主手打造到 D"+(s[0]+1)+"\r\n需自选邮票 "+s[16]+"、枫叶 "+s[17]+"、工费 "+s[18]+" 万。\r\n本次四维各 +"+[1,1,2,3,4,5][s[0]]+"，血蓝各 +"+[0,10,20,30,50,50][s[0]]+(s[0]>=4?"，物攻 +2 或杖类魔攻 +4":"")+"。");
        } else if (selection===4 && s[1]<11) {
            expected=s[1];
            confirm(4,stages[s[1]+1]+"　需 "+s[19]+" 级\r\n升级石 "+s[20]+"、锻造石 "+s[21]+"、远征印 "+s[22]+"、工费 "+s[23]+" 万、体力 "+s[24]+"。\r\n基础值增幅 "+(s[25]/10)+"%，试作以物攻 120 或杖类魔攻 150 为基准，向下取整，至少加 1。");
        } else if (selection===20) {
            phase="list";
            text="进场前指定目标。阿卡与鲁塔各限每周一次，四王共享一次。原掉落照旧。\r\n";
            for (i=0;i<5;i++) {
                h=targets[i]; k=30+6*i;
                text+=link(30+i,h[0]+"　"+(s[k+3]?"本周已追":s[k+5]?"今日已结":s[14]===i+1?"已选":"查看")+"　"+s[k]+"/"+h[5]);
            }
            cm.sendSimple(text+link(5,"取消本次指定")+link(99,"返回"));
        } else if (selection===21) {
            end("工坊物资账号共享，工费只在工坊使用。每单勤务增加 2 份采集凭证。每日 4 点恢复 300 体力，上限 900。周一 4 点重置周限。\r\n"+
                "每日 60 活跃自动开一箱，得升级石 4、锻造石 2、邮票 4、枫叶 40、工费 30 万。周勤务第 3、6、9 次另得星之石。\r\n"+
                "五场首领每目标每天首次有效胜利可抵勤务。定向胜利固定专材 1，再抽图纸。每周两份合同，定向自动领 2 印，或交 60 只额外狩猎记录领 1 印。已交 "+s[26]+"/2。\r\n"+
                "实战需在场达六成。满 30 秒时前后半段都要伤害首领或有效治疗队友。结算时须在场。\r\n"+
                "W、D 与灌注跟角色部位走，卸下失效。试作期开放全部工序，工费和材料独立于背包。");
        } else end("请查看当前进度，达到上限后无法继续。");
    } else if (phase==="list") {
        if (selection===99) { start(); return; }
        if (selection===5) { confirm(5,"清除指定目标，各首领保底分别保留。"); return; }
        if (selection<30 || selection>34) { end(); return; }
        i=selection-30; h=targets[i]; k=30+6*i;
        pending=i;
        phase="item";
        cm.sendSimple("#e"+h[0]+"#n\r\n"+h[1]+" "+s[k+1]+"　"+h[2]+"图纸 "+s[k+2]+"\r\n"+
            "概率 "+h[4]+"%，最多再追 "+(h[5]-s[k])+" 次必得。掉落后计数归零。\r\n"+
            (s[k+3]?"本周家族已追货。\r\n":s[k+5]?"今日已结，请在次日凌晨 4 点后追货。\r\n":link(6+i,"指定追货"))+
            (s[k+4]?"该角色已灌注。\r\n":link(11+i,"灌注"+h[3]+"　四维各 +2"))+link(99,"返回"));
    } else if (phase==="item") {
        if (selection===99) { start(); return; }
        i=pending; h=targets[i];
        if (selection===6+i && !s[30+6*i+3] && !s[30+6*i+5]) confirm(selection,"改为追货 "+h[0]+"，仅下次有效胜利结算。");
        else if (selection===11+i) confirm(selection,"消耗本目标图纸和专材各 1、体力 50，永久灌注本角色"+h[3]+"。");
        else end();
    } else end();
}
