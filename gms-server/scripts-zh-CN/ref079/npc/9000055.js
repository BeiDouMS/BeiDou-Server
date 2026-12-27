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

function start() 
{
    status = -1;
    action(1, 0, 0);
	var s = cm.getBossLog("蜗牛副本积分");
	var a = cm.itemQuantity(4001348);
	if(cm.getBossLog("蜗牛副本cont") != 0)
	{
		cm.setBossLog("蜗牛副本积分",1,-s);
		cm.setBossLog("蜗牛副本cont",1,-1);
		cm.setBossLog("蜗牛副本积分",1,a);
		if(cm.getBossLog("蜗牛副本积分") > cm.getBossLog("蜗牛副本最高积分"))
		{
			var ooo = cm.getBossLog("蜗牛副本最高积分");
			cm.setBossLog("蜗牛副本最高积分",1,-ooo);
			var iii = cm.getBossLog("蜗牛副本积分");
			cm.setBossLog("蜗牛副本最高积分",1,iii);
		}
		cm.removeAll(4001348); 
	}
}
function action(mode, type, selection) {
    if (mode == -1) 
	{
       
        cm.dispose();
    } 
	else 
	{
        if (status >= 0 && mode == 0) 
		{
            cm.sendOk("#b好的,下次再见.");
            cm.dispose();
            return;
        }
        if (mode == 1) 
		{
            status++;
        } else 
		{
            status--;
        }
        if (status == 0) 
		{
				if(cm.getPlayer().getMapId()==180000001)
				{
					cm.dispose();
					cm.openNpc(9900005);
					return;
				}
					var add = "      \t"+彩虹+"  #e#d 蜗牛公园副本 #k#n  #r  "+彩虹+"#b#k#n\r\n";
					add += "                   #d今日最高积分：#b"+cm.getBossLog("蜗牛副本最高积分")+"\r\n";
					add += "              #L3##d上一轮积分：#b"+cm.getBossLog("蜗牛副本积分")+" #r[刷新]#l\r\n\r\n";
					add += ""+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n";			 	
					add += "\r\n"
					add += "   #d每次进入有#r2分钟#d的时间，能拿多少积分就看你的本事了\r\n拿到#r越多的积分#d，就可以#r兑换越好的奖励#d，每天只能兑换一次奖励，#r兑换过奖励后当天就不能再挑战了\r\n\r\n"
					add += "#L1##d"+正方箭头+" #b进行挑战#l\r\n";
					add += "#L2##d"+正方箭头+" #b奖励兑换#l\r\n";
					add += "\r\n\r\n"
					add += ""+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n";			 	
					cm.sendSimple(add);
        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
				if(cm.获取指定地图玩家数量(702200001) != 0)
				{
					cm.dispose();
					cm.playerMessage(1,"有人在挑战，请换线或稍等一会");
				}
				else if(cm.getPlayer().getLevel() < 100)
				{
					cm.dispose();
					cm.playerMessage(1,"你的等级太低了，至少要100级");
				}
				else
				{
					cm.warp(702200001);
					cm.刷新地图();
					cm.spawnMobOnMap(9300280,2,-406,345,702200001,300000);
					cm.spawnMobOnMap(9300280,2,-241,345,702200001,300000);
					cm.spawnMobOnMap(9300280,2,-64,345,702200001,300000);
					cm.spawnMobOnMap(9300280,2,149,345,702200001,300000);
					cm.spawnMobOnMap(9300280,2,406,345,702200001,300000);
					cm.getPlayer().startMapTimeLimitTask(120, cm.getChannelServer().getMapFactory().getMap(970010000));
					cm.setBossLog("蜗牛副本cont",1,1);
					cm.setBossLog("蜗牛副本次数限制",1,1);
					cm.dispose();
				}
					
			}
			if (selection == 2) 
			{
					cm.dispose();
					cm.openNpc(9000055, "蜗牛副本_奖励领取");
			}
			if (selection == 3) 
			{
					cm.dispose();
					cm.playerMessage(1,"积分已更新");
			}
		}
	}
}
//---------------------------------------------------------------------------
var acc = "#fEffect/CharacterEff/1112903/0/0#";//红桃心
var aaa = "#fUI/UIWindow.img/Quest/icon9/0#";//红色右箭头
var zzz = "#fUI/UIWindow.img/Quest/icon8/0#";//蓝色右箭头
var sss = "#fUI/UIWindow.img/QuestIcon/3/0#";//选择道具
var 蓝色角点 = "#fUI/UIWindow.img/PvP/Scroll/enabled/next2#";
var 蓝色箭头 = "#fUI/UIWindow/Quest/icon2/7#";
var 红色箭头 = "#fUI/UIWindow/Quest/icon6/7#";
var 圆形 = "#fUI/UIWindow/Quest/icon3/6#";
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
var 蓝色角点 = "#fUI/UIWindow.img/PvP/Scroll/enabled/next2#";
var 草莓 = "#fUI/GuildMark/Mark/Plant/00003000/1#"; // 红色草莓
var 草莓1 = "#fUI/GuildMark/Mark/Plant/00003000/10#"; // 淡蓝色草莓
var 草莓2 = "#fUI/GuildMark/Mark/Plant/00003000/11#"; // 紫色草莓
var 草莓3 = "#fUI/GuildMark/Mark/Plant/00003000/15#"; // 白色草莓
var 草莓4 = "#fUI/GuildMark/Mark/Plant/00003000/3#"; // 黄色草莓
var 草莓5 = "#fUI/GuildMark/Mark/Plant/00003000/8#"; // 绿色草莓
var 小黄星 = "#fItem/Etc/0427/04270001/Icon9/0#";  //
var 彩虹 ="#fEffect/ItemEff/1071085/effect/walk1/2#";
var 大黄星 = "#fItem/Etc/0427/04270001/Icon9/1#";  //
var 小兔 = "#fEffect/CharacterEff/1112960/3/0#";  //邪恶小兔 【小】
var 小水滴 = "#fItem/Etc/0427/04270001/Icon10/5#";  //
var 大水滴 = "#fItem/Etc/0427/04270001/Icon10/4#";  //
var 红爱心 ="#fEffect/CharacterEff/1112905/0/1#";
var 金币图标 = "#fUI/UIWindow.img/QuestIcon/7/0#";
var aaa = "#fUI/UIWindow.img/Quest/icon9/0#";
var zzz = "#fUI/UIWindow.img/Quest/icon8/0#";
var sss = "#fUI/UIWindow.img/QuestIcon/3/0#";