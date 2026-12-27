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

var V1物品奖励 = [4000081,4000403,2430402,2430047,4031095,4031142,2028074,2614000];
var V1物品奖励数量 = [100,100,1,1,1,1,1,10];
var V1点券奖励数量= 100000 ;
var V1金币数量=10000000;

var V2物品奖励 = [4000081,4000403,2430402,2430047,4031095,4031142,2028074,2614000];
var V2物品奖励数量 = [200,200,2,2,2,2,2,20];
var V2点券奖励数量= 200000 ;
var V2金币数量=20000000;


var V3物品奖励 = [4000081,4000403,2430402,2430047,4031095,4031142,2028074,2614000];
var V3物品奖励数量 = [300,300,3,3,3,3,3,30];
var V3点券奖励数量= 300000 ;
var V3金币数量=30000000;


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
			
			
				var add = "   \t\t"+彩虹+"  #e#d VIP每日礼包 #k#n  #r  "+彩虹+"#b#k#n\r\r\n";
				add += "                 #r[ #d你需要做些什么呢 #r]\r\n";
				add += "\r\n"
				add += "\t\t  #L1##d"+正方箭头+" #b领取白银会员礼包#l\r\n";
				add += "\t\t  #L2##d"+正方箭头+" #b领取黄金会员礼包#l\r\n";
				add += "\t\t  #L3##d"+正方箭头+" #b领取钻石会员礼包#l\r\n";
				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
				if(cm.haveItem(4031274,1) && cm.getBossLog("白银会员每日礼包") ==0)
				{
					cm.gainMeso(V1金币数量);
					cm.gainNX(V1点券奖励数量);
					var add = "领取成功！";
					for(var i=0;i < V1物品奖励.length;i++)
					{
						cm.gainItem(V1物品奖励[i],V1物品奖励数量[i]);
						add +="#v"+V1物品奖励[i]+"# x "+V1物品奖励数量[i]+"";
					}
					cm.sendSimple(add);
					cm.setBossLog("白银会员每日礼包");
					cm.setBossLog("活跃度");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "你不是白银会员，或者你今天已经领取过了"); 
					cm.dispose();
				}
			}
			if (selection == 2) 
			{
				if(cm.haveItem(4031275,1) && cm.getBossLog("黄金会员每日礼包") ==0)
				{
					cm.gainMeso(V2金币数量);
					cm.gainNX(V2点券奖励数量);
					var add = "领取成功！";
					for(var i=0;i < V2物品奖励.length;i++)
					{
						cm.gainItem(V2物品奖励[i],V2物品奖励数量[i]);
						add +="#v"+V2物品奖励[i]+"# x "+V2物品奖励数量[i]+"";
					}
					cm.sendSimple(add);
					cm.setBossLog("黄金会员每日礼包");
					cm.setBossLog("活跃度");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "你不是黄金会员，或者你今天已经领取过了"); 
					cm.dispose();
				}
			}
			if (selection == 3) 
			{
				if(cm.haveItem(4031276,1) && cm.getBossLog("钻石会员每日礼包") ==0)
				{
					cm.gainMeso(V3金币数量);
					cm.gainNX(V3点券奖励数量);
					var add = "领取成功！";
					for(var i=0;i < V3物品奖励.length;i++)
					{
						cm.gainItem(V3物品奖励[i],V3物品奖励数量[i]);
						add +="#v"+V3物品奖励[i]+"# x "+V3物品奖励数量[i]+"";
					}
					cm.sendSimple(add);
					cm.setBossLog("钻石会员每日礼包");
					cm.setBossLog("活跃度");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "你不是钻石会员，或者你今天已经领取过了"); 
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