// 远古天际 QQ782772124
var 彩虹 ="#fEffect/ItemEff/1071085/effect/walk1/2#";
var 中条猫 ="#fUI/ChatBalloon/37/n#";
var 答题材料=4001126; //枫叶
var 答题材料所需数量=10;//
var 奖品1=2614000;
var 奖品1数量=10;
var 奖品2=2028074;
var 奖品2数量=1;
var 奖品3=2049401;
var 奖品3数量=3;
var 奖品4=4251201;
var 奖品4数量=5;
var status = 0;
var qChars = new Array (
    "Q1: 枫之谷中，从等级1到等级2需要多少经验值？#10#12#15#20#3",
    "Q1: 根据不同职业为了第1次转职所要求的能力，被不正确叙述的是哪一个？#战士 35 力量#飞侠 20 幸运#法师 20 智力#弓箭手 25 敏捷#2",
    "Q1: 被怪物攻击时特别的异常状态没有被正确说明的是哪一个？#虚弱 — 移动速度降低#封印 - 不能使用技能#黑暗 - 命中下降#诅咒 - 减少经验#1",
    "Q1: 根据不同职业的第1次转职必须条件 敏捷25 正确的是哪一个？#战士#弓箭手#法师#飞侠#2");
var qItems = new Array( "Q2: 下列怪物中，哪组怪物与打倒它所能得到的战利品是正确对应关系的？#大幽灵-幽灵头带#蝙蝠 — 蝙蝠翅膀#煤泥 - 粘糊糊的泡泡#猪 - 丝带#2",
    "Q2: 下列怪物中，哪组怪物与打倒它所能得到的战利品是不正确对应关系的？#缎带肥肥- 蝴蝶结#煤泥 - 煤泥泡沫#绿色蜗牛 - 绿色蜗牛壳#食人花——食人花的叶子#4",
    "Q2: 冒险岛中下列药品中，哪组药品与功效是正确对应关系的？#白色药水 - 回复 250 HP#超级药水 — HP400恢复#?红色药水 - 回复 100 HP#披萨 — HP400恢复#4",
    "Q2: 冒险岛中下列药品中，哪组药水可以回复HP50%MP50%？#特殊药水#超级药水#大西瓜#矿泉水#1",
    "Q2: 冒险岛中下列药品中，哪组药品与功效是不正确对应关系的？#蓝色药水 - 回复 100 MP#活力药水 - 回复 300 MP#清晨之露——3000MP恢复#红色药水 - 回复 50 HP#3");
var qMobs = new Array(  "Q3: 绿蘑菇、蓝水灵、斧木妖、三眼章鱼，哪个是等级最高的怪物？#绿蘑菇#三眼章鱼#蓝水灵#斧木妖#4",
    "Q3: 明珠港没有哪个怪物？#小石球#蜗牛#蓝蜗牛#蘑菇仔#1",
    "Q3: 去天空之城的船上会出现哪个怪物？#扎昆#蝙蝠魔#小石球#海龙王#2",
    "Q3: 在冰封雪域没有哪个怪物？#野狼#雪人#小雪球#黑鳄鱼#4",
    "Q3: 会飞的怪物是什么？#巫婆#天线宝宝#小雪球#小老鼠#1",
    "Q3: 你觉得你是猪吗?#我不是#我是#周杰论是#回答的才是猪#4",
    "Q3: 每次突破可以提升多少伤害?#1000#10000#100000#1000000#2");
var qQuests = new Array("Q4: 如果遇上骗子怎么办#骗回来#摆烂咯#举报给GM#告诉我妈妈#3",
    "Q4: 在这里抵用券能免费获取吗?#能#不能#不记得了#好像可以#1",
    "Q4: 初级强化石每天可以强化多少次?#5#10#20#不限制#2",
    "Q4: 本服叫什么名称?#彩虹岛#冒险岛#叽霸岛#浩浩岛#4",
    "Q4: 冒险岛是哪个公司代理的#腾讯#盛大#世纪天成#任天堂#2",
    "Q4: 本服经验倍数是多少?#10#100#20#30#1");
var qTowns = new Array( "Q5: 在我们这里 一个IP 可以创几个帐号#1个#3个#4个#5个#1",
    "Q5: 如果开外挂被发现的处理方式是??#锁7天#锁180天#永久封锁#不处理#3",
    "Q5: 扎昆是在哪里被召唤#扎昆祭坛#玩具城#天空之城#2水下世界#1",
    "Q5: 绿蜗牛的战利品为?#绳子#眼珠#绿蜗牛壳#煤炭#3",
    "Q5: 多少级可以进行三转?#30#40#60#70#4",
    "Q5: 本服的版本为?#Ver117#Ver72#Ver62#Ver79#4");
var correctAnswer = 0;

