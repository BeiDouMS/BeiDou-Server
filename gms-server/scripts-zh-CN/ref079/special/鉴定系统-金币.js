/* var 美化1 = "#fUI/ChatBalloon.img/pet/120/nw#";//选择道具
var 美化3 = "#fUI/ChatBalloon.img/pet/120/ne#";//选择道具
var 美化2 = "#fUI/ChatBalloon.img/pet/120/n#";//选择道具
var 美化4 = "#fUI/ChatBalloon.img/pet/120/sw#";//选择道具
var 美化5 = "#fUI/ChatBalloon.img/pet/120/se#";//选择道具
var 美化6 = "#fUI/ChatBalloon.img/pet/120/s#";//选择道具
var 美化7 = "#fUI/ChatBalloon.img/156/arrow#";//选择道具 */
importPackage(java.util);
importPackage(Packages.client);
importPackage(Packages.server);
importPackage(Packages.tools);
importPackage(Packages.tools.packet);
var 小金币 = "#fUI/UIWindow.img/Item/BtCoin/normal/0#";
var 消耗类型="金币";
var 鉴定消耗 = 1000000;
var 随机数=0;
//全属性
var 普通全属性 = 3;
var 稀有全属性 = 5;
var 完美全属性 = 8;
var 卓越全属性 = 12;
var 史诗全属性 = 18;
var 传说全属性 = 25;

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
				var add = "#d当前金币余额：#b"+小金币+cm.判断金币()+"\r\n";
				add += "#d每次鉴定消耗：#b"+小金币+鉴定消耗+"#d"+消耗类型+"\r\n";
				add += "#d金币鉴定最高可随品级为：#r传说\r\n"
				add += "当前装备为：#v"+cm.getInventory(1).getItem(1).getItemId()+"#"
				add += "#L1##d"+蓝色箭头+红色箭头+" #b开始鉴定#l\r\n";
				cm.sendSimple(add);
			}
			else
			{
				cm.playerMessage(1, "请将需要鉴定的装备放在装备栏第一格"); 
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
					x = cm.getInventory(1).getItem(1).copy();
					当前品级 = x.getOwner();
					
					// 判断是否为时装
					if(cm.isCash(cm.getInventory(1).getItem(1).getItemId()) == false)
					{
						// 判断装备是否觉醒
						if(当前品级 == "觉醒")
						{
							
							cm.playerMessage(1, "你的装备已经觉醒，无法再进行鉴定，强化，洗练等操作！"); 
							cm.dispose();
						}
						// 没有鉴定过，执行这一步
						else if(当前品级 == "")
						{
							if(cm.判断金币() >= 鉴定消耗)
							{
								cm.gainMeso(-鉴定消耗);
								cm.setBossLog("活跃度");
								cm.setBossLog("每日装备鉴定次数");
								var 随机数 = Math.floor(Math.random()*100);
								if(随机数 <=30)
								{
									var 署名 = "普通";
									var itemId1 = cm.getInventory(1).getItem(1).getItemId();
									var item = cm.getInventory(1).getItem(1).copy();
									var ii = Packages.server.MapleItemInformationProvider.getInstance();
									var type =  Packages.constants.GameConstants.getInventoryType(itemId1);
									
									item.setStr(item.getStr() +普通全属性); //力量
									item.setDex(item.getDex() +普通全属性); //敏捷
									item.setInt(item.getInt() +普通全属性); //智慧
									item.setLuk(item.getLuk() +普通全属性); //运气
									item.setWatk(item.getWatk() +普通全属性); //攻击
									item.setMatk(item.getMatk() +普通全属性); //魔法攻击
									item.setOwner(署名);
									cm.dispose();
									MapleInventoryManipulator.removeFromSlot(cm.getC(),type,1,1, false);
									MapleInventoryManipulator.addFromDrop(cm.getC(), item,false);
									cm.playerMessage(1, "恭喜你鉴定出了"+署名+"品级");
								}
								else if(随机数>30 && 随机数 <=60)
								{
									var 署名 = "稀有";
									var itemId1 = cm.getInventory(1).getItem(1).getItemId();
									var item = cm.getInventory(1).getItem(1).copy();
									var ii = Packages.server.MapleItemInformationProvider.getInstance();
									var type =  Packages.constants.GameConstants.getInventoryType(itemId1);
									
									item.setStr(item.getStr() +稀有全属性); //力量
									item.setDex(item.getDex() +稀有全属性); //敏捷
									item.setInt(item.getInt() +稀有全属性); //智慧
									item.setLuk(item.getLuk() +稀有全属性); //运气
									item.setWatk(item.getWatk() +稀有全属性); //攻击
									item.setMatk(item.getMatk() +稀有全属性); //魔法攻击
									item.setOwner(署名);
									cm.dispose();
									MapleInventoryManipulator.removeFromSlot(cm.getC(),type,1,1, false);
									MapleInventoryManipulator.addFromDrop(cm.getC(), item,false);
									cm.playerMessage(1, "恭喜你鉴定出了"+署名+"品级");
								}
								else if(随机数>60 && 随机数 <=75)
								{
									var 署名 = "完美";
									var itemId1 = cm.getInventory(1).getItem(1).getItemId();
									var item = cm.getInventory(1).getItem(1).copy();
									var ii = Packages.server.MapleItemInformationProvider.getInstance();
									var type =  Packages.constants.GameConstants.getInventoryType(itemId1);
									
									item.setStr(item.getStr() +完美全属性); //力量
									item.setDex(item.getDex() +完美全属性); //敏捷
									item.setInt(item.getInt() +完美全属性); //智慧
									item.setLuk(item.getLuk() +完美全属性); //运气
									item.setWatk(item.getWatk() +完美全属性); //攻击
									item.setMatk(item.getMatk() +完美全属性); //魔法攻击
									item.setOwner(署名);
									cm.dispose();
									MapleInventoryManipulator.removeFromSlot(cm.getC(),type,1,1, false);
									MapleInventoryManipulator.addFromDrop(cm.getC(), item,false);
									cm.playerMessage(1, "恭喜你鉴定出了"+署名+"品级");
								}
								else if(随机数>75 && 随机数 <=85)
								{
									var 署名 = "卓越";
									var itemId1 = cm.getInventory(1).getItem(1).getItemId();
									var item = cm.getInventory(1).getItem(1).copy();
									var ii = Packages.server.MapleItemInformationProvider.getInstance();
									var type =  Packages.constants.GameConstants.getInventoryType(itemId1);
									
									item.setStr(item.getStr() +卓越全属性); //力量
									item.setDex(item.getDex() +卓越全属性); //敏捷
									item.setInt(item.getInt() +卓越全属性); //智慧
									item.setLuk(item.getLuk() +卓越全属性); //运气
									item.setWatk(item.getWatk() +卓越全属性); //攻击
									item.setMatk(item.getMatk() +卓越全属性); //魔法攻击
									item.setOwner(署名);
									cm.dispose();
									MapleInventoryManipulator.removeFromSlot(cm.getC(),type,1,1, false);
									MapleInventoryManipulator.addFromDrop(cm.getC(), item,false);
									cm.playerMessage(1, "恭喜你鉴定出了"+署名+"品级");
								}
								else if(随机数>85 && 随机数 <=94)
								{
									var 署名 = "史诗";
									var itemId1 = cm.getInventory(1).getItem(1).getItemId();
									var item = cm.getInventory(1).getItem(1).copy();
									var ii = Packages.server.MapleItemInformationProvider.getInstance();
									var type =  Packages.constants.GameConstants.getInventoryType(itemId1);
									
									item.setStr(item.getStr() +史诗全属性); //力量
									item.setDex(item.getDex() +史诗全属性); //敏捷
									item.setInt(item.getInt() +史诗全属性); //智慧
									item.setLuk(item.getLuk() +史诗全属性); //运气
									item.setWatk(item.getWatk() +史诗全属性); //攻击
									item.setMatk(item.getMatk() +史诗全属性); //魔法攻击
									item.setOwner(署名);
									cm.dispose();
									MapleInventoryManipulator.removeFromSlot(cm.getC(),type,1,1, false);
									MapleInventoryManipulator.addFromDrop(cm.getC(), item,false);
									cm.playerMessage(1, "恭喜你鉴定出了"+署名+"品级");
								}
								else if(随机数>94 && 随机数 <=100)
								{
									var 署名 = "传说";
									var itemId1 = cm.getInventory(1).getItem(1).getItemId();
									var item = cm.getInventory(1).getItem(1).copy();
									var ii = Packages.server.MapleItemInformationProvider.getInstance();
									var type =  Packages.constants.GameConstants.getInventoryType(itemId1);
									
									item.setStr(item.getStr() +传说全属性); //力量
									item.setDex(item.getDex() +传说全属性); //敏捷
									item.setInt(item.getInt() +传说全属性); //智慧
									item.setLuk(item.getLuk() +传说全属性); //运气
									item.setWatk(item.getWatk() +传说全属性); //攻击
									item.setMatk(item.getMatk() +传说全属性); //魔法攻击
									item.setOwner(署名);
									cm.喇叭(1,"【装备鉴定】 恭喜玩家"+cm.getPlayer().getName()+"鉴定出了"+署名+"级别的装备！666666！！！");
									cm.dispose();
									MapleInventoryManipulator.removeFromSlot(cm.getC(),type,1,1, false);
									MapleInventoryManipulator.addFromDrop(cm.getC(), item,false);
									cm.playerMessage(1, "恭喜你鉴定出了"+署名+"品级");
								}
								else
								{
									cm.playerMessage(1, 随机数);
									cm.dispose();
								}
							}
							else
							{
								cm.playerMessage(1, "你的金币不够100万"); 
								cm.dispose();
							}
						}
						// 判断是否已经鉴定
						else if(当前品级 == "普通" || 当前品级 == "稀有" || 当前品级 == "完美" || 当前品级 == "卓越" || 当前品级 == "史诗" ||当前品级 == "传说" ||当前品级 == "远古" ||当前品级 == "不朽" ||当前品级 == "圣物" ||当前品级 == "神赐" ||当前品级 == "惊绝一世" ||当前品级 == "万古流芳" ||当前品级 == "永恒缔造")
						{
							cm.playerMessage(1, "你的装备已经鉴定过了，请前往装备洗练功能！"); 
							cm.dispose();
						}
						else
						{
							cm.playerMessage(1, "这个装备不符合服务器的装备体系，不能鉴定!"); 
							cm.dispose();
						}
					}
					else
					{
						cm.playerMessage(1, "时装不能鉴定！"); 
						cm.dispose();
					}
				}
				else
				{
					cm.playerMessage(1, "请将需要鉴定的装备放在装备栏第一格"); 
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