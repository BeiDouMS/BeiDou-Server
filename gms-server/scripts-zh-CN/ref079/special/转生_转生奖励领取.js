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

var 转生10次奖励ID =1113092;
var 转生30次奖励ID =1113015;
var 转生50次奖励ID =1113028;
var 转生100次奖励ID =1012457;
var 转生150次奖励ID =1012331;
var 转生10次奖励属性 = 30;
var 转生30次奖励属性 = 50;
var 转生50次奖励属性 = 80;
var 转生100次奖励属性 = 110;
var 转生150次奖励属性 = 150;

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
			
			
				var add = "你想领取哪个奖励?\r\n";
				add += "当前转生次数: #r"+cm.getPlayer().getjf4()+"次\r\n";
				add += "#L1##v"+转生10次奖励ID+"##d"+正方箭头+" #r[转生10次] #b全属性"+转生10次奖励属性+"戒指#l\r\n";
				add += "#L2##v"+转生30次奖励ID+"##d"+正方箭头+" #r[转生30次] #b全属性"+转生30次奖励属性+"戒指#l\r\n";
				add += "#L3##v"+转生50次奖励ID+"##d"+正方箭头+" #r[转生50次] #b全属性"+转生50次奖励属性+"戒指#l\r\n";
				add += "#L4##v"+转生100次奖励ID+"##d"+正方箭头+" #r[转生100次] #b全属性"+转生100次奖励属性+"点装脸饰#l\r\n";
				add += "#L5##v"+转生150次奖励ID+"##d"+正方箭头+" #r[转生150次] #b全属性"+转生150次奖励属性+"脸饰#l\r\n";
				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
				if(cm.getPlayer().getjf4() >= 10)
				{
					if(!cm.getPlayer().getPrizeLog("转生10次奖励"))
					{
						cm.gainItem(转生10次奖励ID,转生10次奖励属性,转生10次奖励属性,转生10次奖励属性,转生10次奖励属性,转生10次奖励属性,转生10次奖励属性,转生10次奖励属性,转生10次奖励属性,0,0,0,0,0,0,0,"无法强化");
						cm.playerMessage(1,"领取成功"); 
						cm.getPlayer().setPrizeLog("转生10次奖励");
						cm.dispose();
					}
					else
					{
						cm.playerMessage(1,"你已经领过这个奖励了"); 
						cm.dispose();
					}
				}
				else
				{
					cm.dispose();
					cm.playerMessage(1,"转生次数不足"); 
				}
			}
			if (selection == 2) 
			{
				if(cm.getPlayer().getjf4() >= 30)
				{
					if(!cm.getPlayer().getPrizeLog("转生30次奖励"))
					{
						cm.gainItem(转生30次奖励ID,转生30次奖励属性,转生30次奖励属性,转生30次奖励属性,转生30次奖励属性,转生30次奖励属性,转生30次奖励属性,转生30次奖励属性,转生30次奖励属性,0,0,0,0,0,0,0,"无法强化");
						cm.playerMessage(1,"领取成功"); 
						cm.getPlayer().setPrizeLog("转生30次奖励");
						cm.dispose();
					}
					else
					{
						cm.playerMessage(1,"你已经领过这个奖励了"); 
						cm.dispose();
					}
				}
				else
				{
					cm.dispose();
					cm.playerMessage(1,"转生次数不足"); 
				}
			}
			if (selection == 3) 
			{
				if(cm.getPlayer().getjf4() >= 50)
				{
					if(!cm.getPlayer().getPrizeLog("转生50次奖励"))
					{
						cm.gainItem(转生50次奖励ID,转生50次奖励属性,转生50次奖励属性,转生50次奖励属性,转生50次奖励属性,转生50次奖励属性,转生50次奖励属性,转生50次奖励属性,转生50次奖励属性,0,0,0,0,0,0,0,"无法强化");
						cm.playerMessage(1,"领取成功"); 
						cm.getPlayer().setPrizeLog("转生50次奖励");
						cm.dispose();
					}
					else
					{
						cm.playerMessage(1,"你已经领过这个奖励了"); 
						cm.dispose();
					}
				}
				else
				{
					cm.dispose();
					cm.playerMessage(1,"转生次数不足"); 
				}
			}
			if (selection == 4) 
			{
				if(cm.getPlayer().getjf4() >= 100)
				{
					if(!cm.getPlayer().getPrizeLog("转生100次奖励"))
					{
						cm.gainItem(转生100次奖励ID,转生100次奖励属性,转生100次奖励属性,转生100次奖励属性,转生100次奖励属性,转生100次奖励属性,转生100次奖励属性,转生100次奖励属性,转生100次奖励属性,0,0,0,0,0,0,0,"无法强化");
						cm.playerMessage(1,"领取成功"); 
						cm.getPlayer().setPrizeLog("转生100次奖励");
						cm.dispose();
					}
					else
					{
						cm.playerMessage(1,"你已经领过这个奖励了"); 
						cm.dispose();
					}
				}
				else
				{
					cm.dispose();
					cm.playerMessage(1,"转生次数不足"); 
				}
			}
			if (selection == 5) 
			{
				if(cm.getPlayer().getjf4() >= 150)
				{
					if(!cm.getPlayer().getPrizeLog("转生150次奖励"))
					{
						cm.gainItem(转生150次奖励ID,转生150次奖励属性,转生150次奖励属性,转生150次奖励属性,转生150次奖励属性,转生150次奖励属性,转生150次奖励属性,转生150次奖励属性,转生150次奖励属性,0,0,0,0,0,0,0,"无法强化");
						cm.playerMessage(1,"领取成功"); 
						cm.getPlayer().setPrizeLog("转生150次奖励");
						cm.dispose();
					}
					else
					{
						cm.playerMessage(1,"你已经领过这个奖励了"); 
						cm.dispose();
					}
				}
				else
				{
					cm.dispose();
					cm.playerMessage(1,"转生次数不足"); 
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