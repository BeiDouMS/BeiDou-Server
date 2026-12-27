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
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var status = 0;

//普通奖池
var itemList1 = [
	//物品id，几率，数字越大概率越大，数量


[1432003, 50, 90, 1],
[1472007, 50, 70, 1],
[1472004, 50, 90, 1],
[1472001, 50, 80, 1],
[1462005, 50, 70, 1],
[1462004, 50, 90, 1],
[1462000, 50, 80, 1],
[1452007, 50, 70, 1],
[1452006, 50, 90, 1],
[1452005, 50, 80, 1],
[1442009, 50, 70, 1],
[1442001, 50, 90, 1],
[1432002, 50, 80, 1],
[1422007, 50, 70, 1],
[1422008, 50, 90, 1],
[1412005, 50, 80, 1],
[1412006, 50, 70, 1],
[1382002, 50, 90, 1],
[1372001, 50, 80, 1],
[1372003, 50, 70, 1],
[1332011, 50, 90, 1],
[1332014, 50, 80, 1],
[1332001, 50, 70, 1],
[1332012, 50, 90, 1],
[1302009, 50, 90, 1],
[1302004, 50, 90, 1],
[1302008, 50, 90, 1],
[1002180, 50, 90, 1],
[1061080, 50, 90, 1],
[1061062, 50, 90, 1],
[1060069, 50, 90, 1],
[1060063, 50, 90, 1],
[1002135, 50, 90, 1],
[1302020, 50, 60, 1],
[1302030, 50, 60, 1],
[1302035, 50, 60, 1],
[1302067, 50, 50, 1],
[1312046, 50, 50, 1],
[1322054, 50, 50, 1],
[1332056, 50, 60, 1],
[1382009, 50, 50, 1],
[1382012, 50, 60, 1],
[1412011, 50, 60, 1],
[1412027, 50, 50, 1],
[1422029, 50, 50, 1],
[1452045, 30, 60, 1],
[1462014, 30, 60, 1],
[1462040, 30, 50, 1],
[1402085, 30, 40, 1],
[1422057, 30, 40, 1],
[1412055, 30, 40, 1],
[1452100, 30, 40, 1],
[1342028, 30, 40, 1],
[1302142, 30, 40, 1],
[1472111, 30, 40, 1],
[1472032, 30, 40, 1],
[1432075, 30, 40, 1],
[1372071, 30, 40, 1],
[1332114, 30, 40, 1],
[1462085, 30, 40, 1],
[1052214, 30, 50, 1],
[1082255, 30, 50, 1],
[1112444, 30, 80, 1],
[1102071, 30, 80, 1],
[1032035, 30, 80, 1],
[1122015, 30, 90, 1],
[1092030, 30, 80, 1],
[1112435, 30, 90, 1],
[1112436, 30, 90, 1],
[1112437, 30, 90, 1],
[1112438, 30, 90, 1],
[1112439, 30, 80, 1],
[1082313, 30, 60, 1]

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
    	var txt = "#d\t\t\t#b你可以从秘密箱子里随机获得以下物品#n#k\r\n";
		txt += "#d                   所有物品均为随机属性\r\n";
		txt += "#r    !!! 如果你的背包内有相同的物品,将会被替换!!!\r\n\r\n";
    	txt += "#d#L1##b"+红色箭头+" 打开箱子#l\r\n\r\n";
		txt += "\t#b"+正方箭头+" 奖品展示： \r\n";
		
		var txt2 = "";
		for (var i = 0; i < itemList1.length;  i++){
			txt2 += "#i"+itemList1[i][0]+":#";
		}
    	cm.sendSimple(txt + txt2);
    } else if (status == 1) {
		var jobid=cm.getPlayer().getJob();
		//if (jobid==112||jobid==122||jobid==132||jobid==212||jobid==222||jobid==232||jobid==312||jobid==322||jobid==412||jobid==422||jobid==512||jobid==522||jobid==2112||jobid==1112||jobid==1111||jobid==1211||jobid==1311||jobid==1411||jobid==1511){
		sel0 = selection;
		cm.sendGetNumber(""+正方箭头+"#d 请输入开启次数\r\n"
		+"#d每次开启箱子需要消耗1把#r#t4000435##d和1个#r秘密箱子\r\n#r联盟钥匙和秘密箱子#d可以通过怪物掉落/日常/活动等渠道获得",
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
                if (!cm.haveItem(4000435,1*selection)) 
				{
					cm.sendOk("#v4000435#数量不足#r "+(1*selection)+" #k，无法抽奖");
					cm.dispose();
					return;
				} 
				else 
				{
					if(!cm.haveItem(2022336,1*selection))
					{
						cm.sendOk("#v2022336#数量不足#r "+(1*selection)+" #k，无法抽奖");
						cm.dispose();
						return;
					}
					else
					{
						cm.gainItem(4000435, -(1*selection));
						cm.gainItem(2022336, -(1*selection));
					}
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
				cm.gainGachaponItem2(4001126, 1, "秘密箱子", ran1[3]);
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
				cm.gainGachaponItem2(ran1[0], ran1[2], "秘密箱子", 1);
				cm.gainItem(ran1[0],-1);
				cm.gainItem(ran1[0],suiji1,suiji2,suiji3,suiji4,suiji5,suiji5,suijigg,suijigg2,0,0,0,0,0,0,0);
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