var 正在进行中 = "#fUI/UIWindow/Quest/Tab/enabled/1#";
var 完成 = "#fUI/UIWindow/Quest/Tab/enabled/2#";
var 正在进行中蓝 = "#fUI/UIWindow/MonsterCarnival/icon1#";
var 完成红 = "#fUI/UIWindow/MonsterCarnival/icon0#";
var 爱心 = "#fEffect/CharacterEff/1022223/4/0#";
var 红色箭头 = "#fUI/UIWindow/Quest/icon6/7#";
var 正方形 = "#fUI/UIWindow/Quest/icon3/6#";
var 蓝色箭头 = "#fUI/UIWindow/Quest/icon2/7#";
var 蓝色角点 = "#fUI/UIWindow.img/PvP/Scroll/enabled/next2#";
var 正在进行中 = "#fUI/UIWindow/Quest/Tab/enabled/1#";
var 完成 = "#fUI/UIWindow/Quest/Tab/enabled/2#";
var 正在进行中蓝 = "#fUI/UIWindow/MonsterCarnival/icon1#";
var 完成红 = "#fUI/UIWindow/MonsterCarnival/icon0#";
var 大心 = "#fEffect/CharacterEff/1051295/0/0#";
var 皇冠白 = "#fEffect/CharacterEff/1003252/0/0#";
var 小雪花 = "#fEffect/CharacterEff/1003393/0/0#";
var 音符 = "#fEffect/CharacterEff/1032063/0/0#";
var 感叹号 = "#fUI/UIWindow/Quest/icon0#";
var 感叹号 = "#fUI/UIWindow/Quest/icon0#";
var 皇冠白 ="#fUI/GuildMark/Mark/Etc/00009004/16#";;
var 香水 ="#fUI/GuildMark/Mark/Pattern/00004008/15#";
var 中条白 ="#fUI/Basic/HScr7/disabled/base#";
var 中条蓝 ="#fUI/ChatBalloon/tutorial/w#";

var 中条猫 ="#fUI/ChatBalloon/169/n#";
var 猫右 =  "#fUI/ChatBalloon/169/ne#";
var 猫左 =  "#fUI/ChatBalloon/169/nw#";
var 右 =    "#fUI/ChatBalloon/169/e#";
var 左 =    "#fUI/ChatBalloon/169/w#";
  
var 下条猫 ="#fUI/ChatBalloon/169/s#";
var 猫下右 ="#fUI/ChatBalloon/169/se#";
var 猫下左 ="#fUI/ChatBalloon/169/sw#";
var 邪恶小兔2 = "#fEffect/CharacterEff/1112960/3/1#";  //邪恶小兔 【大】

var status = 0;
var suiji;
//var suiji2;
var wpid = Array(
  2043003,//单手剑攻击卷轴(必成)
  2044003,//双手剑攻击卷轴(必成)
  2044303,//枪攻击攻击卷轴(必成)
  2044403,//矛攻击攻击卷轴(必成)
  2044503,//弓攻击攻击卷轴(必成)
  2044603,//弩攻击必成卷
  2043703,//短杖攻击必成卷
  2043803,//长杖攻击诅轴(必成)
  2043303,//短剑攻击必成卷
  2044703,//拳套攻击诅轴(必成)
  2044908,//短枪攻击卷轴(必成)
  2044815,//指节攻击必成卷 
  2040807,//手套攻击卷轴(必成)
  2040506,//全身铠甲敏捷卷轴(必成)
  2040710,//鞋子跳跃卷轴(必成)
  4011007,//星石
  4021009,//月石
  4011008,//锂(矿石)
  4000463,//国庆纪念币
  2022428,//材料箱子
  2614000);//破攻石头一万
//cm.gainItem(wpid[suiji],1);
//cm.gainItem(wpid[suiji2],1);

