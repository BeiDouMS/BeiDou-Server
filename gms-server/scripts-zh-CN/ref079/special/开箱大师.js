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

var 普通饰品宝箱ID = 2430402;
var 高级饰品宝箱ID = 2430026;
var 普通武器宝箱ID = 2430047;
var 高级武器宝箱ID = 2430051;
var 怪物卡片宝箱ID = 4031142;
var 普通矿石宝箱ID = 4031095;
var 高级矿石宝箱ID = 4031096;
var 创世宝箱ID=2430384;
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
			
			
				var add = "#k你想打开哪种宝箱?";
				add += "\r\n";
				add += "\r\n"
				add += "#L1##v"+普通饰品宝箱ID+"##b#z"+普通饰品宝箱ID+"##r[#c"+普通饰品宝箱ID+"#个]#l #L2##v"+高级饰品宝箱ID+"##b#z"+高级饰品宝箱ID+"##r[#c"+高级饰品宝箱ID+"#个]#l\r\n";
				add += "#L3##v"+普通武器宝箱ID+"##b#z"+普通武器宝箱ID+"##r[#c"+普通武器宝箱ID+"#个]#l #L4##v"+高级武器宝箱ID+"##b#z"+高级武器宝箱ID+"##r[#c"+高级武器宝箱ID+"#个]#l\r\n";				
				add += "#L7##v"+怪物卡片宝箱ID+"##b#z"+怪物卡片宝箱ID+"##r[#c"+怪物卡片宝箱ID+"#个]#l #L8##v"+普通矿石宝箱ID+"##b#z"+普通矿石宝箱ID+"##r[#c"+普通矿石宝箱ID+"#个]#l\r\n";
				add += "#L9##v"+高级矿石宝箱ID+"##b#z"+高级矿石宝箱ID+"##r[#c"+高级矿石宝箱ID+"#个]#l #L10##v"+创世宝箱ID+"##b#z"+创世宝箱ID+"##r[#c"+创世宝箱ID+"#个]#l\r\n";
				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
					cm.dispose();
					cm.openNpc(1500005, "开箱-普通饰品宝箱");
			}
			if (selection == 2) 
			{
					cm.dispose();
					cm.openNpc(1500005, "开箱-高级饰品宝箱");
			}
			if (selection == 3) 
			{
					cm.dispose();
					cm.openNpc(1500005, "开箱-普通武器宝箱");
			}
			if (selection == 4) 
			{
					cm.dispose();
					cm.openNpc(1500005, "开箱-高级武器宝箱");
			}
			if (selection == 5) 
			{
					cm.sendOk("暂未开放");
					cm.dispose();
			}
			if (selection == 6) 
			{
					cm.sendOk("暂未开放");
					cm.dispose();
			}
			if (selection == 7) 
			{
					cm.dispose();
					cm.openNpc(1500005, "开箱-怪物卡片宝箱");
			}
			if (selection == 8) 
			{
					cm.dispose();
					cm.openNpc(1500005, "开箱-普通矿石宝箱");
			}
			if (selection == 9) 
			{
					cm.dispose();
					cm.openNpc(1500005, "开箱-高级矿石宝箱");
			}
			if (selection == 10) 
			{
					cm.dispose();
					cm.openNpc(1500005, "开箱-创世宝箱");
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