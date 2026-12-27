//远古天际工作室 QQ 782772124
importPackage(java.util);
importPackage(Packages.client);
importPackage(Packages.server);
importPackage(Packages.tools);
importPackage(Packages.tools.packet);
var 小金币 = "#fUI/UIWindow.img/Item/BtCoin/normal/0#";
var 消耗物品ID =2049401;
var 消耗物品ID2=2340000;
var 鉴定消耗 = 2000;
var 随机数=0;
var 每次提升增加次数 = 1;
var 暴击触发额外次数 = 5;
//全属性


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
			
			if(cm.getInventory(1).getItem(1) != null)
			{
				itt = cm.getInventory(1).getItem(1).copy();
				var add = "";
				add += "当前装备为：#v"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n";
				add += "当前装备可砸卷次数：#b"+itt.getUpgradeSlots()+"\r\n";
				add += "#k本次提升需要消耗：1个#v"+消耗物品ID+"#"+"1个#v"+消耗物品ID2+"#\r\n";
				add += "#r最高只能砸卷100次，超过装备可能会失效！\r\n\r\n";
				add += "#L1##d"+蓝色箭头+红色箭头+" #b提升次数#l\r\n";
				cm.sendSimple(add);
			}
			else
			{
				cm.playerMessage(1, "请将需要提升的装备放在装备栏第一格"); 
				cm.dispose();
			}
		}
//------------------------------------------------------------------------

		else if (status == 1) 
		{
			if (selection == 1) 
			{
				if(cm.getInventory(1).getItem(1) != null)
				{
					if(cm.haveItem(消耗物品ID) >= 1 && cm.haveItem(消耗物品ID2) >=1)
					{
						if(cm.getInventory(1).getItem(1).getOwner() == "觉醒")
						{
							cm.playerMessage(1, "已觉醒的装备不能再进行强化，洗练，鉴定等操作"); 
							cm.dispose();
						}
						else
						{
							// 判断是否为时装
							if(cm.isCash(cm.getInventory(1).getItem(1).getItemId()) == false)
							{
								cm.gainItem(消耗物品ID,-1);
								cm.gainItem(消耗物品ID2,-1);
								cm.setBossLog("活跃度");
								
								var itemId1 = cm.getInventory(1).getItem(1).getItemId();
								var item = cm.getInventory(1).getItem(1).copy();
								var ii = Packages.server.MapleItemInformationProvider.getInstance();
								var type =  Packages.constants.GameConstants.getInventoryType(itemId1);
								
								sj = Math.floor(Math.random()*11);
								if(sj == 10)
								{
									item.setUpgradeSlots(item.getUpgradeSlots()+暴击触发额外次数);
									
									cm.ShowWZEffect("Effect/BasicEff.img/SkillBook/Success/0"); //成功
									cm.喇叭(2,"【砸卷次数提升】 牛逼啊！玩家"+cm.getPlayer().getName()+"在提升装备砸卷次数时触发了暴击一次性提升了"+暴击触发额外次数+"次！大家恭喜他吧！");
									cm.changeMusic("BgmEventEU.img/Anniv1"); 
									cm.给指定地图发公告(cm.当前地图ID(),"【砸卷次数提升】 牛逼啊！玩家"+cm.getPlayer().getName()+"在提升装备砸卷次数时触发了暴击一次性提升了"+暴击触发额外次数+"次！大家恭喜他吧！",5120009);
									cm.playerMessage(1, "升级成功！\r\n当前装备剩余砸卷次数"+item.getUpgradeSlots()); 
									cm.dispose();
									MapleInventoryManipulator.removeFromSlot(cm.getC(),type,1,1, false);
									MapleInventoryManipulator.addFromDrop(cm.getC(), item,false);
									cm.openNpc(9390123,"提升砸卷次数");
								}
								else
								{
									item.setUpgradeSlots(item.getUpgradeSlots()+每次提升增加次数);
									
									cm.ShowWZEffect("Effect/BasicEff.img/SkillBook/Success/0"); //成功
									cm.喇叭(2,"【砸卷次数提升】 恭喜玩家"+cm.getPlayer().getName()+"提升了装备的砸卷次数！");
									cm.playerMessage(1, "升级成功！\r\n当前装备剩余砸卷次数"+item.getUpgradeSlots()); 
									cm.dispose();
									MapleInventoryManipulator.removeFromSlot(cm.getC(),type,1,1, false);
									MapleInventoryManipulator.addFromDrop(cm.getC(), item,false);
									cm.openNpc(9390123,"提升砸卷次数");
								}
							}
							else
							{
								cm.playerMessage(1, "时装不能提升！"); 
								cm.dispose();
							}
						}
					}
					else
					{
						cm.playerMessage(1, "你的卷轴不够啊，没法给你提升！\r\n提升需要消耗\r\n1张提升装备砸卷次数卷轴\r\n1张祝福卷轴"); 
						cm.dispose();
					}
				}
				else
				{
					cm.playerMessage(1, "请将需要提升的装备放在装备栏第一格"); 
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