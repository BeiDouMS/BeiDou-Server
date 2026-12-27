/* var 美化1 = "#fUI/ChatBalloon.img/pet/120/nw#";//选择道具
var 美化3 = "#fUI/ChatBalloon.img/pet/120/ne#";//选择道具
var 美化2 = "#fUI/ChatBalloon.img/pet/120/n#";//选择道具
var 美化4 = "#fUI/ChatBalloon.img/pet/120/sw#";//选择道具
var 美化5 = "#fUI/ChatBalloon.img/pet/120/se#";//选择道具
var 美化6 = "#fUI/ChatBalloon.img/pet/120/s#";//选择道具
var 美化7 = "#fUI/ChatBalloon.img/156/arrow#";//选择道具 */
var 金猪地图=390001000;
var chosenMap = -1;
var monsters = 0;
var towns = 0;
var bosses = 0;
var fuben = 0;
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
			
			
				var add = "   \t\t"+彩虹+"  #e#d 每日大金猪 #k#n  #r  "+彩虹+"#b#k#n\r\r\n";
				add += "               #r[ #d每日一分钟 材料轻轻松 #r]\r\n";
				add += "     #b每次进入有一分钟的时间 击杀金猪可随机掉落材料\r\n\r\n"
				add += "\t\t #L1##d"+正方箭头+" #r我准备好了！冲冲冲！gogogo#l\r\n";
				add += "\t\t #L2##d"+正方箭头+" #r我是白银会员！再冲一次！gogogo#l\r\n";
				add += "\t\t #L3##d"+正方箭头+" #r我是黄金会员！还冲一次！gogogo#l\r\n";
				add += "\t\t #L4##d"+正方箭头+" #r我是钻石会员！一次冲爽！gogogo#l\r\n";
				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
					if(cm.getBossLog("每日大金猪") <=0)
					{
						cm.warp(金猪地图,0);
						cm.playerMessage(1, "猎杀时刻！");
						cm.setBossLog("每日大金猪");
						cm.dispose();
					}
					else
					{
						cm.playerMessage(1, "你今天已经冲过了，开通更高级别的会员，可以获得更多的金猪副本进入机会！");
						cm.dispose();
					}
			}
			if (selection == 2) 
			{
				if(cm.haveItem(4031274))
				{
					if(cm.getBossLog("每日大金猪VIP1") <=0)
					{
						cm.warp(金猪地图,0);
						cm.playerMessage(1, "猎杀时刻！");
						cm.setBossLog("每日大金猪VIP1");
						cm.喇叭(2,"【每日大金猪】 尊贵的白银会员 "+cm.getChar().getName()+" 通过特权再一次的进入了金猪副本！");
						cm.dispose();
					}
					else
					{
						cm.playerMessage(1, "你今天已经冲过了，开通更高级的会员，可以获得更多的金猪副本进入机会！");
						cm.dispose();
					}
				}
				else
				{
					cm.playerMessage(1, "你不是白银会员，不能进入！");
					cm.dispose();
				}
			}
			if (selection == 3) 
			{
				if(cm.haveItem(4031275))
				{
					if(cm.getBossLog("每日大金猪VIP2") <=0)
					{
						cm.warp(金猪地图,0);
						cm.playerMessage(1, "猎杀时刻！");
						cm.setBossLog("每日大金猪VIP2");
						cm.喇叭(2,"【每日大金猪】 尊贵的黄金会员 "+cm.getChar().getName()+" 通过特权再一次的进入了金猪副本！");
						cm.dispose();
					}
					else
					{
						cm.playerMessage(1, "你今天已经冲过了，开通更高级的会员，可以获得更多的金猪副本进入机会！");
						cm.dispose();
					}
				}
				else
				{
					cm.playerMessage(1, "你不是黄金会员，不能进入！");
					cm.dispose();
				}
			}
			if (selection == 4) 
			{
				if(cm.haveItem(4031276))
				{
					if(cm.getBossLog("每日大金猪VIP3") <=0)
					{
						cm.warp(金猪地图,0);
						cm.playerMessage(1, "猎杀时刻！");
						cm.setBossLog("每日大金猪VIP3");
						cm.喇叭(2,"【每日大金猪】 尊贵的钻石会员 "+cm.getChar().getName()+" 通过特权再一次的进入了金猪副本！");
						cm.dispose();
					}
					else
					{
						cm.playerMessage(1, "尊贵的钻石会员，你今天次数已耗尽，请明天再来！");
						cm.dispose();
					}
				}
				else
				{
					cm.playerMessage(1, "你不是钻石会员，不能进入！");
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