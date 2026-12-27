var FY0 = "┏━━━━━━━━━━━┓";
var FY1 = "┃       - 枫叶 -       ┃";
var FY2 = "┃ 脚本仿制  　定制脚本 ┃";
var FY3 = "┃ 技术支持 　 游戏顾问 ┃";
var FY4 = "┃ ＷＺ添加　  地图制作 ┃";
var FY5 = "┃ 加盾防御　  售登陆器 ┃";
var FY6 = "┣━━━━━━━━━━━┫";
var FY7 = "┃ 唯一QQ:1848350048    ┃";
var FY8 = "┗━━━━━━━━━━━┛";
var 红色箭头 = "#fUI/UIWindow/Quest/icon6/7#";
var 蓝色箭头 = "#fUI/UIWindow/Quest/icon2/7#";
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var status = 0;

//普通奖池
var itemList1 = [
	//物品id，几率，数字越大概率越大，数量

[1702399, 1, 1, 0],
[1702400, 1, 1, 0],
[1702401, 1, 1, 0],
[1702402, 1, 1, 0],
[1702403, 1, 1, 0],
[1702405, 1, 1, 0],
[1702406, 1, 1, 0],
[1702407, 1, 1, 0],
[1702408, 1, 1, 0],
[1702409, 1, 1, 0],
[1702415, 1, 1, 0],
[1702422, 1, 1, 0],
[1702442, 1, 1, 0],
[1702459, 1, 1, 0],
[1702461, 1, 1, 0],
[1702463, 1, 1, 0],
[1702466, 1, 1, 0],
[1702480, 1, 1, 0],
[1702483, 1, 1, 0],
[1702486, 1, 1, 0],
[1702487, 1, 1, 0],
[1702488, 1, 1, 0],
[1702490, 1, 1, 0],
[1702491, 1, 1, 0],
[1702499, 1, 1, 0],
[1702503, 1, 1, 0],
[1702504, 1, 1, 0],
[1702523, 1, 1, 0],
[1702550, 1, 1, 0],
[1702544, 1, 1, 0],
[1702538, 1, 1, 0],
[1702551, 1, 1, 0],
[1702555, 1, 1, 0],
[1702567, 1, 1, 0],
[1702565, 1, 1, 0],
[1702562, 1, 1, 0],
[1702548, 1, 1, 0],
[1702593, 1, 1, 0],
[1702595, 1, 1, 0],
[1702597, 1, 1, 0],
[1702607, 1, 1, 0],
[1702581, 1, 1, 0],
[1702576, 1, 1, 0],
[1702631, 1, 1, 0],
[1702657, 1, 1, 0],
[1702660, 1, 1, 0],
[1702669, 1, 1, 0],
[1702668, 1, 1, 0],
[1702671, 1, 1, 0],
[1702680, 1, 1, 0],
[1702682, 1, 1, 0],
[1702688, 1, 1, 0],
[1702667, 1, 1, 0],
[1702689, 1, 1, 0],
[1702697, 1, 1, 0],
[1702692, 1, 1, 0],
[1702693, 1, 1, 0],
[1702687, 1, 1, 0],
[1702737, 1, 1, 0],
[1702786, 1, 1, 0],
[1702858, 1, 1, 0],
[1702848, 1, 1, 0],
[1702817, 1, 1, 0],
[1702813, 1, 1, 0],
[1702825, 1, 1, 0],
[1702900, 1, 1, 0],
[1702902, 1, 1, 0],
[1702901, 1, 1, 0],
[1702903, 1, 1, 0],
[1702909, 1, 1, 0],
[1702910, 1, 1, 0],
[1702941, 1, 1, 0],
[1702964, 1, 1, 0]

];

var useNx = 10000000;
var sel0 = -1;
function start() {
    status = -1;
    action(1, 0, 0);
}

