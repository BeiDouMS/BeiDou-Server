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


var 铅笔图标 = "#fUI/UIWindow.img/PvP/btWrite/mouseOver/0#";
var 警报灯 = "#fUI/StatusBar/BtClaim/normal/0#";
var 兔子1 = "#fEffect/CharacterEff/1082565/0/0#";
var 兔子2 = "#fEffect/CharacterEff/1082565/2/0#";
var 兔子3 = "#fEffect/CharacterEff/1082565/4/0#";
var 商店物品 = Array(	
Array(2340000,1,100, ""),
Array(2430047,1,500, ""),
Array(2430026,1,1000, ""),//高级饰品箱
Array(2430051,1,1000, ""),//高级武器箱
Array(2022466,1,3000, ""),//革命宝箱
Array(2430384,1,10000, "")//创世宝箱
);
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
	//cm.Lunpan();
           // cm.Guaguale();
            return;
        }
        if (mode == 1) {
            status++;
        }
        else {
            status--;
        }
        if (status == 0) {
			var str1 = "";	
			for (var i = 0; i < 商店物品.length; i++){
                   str1 += "#L"+i+"##v"+商店物品[i][0]+"##z"+商店物品[i][0]+"# 数量×#b"+商店物品[i][1]+"个#d  价格:#r"+商店物品[i][2]+"#d "+商店物品[i][3]+"#l\r\n";
            }
            cm.sendSimple("你好，这里是豆豆兑换中心 \r\n您目前的豆豆值:#r"+cm.getBeans()+"#n#d  \r\n豆豆可以通过在自由市场挂机和隐藏任务获得\r\n\r\n"+str1);//#L2#"+兔子2+"#r推广系统介绍 - 奖励分红详细说明
        } else if (status == 1) {
			if(cm.getBeans() >= 商店物品[selection][2]){
				cm.gainBeans(-商店物品[selection][2]);
				cm.gainItem(商店物品[selection][0],商店物品[selection][1]); 
				cm.sendOk("购买成功~!");
				Packages.handling.world.World.Broadcast.broadcastMessage(Packages.tools.MaplePacketCreator.serverNotice(3, cm.getClient().getChannel(), "『兑换商城』" + " : " + "[" + cm.getChar().getName() + "]成功用豆豆兑换了特殊道具！！")); 

				//cm.喇叭(1,"["+ cm.getPlayer().getName() + "] 在推广值商店中购买商品!");
                cm.dispose();
			} else {
				cm.sendOk("您的豆豆值不足，请去自由市场挂机泡点获得~!");
                cm.dispose();
			}
		}
	}
}


