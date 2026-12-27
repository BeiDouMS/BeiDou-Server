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

[1003843, 1, 1, 0],
[1003847, 1, 1, 0],
[1003859, 1, 1, 0],
[1003934, 1, 1, 0],
[1003944, 1, 1, 0],
[1003951, 1, 1, 0],
[1003952, 1, 1, 0],
[1003958, 1, 1, 0],
[1003965, 1, 1, 0],
[1003975, 1, 1, 0],
[1004014, 1, 1, 0],
[1004025, 1, 1, 0],
[1004026, 1, 1, 0],
[1004027, 1, 1, 0],
[1004028, 1, 1, 0],
[1004029, 1, 1, 0],
[1004033, 1, 1, 0],
[1004034, 1, 1, 0],
[1004042, 1, 1, 0],
[1004072, 1, 1, 0],
[1004078, 1, 1, 0],
[1004081, 1, 1, 0],
[1004092, 1, 1, 0],
[1004095, 1, 1, 0],
[1004106, 1, 1, 0],
[1004169, 1, 1, 0],
[1004170, 1, 1, 0],
[1004171, 1, 1, 0],
[1004180, 1, 1, 0],
[1004182, 1, 1, 0],
[1004193, 1, 1, 0],
[1004202, 1, 1, 0],
[1004203, 1, 1, 0],
[1004212, 1, 1, 0],
[1004250, 1, 1, 0],
[1004439, 1, 1, 0],
[1004463, 1, 1, 0],
[1004469, 1, 1, 0],
[1004472, 1, 1, 0],
[1004478, 1, 1, 0],
[1004486, 1, 1, 0],
[1004501, 1, 1, 0],
[1004503, 1, 1, 0],
[1004508, 1, 1, 0],
[1004510, 1, 1, 0],
[1004527, 1, 1, 0],
[1004533, 1, 1, 0],
[1004641, 1, 1, 0],
[1004590, 1, 1, 0],
[1004580, 1, 1, 0],
[1004834, 1, 1, 0],
[1004898, 1, 1, 0],
[1004973, 1, 1, 0],
[1004970, 1, 1, 0],
[1005102, 1, 1, 0],
[1005103, 1, 1, 0],
[1005109, 1, 1, 0],
[1005174, 1, 1, 0],
[1005190, 1, 1, 0],
[1005247, 1, 1, 0],
[1005267, 1, 1, 0],
[1005261, 1, 1, 0],
[1005352, 1, 1, 0],
[1005353, 1, 1, 0],
[1005354, 1, 1, 0],
[1005386, 1, 1, 0],
[1005510, 1, 1, 0],
[1005508, 1, 1, 0],
[1005511, 1, 1, 0],
[1005537, 1, 1, 0],
[1005559, 1, 1, 0],
[1005649, 1, 1, 0],
[1005672, 1, 1, 0]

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