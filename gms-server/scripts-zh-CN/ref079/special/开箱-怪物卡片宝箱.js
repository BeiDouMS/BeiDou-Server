var FY0 = "┏━━━━━━━━━━━┓";
var FY1 = "┃       079MAX4       ┃";
var FY2 = "┃ 脚本仿制  　定制脚本 ┃";
var FY3 = "┃ 技术支持 　 游戏顾问 ┃";
var FY4 = "┃ ＷＺ添加　  地图制作 ┃";
var FY5 = "┃ 售登陆器    售下载器 ┃";
var FY6 = "┣━━━━━━━━━━━┫";
var FY7 = "┃唯一QQ: 782772124┃";
var FY8 = "┗━━━━━━━━━━━┛";
var FY9 = "怀旧岛单机交流群免费分享";

var 红色箭头 = "#fUI/UIWindow/Quest/icon6/7#";
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var status = 0;

//普通奖池
var itemList1 = [
//物品id，几率，数字越大概率越大，数量
[2380000, 1, 1, 1],[2380001, 1, 1, 1],[2380002, 1, 1, 1],[2380003, 1, 1, 1],[2380004, 1, 1, 1],
[2380005, 1, 1, 1],[2380006, 1, 1, 1],[2380007, 1, 1, 1],[2380008, 1, 1, 1],[2380009, 1, 1, 1],
[2380010, 1, 1, 1],[2380011, 1, 1, 1],[2380012, 1, 1, 1],[2380013, 1, 1, 1],[2380014, 1, 1, 1],
[2380015, 1, 1, 1],[2380016, 1, 1, 1],[2380017, 1, 1, 1],[2380018, 1, 1, 1],[2380019, 1, 1, 1]

[2381000, 1, 1, 1],[2381001, 1, 1, 1],[2381002, 1, 1, 1],[2381003, 1, 1, 1],[2381004, 1, 1, 1],
[2381005, 1, 1, 1],[2381006, 1, 1, 1],[2381007, 1, 1, 1],[2381008, 1, 1, 1],[2381009, 1, 1, 1],
[2381010, 1, 1, 1],[2381011, 1, 1, 1],[2381012, 1, 1, 1],[2381013, 1, 1, 1],[2381014, 1, 1, 1],
[2381015, 1, 1, 1],[2381016, 1, 1, 1],[2381017, 1, 1, 1],[2381018, 1, 1, 1],[2381019, 1, 1, 1],

[2381024, 1, 1, 1],[2381025, 1, 1, 1],[2381026, 1, 1, 1],[2381027, 1, 1, 1],[2381028, 1, 1, 1],
[2381029, 1, 1, 1],[2381030, 1, 1, 1],[2381031, 1, 1, 1],[2381032, 1, 1, 1],[2381033, 1, 1, 1],
[2381034, 1, 1, 1],[2381035, 1, 1, 1],[2381036, 1, 1, 1],[2381037, 1, 1, 1],[2381038, 1, 1, 1],
[2381039, 1, 1, 1],

[2382000, 1, 1, 1],[2382001, 1, 1, 1],[2382002, 1, 1, 1],[2382003, 1, 1, 1],[2382004, 1, 1, 1],
[2382005, 1, 1, 1],[2382006, 1, 1, 1],[2382007, 1, 1, 1],[2382008, 1, 1, 1],[2382009, 1, 1, 1],
[2382010, 1, 1, 1],[2382011, 1, 1, 1],[2382012, 1, 1, 1],[2382013, 1, 1, 1],[2382014, 1, 1, 1],
[2382015, 1, 1, 1],[2382016, 1, 1, 1],[2382017, 1, 1, 1],[2382018, 1, 1, 1],[2382019, 1, 1, 1],

[2382024, 1, 1, 1],[2382025, 1, 1, 1],[2382026, 1, 1, 1],[2382027, 1, 1, 1],[2382028, 1, 1, 1],
[2382029, 1, 1, 1],[2382030, 1, 1, 1],[2382031, 1, 1, 1],[2382032, 1, 1, 1],[2382033, 1, 1, 1],
[2382034, 1, 1, 1],[2382035, 1, 1, 1],[2382036, 1, 1, 1],[2382037, 1, 1, 1],[2382038, 1, 1, 1],
[2382039, 1, 1, 1],[2382040, 1, 1, 1],

[2382044, 1, 1, 1],[2382045, 1, 1, 1],[2382046, 1, 1, 1],[2382047, 1, 1, 1],[2382048, 1, 1, 1],
[2382049, 1, 1, 1],[2382050, 1, 1, 1],[2382051, 1, 1, 1],[2382052, 1, 1, 1],[2382053, 1, 1, 1],
[2382054, 1, 1, 1],[2382055, 1, 1, 1],[2382056, 1, 1, 1],[2382057, 1, 1, 1],[2382058, 1, 1, 1],
[2382059, 1, 1, 1],[2382060, 1, 1, 1],[2382061, 1, 1, 1]
];

var useNx = 10000000;
var sel0 = -1;
function start() {
	if(FY9 == "怀旧岛单机交流群免费分享" && FY7 == "┃唯一QQ: 782772124┃")
	{
		status = -1;
		action(1, 0, 0);
	}
	else
	{
		cm.sendOk("请勿更改版权信息,否则脚本将无法正常使用");
		cm.dispose();
	}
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
    	var txt = "#d你可以从怪物卡片宝箱里随机获得一张怪物卡片#n#k\r\n";
		txt += "#d抽出的卡片必定是#r卡片系统的其中一张\r\n\r\n";
    	txt += "#d#L1##b"+红色箭头+" 打开箱子#l\r\n\r\n";
		
    	cm.sendSimple(txt);
    } else if (status == 1) {
		var jobid=cm.getPlayer().getJob();
		//if (jobid==112||jobid==122||jobid==132||jobid==212||jobid==222||jobid==232||jobid==312||jobid==322||jobid==412||jobid==422||jobid==512||jobid==522||jobid==2112||jobid==1112||jobid==1111||jobid==1211||jobid==1311||jobid==1411||jobid==1511){
		sel0 = selection;
		cm.sendGetNumber(""+正方箭头+"#d 请输入开启次数\r\n"
		+"#d每次开启箱子需要消耗1把#r#t4000435##d和1个#r怪物卡片宝箱\r\n#r联盟钥匙和怪物卡片宝箱#d可以通过怪物掉落/日常/活动等渠道获得",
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
                if (!cm.haveItem(4031142,1*selection)) 
				{
					cm.sendOk("#v4031142#数量不足#r "+(1*selection)+" #k，无法开启");
					cm.dispose();
					return;
				} 
				else 
				{
					if(!cm.haveItem(4031142,1*selection))
					{
						cm.sendOk("#v4031142#数量不足#r "+(1*selection)+" #k，无法开启");
						cm.dispose();
						return;
					}
					else
					{
						cm.gainItem(4031142, -(1*selection));
					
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
				cm.gainItem(ran1[0],1);
				cm.喇叭(1,"玩家"+cm.getPlayer().getName()+"从怪物卡片宝箱里抽到了一张稀有的卡片");
			}
			cm.gainItem(4000313, 1);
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