/* ==================
 脚本类型:  玩具回收
 QQ： 782772124 
 =====================
 */

var x1 = "1302000,+1";// 物品ID,数量
var x2;
var x3;
var x4;

var status = 0;
var typede = 0;
var slot = Array();
var 购买矿石ID = [0,4011000,4011001,4011002,4011003,4011004,4011005,4011006,4011008,4021000,4021001,4021002,4021003,4021004,4021005,4021006,4021007,4021008];
var 购买矿石价格=[0,10000];
var 矿石回收价格=[0,1000];
var 矿石回收价格类型=1;//1点券,2金币,3元宝
var 购买矿石价格类型 = 1;//1点券,2金币,3元宝
var 玩具价格类型=1; //1点券,2金币,3元宝
var 类型 = 0;//1回收 2购买

function start() {
    status = -1;
    action(1, 0, 0);
}

function action(mode, type, selection) {
    if (mode == -1) {
        cm.dispose();
    } else {
        if (mode == 0) {
            cm.dispose();
            return;
        }
        if (mode == 1)
            status++;
        if (status == 0) {
            var zyms = "";
            zyms = "你好，有什么事呢？\r\n";
            zyms += " #L2##b"+正方箭头+" 购买矿石#l\r\n";
            zyms += " #L1##b"+正方箭头+" 出售矿石#l\r\n";
            cm.sendSimple(zyms);

        } 
		else if (selection == 1) 
		{ 
            类型 = 1;
            var avail = "";
            for (var i = 0; i < 96; i++) 
			{
                if (cm.getInventory(4).getItem(i) != null) 
				{
					avail += "#L" + cm.getInventory(4).getItem(i).getItemId() + "# #i" + cm.getInventory(4).getItem(i).getItemId() + "# #z" + cm.getInventory(4).getItem(i).getItemId() + ":##l\r\n";
                }
                slot.push(i);
            }
				cm.sendSimple("#k请选择你需要出售的矿石:\r\n每个矿石你将获得#r"+矿石回收价格[1]+"点券#k的报酬#b\r\n" + avail);
        } 
		else if (selection == 2) 
		{ 
            类型 = 2;
            var avail = "";
            for (var i = 1; i < 购买矿石ID.length; i++) 
			{
				avail += "#L" + 购买矿石ID[i]+ "# #i" + 购买矿石ID[i] + "# #z" + 购买矿石ID[i] + "# "+"#l\r\n";
                slot.push(i);
            }
            cm.sendSimple("#k请选择需要购买的矿石:\r\n每个矿石消耗#b"+购买矿石价格[1]+"#k点券\r\n#b" + avail);
		}
/*
        } else if (selection == 3) { //删除其他栏道具
            dsd = 400;
            var avail = "";
            for (var i = 0; i < 96; i++) {
                if (cm.getInventory(3).getItem(i) != null) {
                    avail += "#L" + cm.getInventory(3).getItem(i).getItemId() + "# #z" + cm.getInventory(3).getItem(i).getItemId() + "# #i" + cm.getInventory(3).getItem(i).getItemId() + ":##l\r\n";
                }
                slot.push(i);
            }
            cm.sendSimple(dsa + "#b请选择需要删除的道具:\r\n#b" + avail);

        } else if (selection == 4) { //删除设置栏道具
            dsd = 400;
            var avail = "";
            for (var i = 0; i < 96; i++) {
                if (cm.getInventory(4).getItem(i) != null) {
                    avail += "#L" + cm.getInventory(4).getItem(i).getItemId() + "# #z" + cm.getInventory(4).getItem(i).getItemId() + "# #i" + cm.getInventory(4).getItem(i).getItemId() + ":##l\r\n";
                }
                slot.push(i);
            }
            cm.sendSimple(dsa + "#b请选择需要删除的道具:\r\n#b" + avail);

        } else if (selection == 5) { //删除特殊栏道具
            dsd = 400;
            var avail = "";
            for (var i = 0; i < 96; i++) {
                if (cm.getInventory(5).getItem(i) != null) {
                    avail += "#L" + cm.getInventory(5).getItem(i).getItemId() + "# #z" + cm.getInventory(5).getItem(i).getItemId() + "# #i" + cm.getInventory(5).getItem(i).getItemId() + ":##l\r\n";
                }
                slot.push(i);
            }
            cm.sendSimple(dsa + "#b请选择需要删除的道具:\r\n#b" + avail);

		} else if (selection == 6) { 
			cm.dispose();
			cm.openNpc(9330079,"一键删除道具");
        } */ 
		else if (status == 2) {//删除道具 
            itemss = selection;
            if (类型 == 1) 
			{
                var shul = cm.getPlayer().getItemQuantity(itemss);
				var 是否包含 =购买矿石ID.indexOf(itemss);
				var 矿石回收价格判断 =矿石回收价格.length;//1就是统一价格 大于1就对应价格
                if (是否包含 > 0) //大于0就是包含
				{
					if(矿石回收价格判断 == 2)//统一价格走这里
					{
						if(矿石回收价格类型 == 1)//点券
						{
							cm.gainItem(itemss, -shul);
							cm.gainNX(矿石回收价格[1]*shul);
							cm.sendOk("我已经将您背包里的"+shul+"个 #i" + itemss + ":#进行了回收,并支付了你"+矿石回收价格[1]*shul+"点券");
							cm.喇叭(1,""+cm.getPlayer().getName()+"回收了矿石获得了"+矿石回收价格[1]*shul+"点券");
						}
						else if(矿石回收价格类型 == 2)//金币
						{
							cm.gainItem(itemss, -shul);
							cm.gainMeso(矿石回收价格[1]*shul);
							cm.sendOk("我已经将您背包里的"+shul+"个 #i" + itemss + ":#进行了回收,并支付了你"+矿石回收价格[1]*shul+"金币");
							cm.喇叭(1,""+cm.getPlayer().getName()+"回收了矿石获得了"+矿石回收价格[1]*shul+"金币");
						}
						else if(矿石回收价格类型 == 3)//元宝
						{
							cm.gainItem(itemss, -shul);
							cm.setmoneyb()(矿石回收价格[1]*shul);
							cm.sendOk("我已经将您背包里的"+shul+"个 #i" + itemss + ":#进行了回收,并支付了你"+矿石回收价格[1]*shul+"元宝");
							cm.喇叭(1,""+cm.getPlayer().getName()+"回收了矿石获得了"+矿石回收价格[1]*shul+"元宝");
						}
						else
						{
							cm.sendOk("脚本错误，请联系管理员");
						}
					}
					else //对应价格走这里
					{
						var 位置 = 购买矿石ID.indexOf(itemss);
						if(矿石回收价格类型 == 1 && 位置 != -1)
						{
								cm.gainItem(itemss, -shul);
								cm.gainNX(矿石回收价格[位置]*shul);
								cm.sendOk("我已经将您背包里的"+shul+"个 #i" + itemss + ":#进行了回收,并支付了你"+矿石回收价格[位置]*shul+"点券");
								cm.喇叭(1,""+cm.getPlayer().getName()+"回收了矿石获得了"+矿石回收价格[1]*shul+"点券");
						}
						else if(矿石回收价格类型 == 2&& 位置 != -1)
						{
								cm.gainItem(itemss, -shul);
								cm.gainMeso(矿石回收价格[位置]*shul);
								cm.sendOk("我已经将您背包里的"+shul+"个 #i" + itemss + ":#进行了回收,并支付了你"+矿石回收价格[位置]*shul+"金币");
								cm.喇叭(1,""+cm.getPlayer().getName()+"回收了矿石获得了"+矿石回收价格[1]*shul+"金币");
						}
						else if(矿石回收价格类型 == 3&& 位置 != -1)
						{
								cm.gainItem(itemss, -shul);
								cm.setmoneyb(矿石回收价格[位置]*shul);
								cm.sendOk("我已经将您背包里的"+shul+"个 #i" + itemss + ":#进行了回收,并支付了你"+矿石回收价格[位置]*shul+"元宝");
								cm.喇叭(1,""+cm.getPlayer().getName()+"回收了矿石获得了"+矿石回收价格[1]*shul+"元宝");
						}
					}
                } 
				else 
				{
					cm.sendOk("这个东西我这里暂时不收.");
                }
              status = -1;
            }
            if (类型 == 2) 
			{
				itemss = selection;
                if (cm.getPlayer().getCSPoints(1) >= 10000) 
				{
                    if(购买矿石价格类型 == 1)//点券购买
					{
						cm.gainItem(itemss,1);
						cm.gainNX(-购买矿石价格[1]);
						cm.sendOk("花费了"+购买矿石价格[1]+"点券购买了一个 #i" + itemss + "");
					}
					else if(购买矿石价格类型 == 2)
					{
						cm.gainItem(itemss,1);
						cm.gainMeso(-购买矿石价格[1]);
						cm.sendOk("花费了"+购买矿石价格[1]+"金币购买了一个 #i" + itemss + "");
					}
					else if(购买矿石价格类型 == 3)
					{
						cm.gainItem(itemss,1);
						cm.setmoneyb(-购买矿石价格[1]);
						cm.sendOk("花费了"+购买矿石价格[1]+"元宝购买了一个 #i" + itemss + "");
					}
					else
					{
						cm.sendOk("脚本错误，请联系管理员");
						cm.dispose();
					}
                } 
				else 
				{
                    cm.sendOk("老板,你的钱不够啊!");
                }
            }
            status = -1;
        } 
		else 
		{
            cm.dispose();
        }
    }
}
var 蓝色箭头 = "#fUI/UIWindow/Quest/icon2/7#";
var 红色箭头 = "#fUI/UIWindow/Quest/icon6/7#";
var 圆形 = "#fUI/UIWindow/Quest/icon3/6#";
var 美化new = "#fUI/UIWindow/Quest/icon2/7#";
var 美化ne = "#fUI/UIWindow/Quest/icon6/7#";
var 感叹号 = "#fUI/UIWindow/Quest/icon0#";
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var 中条猫 ="#fUI/ChatBalloon/37/n#";
var 猫右 =  "#fUI/ChatBalloon/37/ne#";
var 猫左 =  "#fUI/ChatBalloon/37/nw#";
var 右 =    "#fUI/ChatBalloon/37/e#";
var 左 =    "#fUI/ChatBalloon/37/w#";
var 下条猫 ="#fUI/ChatBalloon/37/s#";
var 猫下右 ="#fUI/ChatBalloon/37/se#";
var 猫下左 ="#fUI/ChatBalloon/37/sw#";
var 皇冠白 ="#fUI/GuildMark/Mark/Etc/00009004/16#";
var 彩虹 ="#fEffect/ItemEff/1071085/effect/walk1/2#";
var 爱心 = "#fEffect/CharacterEff/1022223/4/0#";
var 红色箭头 = "#fUI/UIWindow/Quest/icon6/7#";
var 正方形 = "#fUI/UIWindow/Quest/icon3/6#";
var 蓝色箭头 = "#fUI/UIWindow/Quest/icon2/7#";
var 蓝色角点 = "#fUI/UIWindow.img/PvP/Scroll/enabled/next2#";
var 正在进行中 = "#fUI/UIWindow/Quest/Tab/enabled/1#";
var 完成 = "#fUI/UIWindow/Quest/Tab/enabled/2#";
var 正在进行中蓝 = "#fUI/UIWindow/MonsterCarnival/icon1#";
var 完成红 = "#fUI/UIWindow/MonsterCarnival/icon0#";
var 礼包物品 = "#v1302000#";
