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
			
			
				var add = "   \t\t"+彩虹+"  #e#d 副职业系统 #k#n  #r  "+彩虹+"#b#k#n\r\r\n";
				add += "             #r[ #d每个副职业都有不同的特性 #r]\r\n";
				if(cm.getPlayer().getPrizeLog("3级救赎者"))
				{
					add += "#d                 当前副职业: #b3级救赎者\r\n"
				}
				else if(cm.getPlayer().getPrizeLog("2级救赎者"))
				{
					add += "#d                 当前副职业: #b2级救赎者\r\n"
				}
				else if(cm.getPlayer().getPrizeLog("1级救赎者"))
				{
					add += "#d                 当前副职业: #b1级救赎者\r\n"
				}
				else if(cm.getPlayer().getPrizeLog("3级史诗工匠"))
				{
					add += "#d                 当前副职业: #b3级史诗工匠\r\n"
				}
				else if(cm.getPlayer().getPrizeLog("2级史诗工匠"))
				{
					add += "#d                 当前副职业: #b2级史诗工匠\r\n"
				}
				else if(cm.getPlayer().getPrizeLog("1级史诗工匠"))
				{
					add += "#d                 当前副职业: #b1级史诗工匠\r\n"
				}
				else if(cm.getPlayer().getPrizeLog("1级战斗专家"))
				{
					add += "#d                 当前副职业: #b1级战斗专家\r\n"
				}
				else if(cm.getPlayer().getPrizeLog("1级药王"))
				{
					add += "#d                 当前副职业: #b1级药王\r\n"
				}
				else
				{
					add += "#d                 当前副职业: #b未选择\r\n"
				}
				add += "\r\n\r\n"
				add += "\t\t  #L1##d"+正方箭头+" 副职业介绍#l\r\n";
				add += "\t\t  #L2##d"+正方箭头+" 选择副职业#l\r\n";
				//add += "\t\t  #L3##d"+正方箭头+" 升级副职业#l\r\n";
				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
				var add = "\r\n";
				add += "#b[#r救赎者#b]\r\n"
				add += "#b救赎者可以在组队挑战BOSS时复活死亡的队友.\r\n"
				add += "#d1级救赎者 #d- #k每日可复活3次\r\n"
				add += "#d2级救赎者 #d- #k每日可复活5次\r\n"
				add += "#d3级救赎者 #d- #k每日可复活10次\r\n\r\n"
				
				add += "#b[#r史诗工匠#b] - #r暂不开放\r\n"
				add += "#b史诗工匠每日可以无视制作熟练度制作装备\r\n"
				add += "#d1级史诗工匠 #d- #k每日可无视熟练度制作3次\r\n"
				add += "#d2级史诗工匠 #d- #k每日可无视熟练度制作5次\r\n"
				add += "#d3级史诗工匠 #d- #k每日可无视熟练度制作10次\r\n\r\n"
				
				add += "#b[#r战斗专家#b] - #r暂不开放\r\n"
				add += "#b战斗专家每次进行破功突破时可以获得双倍的破攻值\r\n"
				add += "#d1级战斗专家 #d- #k双倍的破攻值\r\n\r\n"
				
				add += "#b[#r药王#b] - #r暂不开放\r\n"
				add += "#b在制作药品时拥有100%的成功率，并且获得双倍数量\r\n"
				add += "#d11级药王 #d- #k双倍的制作数量及100%成功几率\r\n"
				cm.sendSimple(add);
				cm.dispose();
			}
			if (selection == 2) 
			{
				if(cm.getPlayer().getPrizeLog("1级救赎者") ||cm.getPlayer().getPrizeLog("1级战斗专家") || cm.getPlayer().getPrizeLog("1级史诗工匠"))
				{
					cm.sendOk("你已经选择过副职业了,不能再选了!");
					cm.dispose();
				}
				else
				{
					cm.dispose();
					cm.openNpc(9900005,"副职业选择");
				}
			if (selection == 3) 
			{
				cm.dispose();
				cm.sendOk("暂未开放");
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