function action(mode, type, selection) {
    if (status == 0 && mode == 0) {
        cm.dispose();
        return;
    }
    if (mode == 1) {
        status++;
    } else {
        status--;
    }

    if (status == 0) {
    	var txt = "#d使用元宝进行抽奖，您将随机获得下面的奖励#n#k\r\n";
		txt += "#d当前元宝剩余：#b"+cm.getmoneyb()+"\r\n";
		txt += "#d每次抽奖消耗：#b10元宝\r\n";
		txt += "#d今日已抽次数：#b"+cm.getBossLog("元宝武器时装抽奖次数")+"\r\n\r\n";
    	txt += "#d#L1##r"+红色箭头+蓝色箭头+" 开始抽奖！冲！#l\r\n\r\n\r\n\r\n";
		txt += "#b"+正方箭头+" 奖品展示： \r\n";
		
		var txt2 = "";
		for (var i = 0; i < itemList1.length;  i++){
			txt2 += "#i"+itemList1[i][0]+":#";
		}
    	cm.sendSimple(txt + txt2);
    } else if (status == 1) {
		var jobid=cm.getPlayer().getJob();
		//if (jobid==112||jobid==122||jobid==132||jobid==212||jobid==222||jobid==232||jobid==312||jobid==322||jobid==412||jobid==422||jobid==512||jobid==522||jobid==2112||jobid==1112||jobid==1111||jobid==1211||jobid==1311||jobid==1411||jobid==1511){
		sel0 = selection;
		cm.sendGetNumber(""+正方箭头+"#d 请输入抽奖次数\r\n"
		+"#d每次抽奖需要消耗10元宝",
		1, 1, 99999
		);
		//}else {
         //   cm.sendOk("您好，金币抽奖需要您先完成所有转职后才可以进行抽奖哦！");
         //   cm.dispose();
         //   }
	} else if(status == 2) {
		if (!cm.checkNumSpace(0, selection)) {
			cm.sendOk("背包空间不足"+selection+"格");
			cm.dispose();
			return;
		}
    	switch (sel0) {
			case 1:
                if (cm.getmoneyb()< 10*selection) 
				{
					cm.sendOk("元宝数量不足#r "+(10*selection)+" #k，无法抽奖");
					cm.dispose();
					return;
				} 
				else
				{
					cm.setmoneyb(-(10*selection));
					cm.setBossLog("元宝武器时装抽奖次数",1,selection);
				}
				break;
			case 2:
                if (cm.getMeso() < (useNx*selection)) {
					cm.sendOk("金币不足"+(useNx*selection)+"，无法抽奖");
					cm.dispose();
					return;
				} else {
					cm.gainMeso(-useNx*selection);
				}
				break;
			default:
				cm.sendOk("脚本出错，请联系管理员");
				cm.dispose();
				return;
        }
		var txt = "恭喜你获得道具：\r\n";
		for (var i = 0; i < selection; i++) {
			var item;
			var ran = Math.floor(Math.random() * 100);
			var ran1 = null;
			ran1 = finalGift(itemList1);
			if(cm.getBossRankCount("屏蔽"+ran1[0]) > 0){
				cm.gainGachaponItem2(4001126, 1, "枫叶", ran1[3]);
			}
			else
			{
				var sjpp = Math.floor(Math.random()*20)+10;
				var suiji1 = Math.floor(Math.random()*10)+1;
				var suiji2 = Math.floor(Math.random()*10)+1;
				var suiji3 = Math.floor(Math.random()*10)+1;
				var suiji4 = Math.floor(Math.random()*10)+1;
				var suijigg = Math.floor(Math.random()*20)+sjpp+(100-ran1[2]);
				var suijigg2 = Math.floor(Math.random()*20)+sjpp+(100-ran1[2]);
				var suiji5 = Math.floor(Math.random()*200);
				cm.gainGachaponItem2(ran1[0], ran1[2], "新时装抽奖", 1);
			}
			cm.gainItem(4000313, 1);
			//cm.gainItem(ran1[0] ,ran1[2])
			//cm.worldMessage("『抽奖捷报』：恭喜玩家."+ cm.getChar().getName() +"  获得["+ Packages.server.MapleItemInformationProvider.getInstance().getName(ran1[0]) +"]让我们热烈的祝福他/她吧！");
			txt += "#v" + ran1[0] + "#\r\n";
			//var result = cm.setBossRankCount("随机奖池抽奖");
			/*
			var ran2 = null;
			if (result%10 == 0) {//十连抽保底
				ran2 = finalGift(itemList1);
				cm.gainItem(ran2[0] ,ran2[2])
				txt += "额外道具：#v" + ran2[0] + "#\r\n";
			}
			*/
		}
		cm.dispose();
		return;
    }
}

function finalGift(lists) {
	var maxChance = 0;
	for (var i in lists) {
		if (lists[i][1] > maxChance) {
			maxChance = lists[i][1];
		}
	}
	var chance = Math.floor(Math.random() * maxChance);
	var finalitem = Array();
	for (var i = 0; i < lists.length; i++) {
		if (lists[i][1] >= chance) {
			finalitem.push(lists[i]);
		}
	}
	var ran1 = Math.floor(Math.random() * finalitem.length);
	return finalitem[ran1];
}