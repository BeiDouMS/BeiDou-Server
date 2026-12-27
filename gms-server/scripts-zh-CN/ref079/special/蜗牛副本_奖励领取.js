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

//第一个ID为属性装备,请填写装备代码
//第2个-第5个为其它装备
var 累计充值100 =[1113092,4001126,4001126,4001126,4001126];
var 累计充值300 =[1113092,4001126,4001126,4001126,4001126];
var 累计充值500 =[1113092,4001126,4001126,4001126,4001126];
var 累计充值1000 =[1113092,4001126,4001126,4001126,4001126];
var 累计充值2000 =[1113092,4001126,4001126,4001126,4001126];
var 累计充值5000 =[1113092,4001126,4001126,4001126,4001126];
var 累计充值10000 =[1113092,4001126,4001126,4001126,4001126];

//要和奖励物品数量对应,第一个是装备 一定要为1
var 累充100奖励数量=[1,1,1,1,1];
var 累充300奖励数量=[1,1,1,1,1];
var 累充500奖励数量=[1,1,1,1,1];
var 累充1000奖励数量=[1,1,1,1,1];
var 累充2000奖励数量=[1,1,1,1,1];
var 累充5000奖励数量=[1,1,1,1,1];
var 累充10000奖励数量=[1,1,1,1,1];

