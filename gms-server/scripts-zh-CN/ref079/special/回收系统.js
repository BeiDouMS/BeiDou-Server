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
var 玩具ID = [0,1302013,1302019,1302021,1302024];
var 玩具回收价格=[0,10000];
var 玩具价格类型=1; //1点券,2金币,3元宝
var 回收类型 = 0;//1玩具 2装备 3时装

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
            zyms = "\t\t"+彩虹+"  #e#d 回 收 系 统 #k#n  #r  "+彩虹+"#b#k#n\r\r\n"+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n#b#h0# #r你想回收点什么呢?\r\n";
            zyms += " #L1##b"+猫右+"回收玩具"+猫右+"#k#l";
            cm.sendSimple(zyms);

        } 
		else if (selection == 1) 
		{ //回收装备栏道具
            回收类型 = 1;
            var avail = "";
            for (var i = 0; i < 96; i++) 
			{
                if (cm.getInventory(1).getItem(i) != null) 
				{
					avail += "#L" + cm.getInventory(1).getItem(i).getItemId() + "# #i" + cm.getInventory(1).getItem(i).getItemId() + "# #z" + cm.getInventory(1).getItem(i).getItemId() + ":##l\r\n";
                }
                slot.push(i);
            }
			if(玩具回收价格.length == 2)
			{
				cm.sendSimple("#k请选择需要回收的玩具:\r\n每件玩具你将获得#r"+玩具回收价格[1]+"点券#k的报酬#b\r\n" + avail);
			}
			else
			{
				cm.sendSimple("#k请选择需要回收的玩具:\r\n每件玩具的回收价格都不一样#b\r\n" + avail);
			}
        } 
/* 		else if (selection == 2) { //删除消耗栏道具
            dsd = 400;
            var avail = "";
            for (var i = 0; i < 96; i++) {
                if (cm.getInventory(2).getItem(i) != null) {
                    avail += "#L" + cm.getInventory(2).getItem(i).getItemId() + "# #z" + cm.getInventory(2).getItem(i).getItemId() + "# #i" + cm.getInventory(2).getItem(i).getItemId() + ":##l\r\n";
                }
                slot.push(i);
            }
            cm.sendSimple(dsa + "#b请选择需要删除的道具:\r\n#b" + avail);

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
            if (回收类型 == 1) 
			{
                var shul = cm.getPlayer().getItemQuantity(itemss);
				var 是否包含 =玩具ID.indexOf(itemss);
				var 玩具回收价格判断 =玩具回收价格.length;//1就是统一价格 大于1就对应价格
                if (是否包含 > 0) //大于0就是包含
				{
					if(玩具回收价格判断 == 2)//统一价格走这里
					{
						if(玩具价格类型 == 1)//点券
						{
							cm.gainItem(itemss, -shul);
							cm.gainNX(玩具回收价格[1]*shul);
							cm.sendOk(dsa + "我已经将您背包里的"+shul+"个 #i" + itemss + ":#进行了回收,并支付了你"+玩具回收价格[1]*shul+"点券");
							cm.喇叭(1,""+cm.getPlayer().getName()+"回收了玩具获得了"+玩具回收价格[1]*shul+"点券");
						}
						else if(玩具价格类型 == 2)//金币
						{
							cm.gainItem(itemss, -shul);
							cm.gainMeso(玩具回收价格[1]*shul);
							cm.sendOk(dsa + "我已经将您背包里的"+shul+"个 #i" + itemss + ":#进行了回收,并支付了你"+玩具回收价格[1]*shul+"金币");
							cm.喇叭(1,""+cm.getPlayer().getName()+"回收了玩具获得了"+玩具回收价格[1]*shul+"金币");
						}
						else if(玩具价格类型 == 3)//元宝
						{
							cm.gainItem(itemss, -shul);
							cm.setmoneyb()(玩具回收价格[1]*shul);
							cm.sendOk(dsa + "我已经将您背包里的"+shul+"个 #i" + itemss + ":#进行了回收,并支付了你"+玩具回收价格[1]*shul+"元宝");
							cm.喇叭(1,""+cm.getPlayer().getName()+"回收了玩具获得了"+玩具回收价格[1]*shul+"元宝");
						}
						else
						{
							cm.sendOk("脚本错误，请联系管理员");
						}
					}
					else //对应价格走这里
					{
						var 位置 = 玩具ID.indexOf(itemss);
						if(玩具价格类型 == 1 && 位置 != -1)
						{
								cm.gainItem(itemss, -shul);
								cm.gainNX(玩具回收价格[位置]*shul);
								cm.sendOk(dsa + "我已经将您背包里的"+shul+"个 #i" + itemss + ":#进行了回收,并支付了你"+玩具回收价格[位置]*shul+"点券");
								cm.喇叭(1,""+cm.getPlayer().getName()+"回收了玩具获得了"+玩具回收价格[1]*shul+"点券");
						}
						else if(玩具价格类型 == 2&& 位置 != -1)
						{
								cm.gainItem(itemss, -shul);
								cm.gainMeso(玩具回收价格[位置]*shul);
								cm.sendOk(dsa + "我已经将您背包里的"+shul+"个 #i" + itemss + ":#进行了回收,并支付了你"+玩具回收价格[位置]*shul+"金币");
								cm.喇叭(1,""+cm.getPlayer().getName()+"回收了玩具获得了"+玩具回收价格[1]*shul+"金币");
						}
						else if(玩具价格类型 == 3&& 位置 != -1)
						{
								cm.gainItem(itemss, -shul);
								cm.setmoneyb(玩具回收价格[位置]*shul);
								cm.sendOk(dsa + "我已经将您背包里的"+shul+"个 #i" + itemss + ":#进行了回收,并支付了你"+玩具回收价格[位置]*shul+"元宝");
								cm.喇叭(1,""+cm.getPlayer().getName()+"回收了玩具获得了"+玩具回收价格[1]*shul+"元宝");
						}
					}
                } 
				else 
				{
					cm.sendOk("这个不是玩具,不能回收");
                }
              status = -1;
            }
            if (回收类型 == 2) {
                var shul = cm.getPlayer().getItemQuantity(itemss);
                if (cm.getMeso() < 0) {
                    cm.sendOk("你没有足够的金币,删除道具需要收取手续费50万金币。");
                } else {
                    //cm.gainMeso(-500000);
                    cm.gainItem(itemss, -shul);
                    cm.sendOk(dsa + "我已经将您背包里的 #i" + itemss + ":#从你的背包清理！");
                }
            }
            status = -1;
        } else {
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