function start() {
    status = -1;

    action(1, 0, 0);
}
function action(mode, type, selection) {
    if (mode == -1) {
        cm.dispose();
    }
    else {
        if (status >= 0 && mode == 0) {

            cm.sendOk("感谢你的光临！");
            cm.dispose();
            return;
        }
        if (mode == 1) {
            status++;
        }
        else {
            status--;
        }
        if (status == 0) {
            var tex2 = "";
            var text = "";
            for (i = 0; i < 10; i++) {
                text += "";
            }
			//text += "   "+猫左+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+猫右+"\r\n";
                        text += "             #K"+音符+" #r#e新手启蒙任务 #n"+音符+"#k\r\n              #d任务全部完成后将获得#b新人证明\r\n"
						//text += "          #r每日收集任务开启条件:完成主线任务!!#k\r\n"
			//text += "   "+猫下左+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+下条猫+猫下右+"\r\n";
			if(cm.getPlayer().getBossLog("新手任务1") == 0  ){
					text += "#r#L1##b #e>>  1.#n #r#w打开新手礼包，并穿戴新手装备#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务1") > 0){
					text += "#r#b #e>>  1.#n #k#w打开新手礼包，并穿戴新手装备#r(已完成)#n#l\r\n"//3
			}
			
			if(cm.getPlayer().getBossLog("新手任务") == 1){
					text += "#r#L2# #e>>  2.#n #d#w升级到10级，并领取10级等级礼包#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 1){
					text += "#r#b #e>>  2.#n #d#w升级到10级，并领取10级等级礼包#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  2.#n #d#w升级到10级，并领取10级等级礼包#n#l\r\n"//3
			}
			
			if(cm.getPlayer().getBossLog("新手任务") == 2){
					text += "#r#L2# #e>>  3.#n #d#w开启一次新手BUFF功能#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 2){
					text += "#r#b #e>>  3.#n #d#w开启一次新手BUFF功能#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  3.#n #d#w开启一次新手BUFF功能#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 3){
					text += "#r#L2# #e>>  4.#n #d#领取一次进阶新手礼包#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 3){
					text += "#r#b #e>>  4.#n #d#w领取一次进阶新手礼包#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  4.#n #d#w领取一次进阶新手礼包#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 4){
					text += "#r#L2# #e>>  5.#n #d#领取一次每日签到大礼包#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 4){
					text += "#r#b #e>>  5.#n #d#w领取一次每日签到大礼包#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  5.#n #d#w领取一次每日签到大礼包#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 5){
					text += "#r#L2# #e>>  6.#n #d#领取任意一份在线时长礼包#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 5){
					text += "#r#b #e>>  6.#n #d#w领取任意一份在线时长礼包#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  6.#n #d#w领取任意一份在线时长礼包#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 6){
					text += "#r#L2# #e>>  7.#n #d#学习影分身术和二段跳#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 6){
					text += "#r#b #e>>  7.#n #d#w学习影分身术和二段跳#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  7.#n #d#w学习影分身术和二段跳#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 7){
					text += "#r#L2# #e>>  8.#n #d#升到120级并领取等级礼包#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 7){
					text += "#r#b #e>>  8.#n #d#w升到120级并领取等级礼包#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  8.#n #d#w升到120级并领取等级礼包#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 8){
					text += "#r#L2# #e>>  9.#n #d#完成一次日常打野，并兑换奖励#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 8){
					text += "#r#b #e>>  9.#n #d#w完成一次日常打野，并兑换奖励#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  9.#n #d#w完成一次日常打野，并兑换奖励#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 9){
					text += "#r#L2# #e>>  10.#n #d#进行一次无尽强化#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 9){
					text += "#r#b #e>>  10.#n #d#w进行一次无尽强化#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  10.#n #d#w进行一次无尽强化#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 10){
					text += "#r#L2# #e>>  11.#n #d#兑换一次点券#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 10){
					text += "#r#b #e>>  11.#n #d#w兑换一次点券#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  11.#n #d#w兑换一次点券#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 11){
					text += "#r#L2# #e>>  12.#n #d#使用点券进行一次抽奖#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 11){
					text += "#r#b #e>>  12.#n #d#w使用点券进行一次抽奖#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  12.#n #d#w使用点券进行一次抽奖#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 12){
					text += "#r#L2# #e>>  13.#n #d#完成一轮日常任务[10次]#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 12){
					text += "#r#b #e>>  13.#n #d#w完成一轮日常任务#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  13.#n #d#w完成一轮日常任务#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 13){
					text += "#r#L2# #e>>  14.#n #d#进行一次装备鉴定#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 13){
					text += "#r#b #e>>  14.#n #d#w进行一次装备鉴定#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  14.#n #d#w进行一次装备鉴定#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 14){
					text += "#r#L2# #e>>  15.#n #d#用钥匙打开一次秘密箱子#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 14){
					text += "#r#b #e>>  15.#n #d#w用钥匙打开一次秘密箱子#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  15.#n #d#w用钥匙打开一次秘密箱子#n#l\r\n"//3
			}
			if(cm.getPlayer().getBossLog("新手任务") == 14){
					text += "#r#L2# #e>>  16.#n #d#使用新年元宝兑换一次材料#n#l\r\n\r\n"//3
				} else if(cm.getPlayer().getBossLog("新手任务") > 14){
					text += "#r#b #e>>  16.#n #d#w使用新年元宝兑换一次材料#r(已完成)#n#l\r\n"//3
				} else {
					text += "#r#b #e>>  16.#n #d#w使用新年元宝兑换一次材料#n#l\r\n"//3
			}				
            cm.sendSimple(text);
		} else if (cm.getInventory(1).isFull(2)){//判断第一个也就是装备栏的装备栏是否有一个空格
			cm.sendOk("#b装备栏空间不足3格.");	
			cm.dispose();		
		} else if (cm.getInventory(2).isFull(2)){//判断第二个也就是消耗栏的装备栏是否有一个空格	
			cm.sendOk("#b消耗栏空间不足3格.");	
			cm.dispose();	
		} else if (cm.getInventory(3).isFull(2)){//判断第三个也就是设置栏的装备栏是否有一个空格	
			cm.sendOk("#b设置栏空间不足3格.");	
			cm.dispose();
		} else if (cm.getInventory(4).isFull(2)){//判断第四个也就是其它栏的装备栏是否有一个空格
			cm.sendOk("#b其它栏空间不足3格.");	
			cm.dispose();
		} else if (selection == 1) {
		if (cm.getPlayer().getPrizeLog("新手驾到") >= 1 ){
			cm.gainItem(4000002, -50);//获得物品
			cm.gainItem(4000017, -10);//获得物品
			//cm.gainExp(10000);//个人给经验
			//cm.gainExp(10000);//个人给经验
			//cm.gainExp(10000);//个人给经验
			cm.gainMeso(+500000); //加减金币
			//cm.gainNX(100);//点卷
			cm.worldMessage(6,"玩家：["+cm.getName()+"]完成了每日收集任务1，获得：50W游戏币！");
			cm.getPlayer().setBossLog("新手任务1");
			cm.getPlayer().setBossLog("新手任务");
			
			cm.sendOk("完成了每日收集任务1，获得：50W游戏币！！！");
			cm.dispose();
		}else{

			cm.sendOk(感叹号+"#r欢迎进入每日收集任务1。收集50个#v4000002#10个#v4000017#。\r\n#r奖励：50W游戏币！");
			cm.dispose();
	    }
        } else if (selection == 2) {
		if (cm.haveItem(4000013,50) ){
			cm.gainItem(4000013, -50);//获得物品
			//cm.gainItem(4000008, -100);//获得物品
			cm.gainMeso(+500000); //加减金币
			//cm.gainNX(200);//点卷
			//cm.gainExp(10000);//个人给经验
			//cm.gainExp(10000);//个人给经验
			//cm.gainExp(10000);//个人给经验
			//cm.gainExp(10000);//个人给经验
			//cm.gainExp(10000);//个人给经验
			//cm.gainItem(1102828,10,10,10,10,10,10,10,10,1,1,1,10,10,10);//新人戒指
			cm.getPlayer().setBossLog("每日跑商");
			cm.worldMessage(6,"玩家：["+cm.getName()+"]完成了每日收集任务2，获得：50W游戏币！！！");
			cm.sendOk("完成了每日收集任务2，获得：50W游戏币！！！！");
			cm.dispose();
		}else{

			cm.sendOk(感叹号+"#r欢迎进入每日收集任务1。收集#v4000013#50个。\r\n#r奖励：50W游戏币！");
			cm.dispose();
	    }
        } else if (selection == 3) {
		if (cm.haveItem(4000190,30) && cm.haveItem(4000191,30) ){
			cm.gainItem(4000190,-30);
			cm.gainItem(4000191,-30);
			//cm.gainItem(4000215,-100);
			cm.gainMeso(+500000); //加减金币
			cm.getPlayer().setBossLog("每日跑商");
			cm.worldMessage(6,"玩家：["+cm.getName()+"]完成了每日收集任务3，获得：50W游戏币！！！");
			cm.sendOk("完成了每日收集任务3，获得：50W游戏币！！！！");
			cm.dispose();	
		}else{
		 cm.sendOk(感叹号+"#r欢迎进入每日收集任务3。收集#v4000190#  #v4000191#各30个。\r\n#r奖励：50W游戏币！");
		 cm.dispose();
		
	    }
        } else if (selection == 4) {
			
		if (cm.haveItem(4000043,50) ){
			cm.gainItem(4000043, -50);//获得物品
			cm.gainMeso(+500000); //加减金币
			cm.getPlayer().setBossLog("每日跑商");
			cm.worldMessage(6,"玩家：["+cm.getName()+"]完成了每日收集任务4，获得：50W游戏币！！！");
			cm.sendOk("完成了每日收集任务4，获得：50W游戏币！！！！");
			cm.dispose();	
		}else{
		 cm.sendOk(感叹号+"#r欢迎进入每日收集任务4。收集#v4000043#50个。\r\n#r奖励：50W游戏币！");
		 cm.dispose();
	    }
		
        } else if (selection == 5) {			
		if (cm.haveItem(4000165,20) && cm.haveItem(4000164,20)){
			cm.gainItem(4000165, -20);//扣
			cm.gainItem(4000164, -20);//扣
			cm.gainMeso(+500000);
			cm.getPlayer().setBossLog("每日跑商");
			cm.worldMessage(6,"玩家：["+cm.getName()+"]完成了每日收集任务5，获得：50w游戏币！！");
			cm.sendOk("完成了每日收集任务5，获得：100点卷！！！！");
			cm.dispose();	
		}else{
		 cm.sendOk(感叹号+"#r欢迎进入每日收集任务5。收集#v4000165#  #v4000164#各20个。\r\n#r奖励：50w游戏币！");
		 cm.dispose();
	    }
		
        } else if (selection == 6) {
			if (cm.haveItem(4000173,50)){
			cm.gainItem(4000173, -50);//获得物品
			cm.gainMeso(+500000);
			cm.getPlayer().setBossLog("每日跑商");
			cm.worldMessage(6,"玩家：["+cm.getName()+"]完成了每日收集任务6，获得：50w游戏币！！");
			cm.sendOk("完成了每日收集任务6，获得：50w游戏币！！！！");
			cm.dispose();	
		}else{
		 cm.sendOk(感叹号+"#r欢迎进入每日收集任务6。收集#v4000173#50个。\r\n#r奖励：50w游戏币！");
		 cm.dispose();
	    }
        } else if (selection == 7) {
			if (cm.haveItem(2020015,30)&& cm.haveItem(2020014,30)){
			cm.gainItem(2020015, -30);//获得物品
			cm.gainItem(2020014, -30);//获得物品
			cm.getPlayer().setBossLog("每日跑商");
			cm.gainMeso(+500000);
			cm.worldMessage(6,"玩家：["+cm.getName()+"]完成了每日收集任务7，获得：50w游戏币！");
			cm.sendOk("完成了每日收集任务7，获得：50w游戏币！！");
			cm.dispose();	
		}else{
		 cm.sendOk(感叹号+"#r欢迎进入每日收集任务7。收集#v2020015#  #v2020014#各30个。\r\n#r奖励：50w游戏币！！");
		 cm.dispose();

	    }
        } else if (selection == 8) {
			if (cm.haveItem(4000040,1)&& cm.haveItem(4000176,1)){
			cm.gainItem(4000040, -1);//获得物品
			cm.gainItem(4000176, -1);//获得物品
			cm.getPlayer().setBossLog("每日跑商");
			cm.gainItem(4032398, 1); //加减金币
			cm.worldMessage(6,"玩家：["+cm.getName()+"]完成了每日收集任务8，获得：出席图章！");
			cm.sendOk("完成了每日收集任务8，获得： 出席图章！");
			cm.dispose();	
		}else{
		 cm.sendOk(感叹号+"#r欢迎进入每日收集任务8。收集#v4000040#  #v4000176#各1个。\r\n#r奖励：出席图章！！");
		 cm.dispose();
	    }
		} 
    }
}