//这里是设置属性装备的全属性
var 累充100装备属性 = 30;
var 累充300装备属性 = 50;
var 累充500装备属性 = 80;
var 累充1000装备属性 = 110;
var 累充2000装备属性 = 150;
var 累充5000装备属性 = 150;
var 累充10000装备属性 = 150;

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
function start() 
{
	if(FY9 == "怀旧岛单机交流群免费分享" && FY7=="┃唯一QQ: 782772124┃")
	{
		status = -1;
		action(1, 0, 0); 
	}
	else
	{
		cm.sendOk("请勿更改版权信息, 否则脚本将无法使用");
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
			
			
				var add = "你想领取哪个奖励?\r\n";
				add += "当前累计充值: #r"+cm.getmoneym()+"元\r\n";
				add += "#L1##b全属性"+累充100装备属性+"#v"+累计充值100[0]+"##g#e/ #n#v"+累计充值100[1]+"##v"+累计充值100[2]+"##v"+累计充值100[3]+"##v"+累计充值100[4]+"##l\r\n#L1##r[累充100元] #b领取以上奖励\r\n\r\n";
				add += "#L2##b全属性"+累充300装备属性+"#v"+累计充值300[0]+"##g#e/ #n#v"+累计充值300[1]+"##v"+累计充值300[2]+"##v"+累计充值300[3]+"##v"+累计充值300[4]+"##l\r\n#L2##r[累充300元] #b领取以上奖励\r\n\r\n";
				add += "#L3##b全属性"+累充500装备属性+"#v"+累计充值500[0]+"##g#e/ #n#v"+累计充值500[1]+"##v"+累计充值500[2]+"##v"+累计充值500[3]+"##v"+累计充值500[4]+"##l\r\n#L3##r[累充500元] #b领取以上奖励\r\n\r\n";
				add += "#L4##b全属性"+累充1000装备属性+"#v"+累计充值1000[0]+"##g#e/ #n#v"+累计充值1000[1]+"##v"+累计充值1000[2]+"##v"+累计充值1000[3]+"##v"+累计充值1000[4]+"##l\r\n#L4##r[累充1000元] #b领取以上奖励\r\n\r\n";
				add += "#L5##b全属性"+累充2000装备属性+"#v"+累计充值2000[0]+"##g#e/ #n#v"+累计充值2000[1]+"##v"+累计充值2000[2]+"##v"+累计充值2000[3]+"##v"+累计充值2000[4]+"##l\r\n#L5##r[累充2000元] #b领取以上奖励\r\n\r\n";
				add += "#L6##b全属性"+累充5000装备属性+"#v"+累计充值5000[0]+"##g#e/ #n#v"+累计充值5000[1]+"##v"+累计充值5000[2]+"##v"+累计充值5000[3]+"##v"+累计充值5000[4]+"##l\r\n#L6##r[累充5000元] #b领取以上奖励\r\n\r\n";
				add += "#L7##b全属性"+累充10000装备属性+"#v"+累计充值10000[0]+"##g#e/ #n#v"+累计充值10000[1]+"##v"+累计充值10000[2]+"##v"+累计充值10000[3]+"##v"+累计充值10000[4]+"##l\r\n#L7##r[累充10000元] #b领取以上奖励\r\n\r\n";
				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
				if(cm.getmoneym() >= 100)
				{
					if(!cm.getPlayer().getPrizeLog("累计充值100X"))
					{
						cm.gainItem(累计充值100[0],累充100装备属性,累充100装备属性,累充100装备属性,累充100装备属性,累充100装备属性,累充100装备属性,累充100装备属性,累充100装备属性,0,0,0,0,0,0,0,"累充100奖励");
						cm.gainItem(累计充值100[1],累充100奖励数量[1]);
						cm.gainItem(累计充值100[2],累充100奖励数量[2]);
						cm.gainItem(累计充值100[3],累充100奖励数量[3]);
						cm.gainItem(累计充值100[4],累充100奖励数量[4]);
						cm.playerMessage(1,"领取成功"); 
						cm.getPlayer().setPrizeLog("累计充值100");
						cm.给指定地图发公告(910000000,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值100元的奖励!牛逼!",5120009);
						cm.喇叭(3,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值100元的奖励!牛逼!");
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
				if(cm.getmoneym() >= 300)
				{
					if(!cm.getPlayer().getPrizeLog("累计充值300"))
					{
						cm.gainItem(累计充值300[0],累充300装备属性,累充300装备属性,累充300装备属性,累充300装备属性,累充300装备属性,累充300装备属性,累充300装备属性,累充300装备属性,0,0,0,0,0,0,0,"累充300奖励");
						cm.gainItem(累计充值300[1],累充300奖励数量[1]);
						cm.gainItem(累计充值300[2],累充300奖励数量[2]);
						cm.gainItem(累计充值300[3],累充300奖励数量[3]);
						cm.gainItem(累计充值300[4],累充300奖励数量[4]);
						cm.playerMessage(1,"领取成功"); 
						cm.getPlayer().setPrizeLog("累计充值300");
						cm.给指定地图发公告(910000000,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值300元的奖励!牛逼!",5120009);
						cm.喇叭(3,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值300元的奖励!牛逼!");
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
				if(cm.getmoneym() >= 500)
				{
					if(!cm.getPlayer().getPrizeLog("累计充值500"))
					{
						cm.gainItem(累计充值500[0],累充500装备属性,累充500装备属性,累充500装备属性,累充500装备属性,累充500装备属性,累充500装备属性,累充500装备属性,累充500装备属性,0,0,0,0,0,0,0,"累充500奖励");
						cm.gainItem(累计充值500[1],累充500奖励数量[1]);
						cm.gainItem(累计充值500[2],累充500奖励数量[2]);
						cm.gainItem(累计充值500[3],累充500奖励数量[3]);
						cm.gainItem(累计充值500[4],累充500奖励数量[4]);
						cm.playerMessage(1,"领取成功"); 
						cm.getPlayer().setPrizeLog("累计充值500");
						cm.给指定地图发公告(910000000,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值500元的奖励!牛逼!",5120009);
						cm.喇叭(3,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值500元的奖励!牛逼!");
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
				if(cm.getmoneym() >= 1000)
				{
					if(!cm.getPlayer().getPrizeLog("累计充值1000"))
					{
						cm.gainItem(累计充值1000[0],累充1000装备属性,累充1000装备属性,累充1000装备属性,累充1000装备属性,累充1000装备属性,累充1000装备属性,累充1000装备属性,累充1000装备属性,0,0,0,0,0,0,0,"累充1000奖励");
						cm.gainItem(累计充值1000[1],累充1000奖励数量[1]);
						cm.gainItem(累计充值1000[2],累充1000奖励数量[2]);
						cm.gainItem(累计充值1000[3],累充1000奖励数量[3]);
						cm.gainItem(累计充值1000[4],累充1000奖励数量[4]);
						cm.playerMessage(1,"领取成功"); 
						cm.getPlayer().setPrizeLog("累计充值1000");
						cm.给指定地图发公告(910000000,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值1000元的奖励!牛逼!",5120009);
						cm.喇叭(3,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值1000元的奖励!牛逼!");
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
				if(cm.getmoneym() >= 2000)
				{
					if(!cm.getPlayer().getPrizeLog("累计充值2000"))
					{
						cm.gainItem(累计充值2000[0],累充2000装备属性,累充2000装备属性,累充2000装备属性,累充2000装备属性,累充2000装备属性,累充2000装备属性,累充2000装备属性,累充2000装备属性,0,0,0,0,0,0,0,"累充2000奖励");
						cm.gainItem(累计充值2000[1],累充2000奖励数量[1]);
						cm.gainItem(累计充值2000[2],累充2000奖励数量[2]);
						cm.gainItem(累计充值2000[3],累充2000奖励数量[3]);
						cm.gainItem(累计充值2000[4],累充2000奖励数量[4]);
						cm.playerMessage(1,"领取成功"); 
						cm.getPlayer().setPrizeLog("累计充值2000");
						cm.给指定地图发公告(910000000,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值2000元的奖励!牛逼!",5120009);
						cm.喇叭(3,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值2000元的奖励!牛逼!");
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
			if (selection == 6) 
			{
				if(cm.getmoneym() >= 5000)
				{
					if(!cm.getPlayer().getPrizeLog("累计充值5000"))
					{
						cm.gainItem(累计充值5000[0],累充5000装备属性,累充5000装备属性,累充5000装备属性,累充5000装备属性,累充5000装备属性,累充5000装备属性,累充5000装备属性,累充5000装备属性,0,0,0,0,0,0,0,"累充5000奖励");
						cm.gainItem(累计充值5000[1],累充5000奖励数量[1]);
						cm.gainItem(累计充值5000[2],累充5000奖励数量[2]);
						cm.gainItem(累计充值5000[3],累充5000奖励数量[3]);
						cm.gainItem(累计充值5000[4],累充5000奖励数量[4]);
						cm.playerMessage(1,"领取成功"); 
						cm.getPlayer().setPrizeLog("累计充值5000");
						cm.给指定地图发公告(910000000,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值5000元的奖励!牛逼!",5120009);
						cm.喇叭(3,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值5000元的奖励!牛逼!");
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
			if (selection == 7) 
			{
				if(cm.getmoneym() >= 10000)
				{
					if(!cm.getPlayer().getPrizeLog("累计充值10000"))
					{
						cm.gainItem(累计充值10000[0],累充10000装备属性,累充10000装备属性,累充10000装备属性,累充10000装备属性,累充10000装备属性,累充10000装备属性,累充10000装备属性,累充10000装备属性,0,0,0,0,0,0,0,"累充10000奖励");
						cm.gainItem(累计充值10000[1],累充10000奖励数量[1]);
						cm.gainItem(累计充值10000[2],累充10000奖励数量[2]);
						cm.gainItem(累计充值10000[3],累充10000奖励数量[3]);
						cm.gainItem(累计充值10000[4],累充10000奖励数量[4]);
						cm.playerMessage(1,"领取成功"); 
						cm.getPlayer().setPrizeLog("累计充值10000");
						cm.给指定地图发公告(910000000,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值10000元的奖励!牛逼!",5120009);
						cm.喇叭(3,"恭喜玩家"+cm.getPlayer().getName()+"领取了累计充值10000元的奖励!牛逼!");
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