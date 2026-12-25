// 试作阶段生产物资全部绑定工坊。扣款、产出、等级、重放检查及随机数均由 Java 处理。
var ws=Java.type("org.gms.server.artisan.ArtisanWorkshop");
var panels=["工坊总览","采集与加工","炼金","炼药与补给","锻造与镶嵌","回收与补差","主手升星"];
var where={9031001:3,9031002:1,9031003:4,9031004:4,9031005:2,9031007:5,9031008:0,
           9031010:1,9031011:5,9031012:6,9031013:1,9031014:2,9031015:0,9031016:0};
var s, choices, tab, phase, pending;
function link(k,label) {return "#L"+k+"##b"+label+"#k#l\r\n";}
function close(text) {
    phase=-1;
    if(text) cm.sendOk(text);
    cm.dispose();
}
function start() {
    tab=where[cm.getNpc()]||0;
    show();
}
function add(key,label,desc,boss) {
    var ix=choices.length;
    choices.push([key,label,desc,boss==null?-1:boss]);
    return link(100+ix,label);
}
function show() {
    phase=0;
    choices=[];
    s=ws.productionView(cm.getPlayer());
    if(!s || s.length!==34) {close("请在匠人街内、存活且不在活动时操作。");return;}
    var text="#e匠人街 · "+panels[tab]+"#n\r\n熟练 "+s[13]+"  "+(s[13]>=200?"普通配方已开":"普通配方需 200 熟练")+
        "\r\n体力 "+s[27]+"　工费 "+s[28]+" 万　远征印 "+s[30]+"\r\n";
    if(tab===0) {
        text+="每次勤务交单得 2 份采集凭证。在这里选择采矿或采药。消耗 1 生产体力得 1 熟练，工坊箱另给 10。\r\n";
        for(var j=1;j<panels.length;j++) text+=link(j,panels[j]);
        text+=link(10,"返回狩猎勤务、打造与追货");
    } else if(tab===1) {
        text+="采集凭证 "+s[0]+"　矿料 "+s[1]+"　草药 "+s[2]+"\r\n";
        text+=add("MINE","采矿 ×12","消耗 1 凭证，得 12 矿料。");
        text+=add("PICK","采药 ×15","消耗 1 凭证，得 15 草药。");
        text+=add("STAR_ORE","星石　已有 "+s[3],"矿料 3、工费 2 万。用于炼金，与升星用的星之石分开。");
        text+=add("MOON_ORE","月石　已有 "+s[4],"矿料 3、工费 2 万。");
        text+=add("DARK_ORE","黑暗水晶　已有 "+s[5],"矿料 2、工费 2 万。");
        text+=add("CRYSTAL_ORE","属性水晶　已有 "+s[12],"矿料 2、工费 2 万。");
    } else if(tab===2) {
        text+="星石 "+s[3]+"　月石 "+s[4]+"　黑暗水晶 "+s[5]+"　属性水晶 "+s[12]+"\r\n";
        text+=add("ALCHEMY","圣者之石　已有 "+s[14],"星石 2、体力 30、工费 5 万。");
        text+=add("BRAVERY","勇者之石　已有 "+s[15],"月石 2、体力 30、工费 5 万。");
        text+=add("IRON","普通精铁　已有 "+s[6],"熟练 200。星石、月石、黑暗水晶各 1，体力 40、工费 10 万。");
        text+=add("GLASS","低级空瓶 ×2　已有 "+s[7],"星石和月石各 1、体力 20、工费 2 万。");
        text+=add("JEWEL","一阶宝石 ×2　已有 "+s[11],"属性水晶和黑暗水晶各 1、体力 20、工费 5 万。");
    } else if(tab===3) {
        text+="草药 "+s[2]+"　空瓶 "+s[7]+"　仅在匠人街内服药\r\n";
        text+=add("RED","制作生命药丸 ×10","草药 10、体力 20、工费 2 万。");
        text+=add("BLUE","制作魔力药丸 ×10","草药 10、体力 20、工费 2 万。");
        text+=add("GRIND","低级研磨剂　已有 "+s[8],"熟练 200。空瓶 1、草药 5、体力 30、工费 5 万。");
        text+=add("DRINK_HP","服用生命药丸　剩 "+s[9],"消耗一粒恢复 2000 HP，不超过上限。");
        text+=add("DRINK_MP","服用魔力药丸　剩 "+s[10],"消耗一粒恢复 2000 MP，不超过上限。");
    } else if(tab===4) {
        text+="工坊绑定部位，换装保留，同部位仅生效一次。\r\n圣者 "+s[14]+"　勇者 "+s[15]+"　精铁 "+s[6]+"　研磨剂 "+s[8]+"\r\n";
        if(!s[21]) text+=add("PENDANT","学徒吊坠灌注","圣者之石 1、体力 70、工费 15 万。佩戴任一项链时四维 +1。");
        else text+="学徒吊坠已激活\r\n";
        if(!s[22]) text+=add("MASTER_RING","巨匠主戒灌注","熟练 200。勇者之石、精铁和低级研磨剂各 2，远征印 8、体力 100、工费 100 万。佩戴任一戒指时四维 +3。");
        else text+="巨匠主戒已激活\r\n";
        var n=s[20], g=Math.floor(n/4)+1;
        text+="主手 D"+s[31]+"　宝石 "+s[11]+"　水晶 "+s[12]+"\r\n";
        if(n<16) text+=add("SOCKET_UP","主手镶嵌 "+n+" → "+(n+1),"要求 D6。宝石 "+g+"、属性水晶 "+(1+Math.floor(n/2))+"、体力 20、工费 "+(5*g)+" 万。完成后总加成四维 +"+(n+2)+"，物攻 +"+g+" 或杖类魔攻 +"+(2*g)+"。");
        else text+="主手镶嵌已满级\r\n";
    } else if(tab===5) {
        text+="精铁 "+s[6]+"　矿料 "+s[1]+"\r\n";
        text+=add("RECYCLE","回收一块精铁","分解 1 精铁，得 3 份矿料。只处理工坊材料，不碰背包。");
        text+=add("BUY","补差矿料 ×2","工费 10 万。");
        var ledger=ws.view(cm.getPlayer());
        if(ledger && ledger.length===60) {
            var names=["阿卡伊勒","半半","皮埃尔","血腥女王","贝伦"];
            for(var i=0;i<5;i++) {
                var k=30+i*6;
                if(ledger[k+1]>1) text+=add("RETURN_MATERIAL",names[i]+" 专材 ×"+ledger[k+1],"交 1 多余专材换 10 万工费，至少保留 1 份。",i);
                if(ledger[k+2]>(ledger[k+4]?0:1)) text+=add("RETURN_PAPER",names[i]+" 图纸 ×"+ledger[k+2],"交 1 张账号共享图纸换 50 万工费。其他角色也将少一张可用图纸。",i);
            }
        }
    } else if(tab===6) {
        text+="当前主手 "+s[18]+" 星　星之石 "+s[29]+"\r\n周勤务第 3、6、9 单各得一颗。失败扣费，不降星，不碎装。\r\n";
        if(s[18]<10) text+=add("STAR_UP","尝试升到 "+(s[18]+1)+" 星","本次消耗星之石 "+s[25]+"、工费 "+s[26]+" 万。成功率 "+(s[19]+1>=s[24]?100:s[23])+"%，含本次最多再试 "+(s[24]-s[19])+" 次。成功增加四维 "+(s[18]<5?1:2)+(s[18]%2?"、物攻 1 或杖类魔攻 2":"")+"。");
        else text+="主手已达到 10 星。";
    }
    if(tab!==0) text+=link(0,"返回工坊总览");
    cm.sendSimple(text);
}
function action(mode,type,selection) {
    if(phase<0) return;
    if(mode!==1) {close();return;}
    if(phase===1) {
        phase=-1;
        if(type!==1) {close();return;}
        var result=String(ws.produce(cm.getPlayer(),pending[0],s[17],pending[3]));
        var tips={OK:"操作成功。",MISS:"本次未成功，已累计保底。原星级保留。",SHORT:"材料、熟练、体力、打造等级或工费不足。",LIMIT:"已到上限。",CHANGED:"库存有变化，请重新确认。",WRONG:"请检查主手、所在地图或当前生命与魔法值。",REFRESH:"已扣费并保存，请重新打开查看。"};
        close(tips[result]||"暂时无法完成操作，请先核对库存再重试。");
        return;
    }
    if(type!==4) {close();return;}
    if(tab===0 && selection===10) {close();cm.openNpc(9031000);return;}
    if((selection===0 && tab!==0)||(tab===0 && selection>=1 && selection<=6)) {tab=selection;show();return;}
    pending=choices[selection-100];
    if(!pending) {close();return;}
    phase=1;
    cm.sendYesNo("#e"+pending[1]+"#n\r\n"+pending[2]+"\r\n确定继续吗？");
}