function start() {
	if (cm.getBossLog("每日答题")!= 0) {
		cm.sendOk("#h #,你今天已经答过题了，明天再来吧.");
		cm.dispose();
	}
    if (cm.getBossLog("每日答题") <= 0) {
        cm.sendNext("   \t\t"+彩虹+"  #e#d 每日答题官 #k#n  #r  "+彩虹+"#b#k#n\r\r\n#d                 努力做一个优质的学霸\r\n\r\n"+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n\r\n#d 你好啊#e#r#h ##k#n, #d我是每日答题官.\r\n 我会给你出5个问题，#r每次答对#d我会给你一些奖励\r\n #r全部答对#d的话，我就把我的#r珍藏#d送给你\r\n\r\n"+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"");
    }
}

function action(mode, type, selection) {
    if (mode == -1)
        cm.dispose();
    else {
        if (mode == 0) {
            cm.sendOk("下次再见.");
            cm.dispose();
            return;
        }
        if (mode == 1)
            status++;
        else
            status--;
        if (status == 1)
            cm.sendNextPrev("#d每次答题需要消耗#b10个#z4001126##k \r\n#d我将会让你试着回答#r5个问题,\r\n#d若您#r5个#d问题#r都答对#d您将以下奖励\r\n#v2614000# #v2028074# #v2049401# #v4251201#");
        else if (status == 2) {
            if (!cm.haveItem(答题材料)) {
                cm.sendOk("#h #, 你没有 #b#v"+答题材料+"##k");
                cm.dispose();
            } else {
                cm.gainItem(答题材料, -答题材料所需数量);
                cm.sendSimple("测验开始 #b接受挑战吧!#k.\r\n\r\n" + getQuestion(qChars[Math.floor(Math.random() * qChars.length)]));
                status = 2;
            }
        } else if (status == 3) {
            if (selection == correctAnswer)
                cm.sendOk("#h # 你答对了.\n准备答下一题??");
            else {
                cm.sendOk("你答错了的答案!.\r\n很抱歉你必须在给我10个 #b#v"+答题材料+"##k 才可以再挑战!");
                cm.dispose();
            }
        } else if (status == 4)
            cm.sendSimple("测验开始 #b接受挑战吧!#k.\r\n\r\n" + getQuestion(qItems[Math.floor(Math.random() * qItems.length)]));
        else if (status == 5) {
            if (selection == correctAnswer)
                cm.sendOk("#h # 你答对了.\n准备答下一题??");
            else {
                cm.sendOk("你答错了的答案!.\r\n很抱歉你必须在给我10个 #b#v"+答题材料+"##k 才可以再挑战!");
                cm.dispose();
            }
        } else if (status == 6) {
            cm.sendSimple("测验开始 #b接受挑战吧!#k.\r\n\r\n" + getQuestion(qMobs[Math.floor(Math.random() * qMobs.length)]));
            status = 6;
        } else if (status == 7) {
            if (selection == correctAnswer)
                cm.sendOk("#h # 你答对了.\n准备答下一题??");
            else {
                cm.sendOk("你答错了的答案!.\r\n很抱歉你必须在给我10个 #b#v"+答题材料+"##k 才可以再挑战!");
                cm.dispose();
            }
        } else if (status == 8)
            cm.sendSimple("测验开始 #b接受挑战吧!#k.\r\n\r\n" + getQuestion(qQuests[Math.floor(Math.random() * qQuests.length)]));
        else if (status == 9) {
            if (selection == correctAnswer) {
                cm.sendOk("#h # 你答对了.\n准备答下一题??");
                status = 9;
            } else {
                cm.sendOk("你答错了的答案!.\r\n很抱歉你必须在给我10个 #b#v"+答题材料+"##k 才可以再挑战!");
                cm.dispose();
            }
        } else if (status == 10) {
            cm.sendSimple("最后一个问题.\r\n测验开始 #b接受挑战吧!#k.\r\n\r\n" + getQuestion(qTowns[Math.floor(Math.random() * qTowns.length)]));
            status = 10;
        } else if (status == 11) {
            if (selection == correctAnswer) {
                cm.gainItem(奖品1, 奖品1数量);
				cm.gainItem(奖品2, 奖品2数量);
				cm.gainItem(奖品3, 奖品3数量);
				cm.gainItem(奖品4, 奖品4数量);
				cm.setBossLog("每日答题");
                cm.sendOk("666,你太强了,奖励收好!.");
                cm.dispose();
            } else {
                cm.sendOk("太可惜了,差一题就可以通关了!! 多多加油><.\r\n很抱歉你必须在给我10个 #b#v"+答题材料+"##k 才可以再挑战!");
                cm.dispose();
            }
        }
    }
}
function getQuestion(qSet){
    var q = qSet.split("#");
    var qLine = q[0] + "\r\n\r\n#L0#" + q[1] + "#l\r\n#L1#" + q[2] + "#l\r\n#L2#" + q[3] + "#l\r\n#L3#" + q[4] + "#l";
    correctAnswer = parseInt(q[5],10);
    correctAnswer--;
    return qLine;
}