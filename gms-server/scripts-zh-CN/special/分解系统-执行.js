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
var 随机数量= 0;
var 普通级物品 = [4260000,4010000,4010001,4010002,4010003];
var 稀有级物品 = [4260001,4010003,4010004,4010005,4010006];
var 完美级物品 = [4260002,4020000,4010001,4010002,4010003];
var 完美级物品 = [4260002,4020000,4020001,4020002,4020003];
var 卓越级物品 = [4260002,4020004,4020005,4020006,4020007];
var 史诗级物品 = [4260002,4020008,4010000,4010001,4010002];
var 传说级物品 = [4260004,4011000,4010002,4020002,4020003];
var 远古级物品 = [4260004,4011001,4010004,4010005,4010006];
var 不朽级物品 = [4260004,4011002,4010001,4010002,4010003];
var 圣物级物品 = [4260005,4011003,4020001,4020002,4020003];
var 神赐级物品 = [4260006,4260005,4011002,4020006,4020007];
var 惊绝一世级物品 = [4260007,4260006,4011003,4010002,4010003];
var 万古流芳级物品 = [4260007,4260006,4011004,4021004,4021006];
var 永恒缔造级物品 = [4260008,4260007,4021008,4021007,4011008];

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
				item = cm.getInventory(1).getItem(1).copy();
				lel = Packages.server.MapleItemInformationProvider.getInstance().getReqLevel(item.getItemId());
				当前品级 = item.getOwner();
				var add = "当前装备为：#v"+item.getItemId()+"#\r\n";
				add += "装备等级为："+lel+"\r\n";
				add += "装备品级为："+当前品级+"\r\n";
				add += "确定要分解吗？\r\n";
				add += "#L1##d"+蓝色箭头+红色箭头+" #b确定分解 [不可逆]#l\r\n";
				cm.sendSimple(add);
			}
			else
			{
				cm.playerMessage(1, "第一格没有装备！"); 
				cm.dispose();
			}

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
				if(lel < 100)
				{
					if(item.getFlag())
					{
						cm.playerMessage(1, "上锁的装备不能分解"); 
						cm.dispose();
					}
					else
					{
						if(当前品级 == "觉醒")
						{
							cm.playerMessage(1, "已觉醒的装备不能进行分解，强化，洗练等操作"); 
						}
						else if(当前品级 == "普通" || 当前品级 == "稀有" || 当前品级 == "完美" || 当前品级 == "卓越" || 当前品级 == "史诗" ||当前品级 == "传说" ||当前品级 == "远古" ||当前品级 == "不朽" ||当前品级 == "圣物" ||当前品级 == "神赐" ||当前品级 == "惊绝一世" ||当前品级 == "万古流芳" ||当前品级 == "永恒缔造")
						{
							cm.setBossLog("每日分解次数");
							cm.setBossLog("活跃度");
							当前物品ID = item.getItemId();
							//普通
							if(当前品级 == "普通")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*5+1);
								随机数3= Math.floor(Math.random()*5+1);
								随机数4= Math.floor(Math.random()*5+1);
								随机数5= Math.floor(Math.random()*5+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(普通级物品[0],随机数1);
								cm.gainItem(普通级物品[1],随机数2);
								cm.gainItem(普通级物品[2],随机数3);
								cm.gainItem(普通级物品[3],随机数4);
								cm.gainItem(普通级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+普通级物品[0]+"#"+随机数1+"个\r\n"+"#v"+普通级物品[1]+"#"+随机数2+"个\r\n"+"#v"+普通级物品[2]+"#"+随机数3+"个\r\n"+"#v"+普通级物品[3]+"#"+随机数4+"个\r\n"+"#v"+普通级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//稀有
							else if(当前品级 == "稀有")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*5+1);
								随机数3= Math.floor(Math.random()*5+1);
								随机数4= Math.floor(Math.random()*5+1);
								随机数5= Math.floor(Math.random()*5+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(稀有级物品[0],随机数1);
								cm.gainItem(稀有级物品[1],随机数2);
								cm.gainItem(稀有级物品[2],随机数3);
								cm.gainItem(稀有级物品[3],随机数4);
								cm.gainItem(稀有级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+稀有级物品[0]+"#"+随机数1+"个\r\n"+"#v"+稀有级物品[1]+"#"+随机数2+"个\r\n"+"#v"+稀有级物品[2]+"#"+随机数3+"个\r\n"+"#v"+稀有级物品[3]+"#"+随机数4+"个\r\n"+"#v"+稀有级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//稀有
							else if(当前品级 == "完美")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*5+1);
								随机数3= Math.floor(Math.random()*5+1);
								随机数4= Math.floor(Math.random()*5+1);
								随机数5= Math.floor(Math.random()*5+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(完美级物品[0],随机数1);
								cm.gainItem(完美级物品[1],随机数2);
								cm.gainItem(完美级物品[2],随机数3);
								cm.gainItem(完美级物品[3],随机数4);
								cm.gainItem(完美级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+完美级物品[0]+"#"+随机数1+"个\r\n"+"#v"+完美级物品[1]+"#"+随机数2+"个\r\n"+"#v"+完美级物品[2]+"#"+随机数3+"个\r\n"+"#v"+完美级物品[3]+"#"+随机数4+"个\r\n"+"#v"+完美级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//稀有
							else if(当前品级 == "完美")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*5+1);
								随机数3= Math.floor(Math.random()*5+1);
								随机数4= Math.floor(Math.random()*5+1);
								随机数5= Math.floor(Math.random()*5+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(完美级物品[0],随机数1);
								cm.gainItem(完美级物品[1],随机数2);
								cm.gainItem(完美级物品[2],随机数3);
								cm.gainItem(完美级物品[3],随机数4);
								cm.gainItem(完美级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+完美级物品[0]+"#"+随机数1+"个\r\n"+"#v"+完美级物品[1]+"#"+随机数2+"个\r\n"+"#v"+完美级物品[2]+"#"+随机数3+"个\r\n"+"#v"+完美级物品[3]+"#"+随机数4+"个\r\n"+"#v"+完美级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//卓越
							else if(当前品级 == "卓越")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*5+1);
								随机数3= Math.floor(Math.random()*5+1);
								随机数4= Math.floor(Math.random()*5+1);
								随机数5= Math.floor(Math.random()*5+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(卓越级物品[0],随机数1);
								cm.gainItem(卓越级物品[1],随机数2);
								cm.gainItem(卓越级物品[2],随机数3);
								cm.gainItem(卓越级物品[3],随机数4);
								cm.gainItem(卓越级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+卓越级物品[0]+"#"+随机数1+"个\r\n"+"#v"+卓越级物品[1]+"#"+随机数2+"个\r\n"+"#v"+卓越级物品[2]+"#"+随机数3+"个\r\n"+"#v"+卓越级物品[3]+"#"+随机数4+"个\r\n"+"#v"+卓越级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//史诗
							else if(当前品级 == "史诗")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*5+1);
								随机数3= Math.floor(Math.random()*5+1);
								随机数4= Math.floor(Math.random()*5+1);
								随机数5= Math.floor(Math.random()*5+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(史诗级物品[0],随机数1);
								cm.gainItem(史诗级物品[1],随机数2);
								cm.gainItem(史诗级物品[2],随机数3);
								cm.gainItem(史诗级物品[3],随机数4);
								cm.gainItem(史诗级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+史诗级物品[0]+"#"+随机数1+"个\r\n"+"#v"+史诗级物品[1]+"#"+随机数2+"个\r\n"+"#v"+史诗级物品[2]+"#"+随机数3+"个\r\n"+"#v"+史诗级物品[3]+"#"+随机数4+"个\r\n"+"#v"+史诗级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//传说
							else if(当前品级 == "传说")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*5+1);
								随机数3= Math.floor(Math.random()*5+1);
								随机数4= Math.floor(Math.random()*5+1);
								随机数5= Math.floor(Math.random()*5+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(传说级物品[0],随机数1);
								cm.gainItem(传说级物品[1],随机数2);
								cm.gainItem(传说级物品[2],随机数3);
								cm.gainItem(传说级物品[3],随机数4);
								cm.gainItem(传说级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+传说级物品[0]+"#"+随机数1+"个\r\n"+"#v"+传说级物品[1]+"#"+随机数2+"个\r\n"+"#v"+传说级物品[2]+"#"+随机数3+"个\r\n"+"#v"+传说级物品[3]+"#"+随机数4+"个\r\n"+"#v"+传说级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//远古
							else if(当前品级 == "远古")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*5+1);
								随机数3= Math.floor(Math.random()*5+1);
								随机数4= Math.floor(Math.random()*5+1);
								随机数5= Math.floor(Math.random()*5+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(远古级物品[0],随机数1);
								cm.gainItem(远古级物品[1],随机数2);
								cm.gainItem(远古级物品[2],随机数3);
								cm.gainItem(远古级物品[3],随机数4);
								cm.gainItem(远古级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+远古级物品[0]+"#"+随机数1+"个\r\n"+"#v"+远古级物品[1]+"#"+随机数2+"个\r\n"+"#v"+远古级物品[2]+"#"+随机数3+"个\r\n"+"#v"+远古级物品[3]+"#"+随机数4+"个\r\n"+"#v"+远古级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//不朽
							else if(当前品级 == "不朽")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*5+1);
								随机数3= Math.floor(Math.random()*5+1);
								随机数4= Math.floor(Math.random()*5+1);
								随机数5= Math.floor(Math.random()*5+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(不朽级物品[0],随机数1);
								cm.gainItem(不朽级物品[1],随机数2);
								cm.gainItem(不朽级物品[2],随机数3);
								cm.gainItem(不朽级物品[3],随机数4);
								cm.gainItem(不朽级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+不朽级物品[0]+"#"+随机数1+"个\r\n"+"#v"+不朽级物品[1]+"#"+随机数2+"个\r\n"+"#v"+不朽级物品[2]+"#"+随机数3+"个\r\n"+"#v"+不朽级物品[3]+"#"+随机数4+"个\r\n"+"#v"+不朽级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//圣物
							else if(当前品级 == "圣物")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*5+1);
								随机数3= Math.floor(Math.random()*5+1);
								随机数4= Math.floor(Math.random()*5+1);
								随机数5= Math.floor(Math.random()*5+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(圣物级物品[0],随机数1);
								cm.gainItem(圣物级物品[1],随机数2);
								cm.gainItem(圣物级物品[2],随机数3);
								cm.gainItem(圣物级物品[3],随机数4);
								cm.gainItem(圣物级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+圣物级物品[0]+"#"+随机数1+"个\r\n"+"#v"+圣物级物品[1]+"#"+随机数2+"个\r\n"+"#v"+圣物级物品[2]+"#"+随机数3+"个\r\n"+"#v"+圣物级物品[3]+"#"+随机数4+"个\r\n"+"#v"+圣物级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//神赐
							else if(当前品级 == "神赐")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*5+1);
								随机数3= Math.floor(Math.random()*5+1);
								随机数4= Math.floor(Math.random()*5+1);
								随机数5= Math.floor(Math.random()*5+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(神赐级物品[0],随机数1);
								cm.gainItem(神赐级物品[1],随机数2);
								cm.gainItem(神赐级物品[2],随机数3);
								cm.gainItem(神赐级物品[3],随机数4);
								cm.gainItem(神赐级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+神赐级物品[0]+"#"+随机数1+"个\r\n"+"#v"+神赐级物品[1]+"#"+随机数2+"个\r\n"+"#v"+神赐级物品[2]+"#"+随机数3+"个\r\n"+"#v"+神赐级物品[3]+"#"+随机数4+"个\r\n"+"#v"+神赐级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//惊绝一世
							else if(当前品级 == "惊绝一世")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*10+1);
								随机数3= Math.floor(Math.random()*10+1);
								随机数4= Math.floor(Math.random()*10+1);
								随机数5= Math.floor(Math.random()*10+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(惊绝一世级物品[0],随机数1);
								cm.gainItem(惊绝一世级物品[1],随机数2);
								cm.gainItem(惊绝一世级物品[2],随机数3);
								cm.gainItem(惊绝一世级物品[3],随机数4);
								cm.gainItem(惊绝一世级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+惊绝一世级物品[0]+"#"+随机数1+"个\r\n"+"#v"+惊绝一世级物品[1]+"#"+随机数2+"个\r\n"+"#v"+惊绝一世级物品[2]+"#"+随机数3+"个\r\n"+"#v"+惊绝一世级物品[3]+"#"+随机数4+"个\r\n"+"#v"+惊绝一世级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//万古流芳
							else if(当前品级 == "万古流芳")
							{
								随机数1= Math.floor(Math.random()*5+1);
								随机数2= Math.floor(Math.random()*10+1);
								随机数3= Math.floor(Math.random()*10+1);
								随机数4= Math.floor(Math.random()*10+1);
								随机数5= Math.floor(Math.random()*10+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(万古流芳级物品[0],随机数1);
								cm.gainItem(万古流芳级物品[1],随机数2);
								cm.gainItem(万古流芳级物品[2],随机数3);
								cm.gainItem(万古流芳级物品[3],随机数4);
								cm.gainItem(万古流芳级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+万古流芳级物品[0]+"#"+随机数1+"个\r\n"+"#v"+万古流芳级物品[1]+"#"+随机数2+"个\r\n"+"#v"+万古流芳级物品[2]+"#"+随机数3+"个\r\n"+"#v"+万古流芳级物品[3]+"#"+随机数4+"个\r\n"+"#v"+万古流芳级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							//永恒缔造
							else if(当前品级 == "永恒缔造")
							{
								随机数1= Math.floor(Math.random()*2);
								随机数2= Math.floor(Math.random()*10+1);
								随机数3= Math.floor(Math.random()*10+1);
								随机数4= Math.floor(Math.random()*10+1);
								随机数5= Math.floor(Math.random()*10+1);
								cm.gainItem(当前物品ID,-1);
								cm.gainItem(永恒缔造级物品[0],随机数1);
								cm.gainItem(永恒缔造级物品[1],随机数2);
								cm.gainItem(永恒缔造级物品[2],随机数3);
								cm.gainItem(永恒缔造级物品[3],随机数4);
								cm.gainItem(永恒缔造级物品[4],随机数5);
								cm.sendOk("分解获得了以下物品\r\n"+"#v"+永恒缔造级物品[0]+"#"+随机数1+"个\r\n"+"#v"+永恒缔造级物品[1]+"#"+随机数2+"个\r\n"+"#v"+永恒缔造级物品[2]+"#"+随机数3+"个\r\n"+"#v"+永恒缔造级物品[3]+"#"+随机数4+"个\r\n"+"#v"+永恒缔造级物品[4]+"#"+随机数5+"个\r\n");
								cm.dispose();
							}
							else
							{
								cm.playerMessage(1, "这个装备不能分解"); 
							}
						}
						else
						{
							cm.playerMessage(1, "这件装备不能分解"); 
						}
					}
				}
				else
				{
					cm.playerMessage(1, "你选择的是分解100级以下装备，100级以上的装备请重新选择"+lel); 
					cm.dispose();
					cm.openNpc(3003332,"分解系统");
				}
				cm.dispose();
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