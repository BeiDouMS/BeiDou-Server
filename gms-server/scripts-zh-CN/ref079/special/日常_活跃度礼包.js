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

var 活跃度10奖励物品ID=[4000089,4001126,4031095,4031142,2022991,2614000];
var 活跃度10奖励物品数量=[10,500,1,1,50,10];
var 活跃度10金币奖励=1000000;
var 活跃度10点券奖励=10000;

var 活跃度50奖励物品ID=[4000089,4001126,4031095,4031142,2022991,2614000];
var 活跃度50奖励物品数量=[20,1000,1,1,50,15];
var 活跃度50金币奖励=1000000;
var 活跃度50点券奖励=20000;

var 活跃度50奖励物品ID=[4000089,4001126,4031095,4031142,2022991,2614000,2430402];
var 活跃度50奖励物品数量=[20,1000,1,1,50,15,1];
var 活跃度100金币奖励=1000000;
var 活跃度100点券奖励=20000;

function start() {
    status = -1;
    action(1, 0, 0);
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
			
			
				var add = "   \t\t"+彩虹+"  #e#d 活跃度礼包 #k#n  #r  "+彩虹+"#b#k#n\r\r\n";
				add += "               #r[#d 今日活跃度：#d[#b"+cm.getBossLog("活跃度")+"/100#d]点 #r]\r\n";
				add += "    #d每天通过完成各类#r任务#d,#r副本#d,#rBOSS#d,#r打野#d等获取活跃度\r\n"
				add += "       #d获取的活跃度最后可以在这里兑换成各种奖励\r\n"
				add += "                #d每天#r凌晨12点重置#d活跃度\r\n\r\n"
				add += "#L1##d"+正方箭头+" #b领取10点活跃度礼包#l\r\n";
				add += "#L2##d"+正方箭头+" #b领取50点活跃度礼包#l\r\n";
				add += "#L3##d"+正方箭头+" #b领取100点活跃度礼包#l\r\n";
				add += "\r\n";
				add += "\r\n     "+花草+红爱心+红爱心+红爱心+花草1;
				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
				if(cm.getBossLog("活跃度")>= 10 && cm.getBossLog("活跃度10每日礼包") ==0)
				{
					cm.gainMeso(活跃度10金币奖励);
					cm.gainNX(活跃度10点券奖励);
					var add = "领取成功！";
					for(var i=0;i < 活跃度10奖励物品ID.length;i++)
					{
						cm.gainItem(活跃度10奖励物品ID[i],活跃度10奖励物品数量[i]);
						add +="#v"+活跃度10奖励物品ID[i]+"# x "+活跃度10奖励物品数量[i]+"";
					}
					cm.sendSimple(add);
					cm.setBossLog("活跃度10每日礼包");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "活跃度不足，或今天已领取过该礼包"); 
					cm.dispose();
				}
			}
			if (selection == 2) 
			{
				if(cm.getBossLog("活跃度")>= 50 && cm.getBossLog("活跃度50每日礼包") ==0)
				{
					cm.gainMeso(活跃度50金币奖励);
					cm.gainNX(活跃度50点券奖励);
					var add = "领取成功！";
					for(var i=0;i < 活跃度50奖励物品ID.length;i++)
					{
						cm.gainItem(活跃度50奖励物品ID[i],活跃度50奖励物品数量[i]);
						add +="#v"+活跃度50奖励物品ID[i]+"# x "+活跃度50奖励物品数量[i]+"";
					}
					cm.sendSimple(add);
					cm.setBossLog("活跃度50每日礼包");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "活跃度不足，或今天已领取过该礼包"); 
					cm.dispose();
				}
			}
			if (selection == 3) 
			{
				if(cm.getBossLog("活跃度")>= 100 && cm.getBossLog("活跃度100每日礼包") ==0)
				{
					cm.gainMeso(活跃度100金币奖励);
					cm.gainNX(活跃度100点券奖励);
					var add = "领取成功！";
					for(var i=0;i < 活跃度100奖励物品ID.length;i++)
					{
						cm.gainItem(活跃度100奖励物品ID[i],活跃度100奖励物品数量[i]);
						add +="#v"+活跃度100奖励物品ID[i]+"# x "+活跃度100奖励物品数量[i]+"";
					}
					cm.sendSimple(add);
					cm.setBossLog("活跃度100每日礼包");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "活跃度不足，或今天已领取过该礼包"); 
					cm.dispose();
				}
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
var 花草 ="#fEffect/SetEff/208/effect/walk2/4#";
var 花草1 ="#fEffect/SetEff/208/effect/walk2/3#";