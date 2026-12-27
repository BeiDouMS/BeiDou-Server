/* var 美化1 = "#fUI/ChatBalloon.img/pet/120/nw#";//选择道具
var 美化3 = "#fUI/ChatBalloon.img/pet/120/ne#";//选择道具
var 美化2 = "#fUI/ChatBalloon.img/pet/120/n#";//选择道具
var 美化4 = "#fUI/ChatBalloon.img/pet/120/sw#";//选择道具
var 美化5 = "#fUI/ChatBalloon.img/pet/120/se#";//选择道具
var 美化6 = "#fUI/ChatBalloon.img/pet/120/s#";//选择道具
var 美化7 = "#fUI/ChatBalloon.img/156/arrow#";//选择道具 */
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
			
			
				var add = "";
				add += "";
				add += "    "+边框上拐角左+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+兔子头+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上拐角右+"\r\n";
				add += "   \t\t             #e#d 银行系统 #k#n #r #b#k#n\r\r\n";
				add +=   "     "+小金币+"#d 点券余额：#b"+cm.getPlayer().getCSPoints(1)+"\r\n";
				add +=   "     "+小金币+"#d 元宝余额：#b"+cm.getmoneyb()+"\r\n";
				add +=   "     "+小金币+"#d 背包金币：#b"+cm.判断金币()+"\r\n";
				add +=   "     "+小金币+"#d 银行余额：#b"+cm.getRMB()+"亿\r\n";
				add+= "    "+边框下拐角左+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下拐角右+"\r\n";

				add +=   " #L1# "+正方箭头+"#d 存钱 #b[存1亿]#l"+"      #L2# "+正方箭头+"#d 存钱 #b[存10亿]#l\r\n";
				add +=   " #L3# "+正方箭头+"#d 取钱 #b[取1亿]#l"+"      #L4# "+正方箭头+"#d 取钱 #b[取10亿]#l\r\n";
				add +=   "\r\n";
				add +=   " #L5# "+正方箭头+"#d 1E余额换1个#z4031997# #b[用于玩家交易]#l\r\n";
				add +=   " #L8# "+正方箭头+"#d 1个#z4031997#换1E余额 #b[用于玩家交易]#l\r\n";
				add +=   " #L9# "+正方箭头+"#d 1万点券换1个#z4000703# #b[用于玩家交易]#l\r\n";
				add +=   " #L11# "+正方箭头+"#d 1个#z4000703#换1万点券 #b[用于玩家交易]#l\r\n";
				add +=   " #L10# "+正方箭头+"#d 10万点券换10个#z4000703# #b[用于玩家交易]#l\r\n";
				add +=   " #L6# "+正方箭头+"#d 银行余额换点券 #b[1亿金币兑换10000点券]#l\r\n";
				//add +=   " #L7# "+正方箭头+"#d 银行余额换元宝 #b[1000W金币兑换100元宝]#l\r\n";
				add +=   " #L100# "+正方箭头+"#d 银行余额换元宝 #b[1E金币兑换1000元宝]#l";
				add += "     \r\n\r\n"
				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
					if(cm.判断金币() >=100000000)
					{
						cm.gainMeso(-100000000);
						cm.gainRMB(1);
						cm.sendOk("已存入1E金币到银行");
						cm.dispose();
					}
					else
					{
						cm.worldMessage(1, "你背包没有1亿金币");
						cm.dispose();
					}
			}
			else if(selection == 2)
			{
					if(cm.判断金币() >=1000000000)
					{
						cm.gainMeso(-1000000000);
						cm.gainRMB(10);
						cm.sendOk("已存入10E金币到银行");
						cm.dispose();
					}
					else
					{
						cm.worldMessage(1, "你背包没有10亿金币");
						cm.dispose();
					}
			}
			else if(selection == 3)
			{
					if(cm.getRMB() >=1)
					{
						cm.gainMeso(100000000);
						cm.gainRMB(-1);
						cm.sendOk("已取出1E金币到背包");
						cm.dispose();
					}
					else
					{
						cm.worldMessage(1, "你的存款没有1亿金币");
						cm.dispose();
					}
			}
			else if(selection == 4)
			{
					if(cm.getRMB() >=10)
					{
						if(cm.判断金币() >=1100000000)
						{
							cm.worldMessage(1, "你背包金币超过11亿了，不能再取10亿了");
							cm.dispose();
						}
						else
						{
							cm.gainMeso(1000000000);
							cm.gainRMB(-10);
							cm.sendOk("已取出10E金币到背包");
							cm.dispose();
						}
					}
					else
					{
						cm.worldMessage(1, "你的存款没有10亿金币");
						cm.dispose();
					}
			}
			else if(selection == 5)
			{
					if(cm.getRMB() >=1)
					{
						cm.gainRMB(-1);
						cm.gainItem(4031997,1);
						cm.sendOk("已将1E余额换成1个#z4031997##v4031997#了");
						cm.dispose();
					}
					else
					{
						cm.worldMessage(1, "你的存款没有1亿金币");
						cm.dispose();
					}
			}
			else if(selection == 8)
			{
					if(cm.haveItem(4031997,1))
					{
						cm.gainRMB(1);
						cm.gainItem(4031997,-1);
						cm.sendOk("已将1个#z4031997##v4031997#换成1E余额了");
						cm.dispose();
					}
					else
					{
						cm.worldMessage(1, "你没有#z4031997##v4031997#");
						cm.dispose();
					}
			}
			else if(selection == 11)
			{
					if(cm.haveItem(4000703,1))
					{
						cm.gainNX(10000);
						cm.gainItem(4000703,-1);
						cm.sendOk("已将1个#z4000703##v4000703#换成1w点劵了");
						cm.dispose();
					}
					else
					{
						cm.worldMessage(1, "你没有#z4000703##v4000703#");
						cm.dispose();
					}
			}
			else if(selection == 6) 
			{
					if(cm.getRMB() >=1)
					{
						cm.gainRMB(-1);
						cm.gainNX(10000);
						cm.sendOk("已将1E余额换成10000点券了");
						cm.dispose();
					}
					else
					{
						cm.worldMessage(1, "你的存款没有1亿金币");
						cm.dispose();
					}
			}
			else if(selection == 9) 
			{
					if(cm.getPlayer().getCSPoints(1) >=10000)
					{
						cm.gainNX(-10000);
						cm.gainItem(4000703,1);
						cm.sendOk("已将1万点券换成1个#z4000703##v4000703#了");
						cm.dispose();
					}
					else
					{
						cm.worldMessage(1, "你的存款没有1亿金币");
						cm.dispose();
					}
			}
			else if(selection == 10) 
			{
					if(cm.getPlayer().getCSPoints(1) >=100000)
					{
						cm.gainNX(-100000);
						cm.gainItem(4000703,10);
						cm.sendOk("已将1万点券换成10个#z4000703##v4000703#了");
						cm.dispose();
					}
					else
					{
						cm.worldMessage(1, "你的存款没有1亿金币");
						cm.dispose();
					}
			}
			else if(selection == 7) 
			{
					if(cm.判断金币() >=10000000)
					{
						cm.gainMeso(-10000000);
						cm.setmoneyb(100);
						cm.sendOk("已将1000W金币换成100个元宝了");
						cm.dispose();
					}
					else
					{
						//cm.worldMessage(1, "你的存款没有1000W金币");
						cm.worldMessage(1, "你没有1000W金币");
						cm.dispose();
					}
			}
			else if(selection == 100) 
			{
					//if(cm.判断金币() >=100000000)
					if(cm.getRMB() >=1)
					{
						//cm.gainMeso(-100000000);
						cm.gainRMB(-1);
						cm.setmoneyb(1000);
						cm.sendOk("已将1E金币换成1000个元宝了");
						cm.dispose();
					}
					else
					{
						cm.worldMessage(1, "你的存款没有1E金币");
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
var 标题右 = "#fUI/ChatBalloon/119/se#";
var 标题左 = "#fUI/ChatBalloon/119/sw#";
var 边框上拐角左 = "#fUI/ChatBalloon/122/nw#";
var 边框上拐角右 = "#fUI/ChatBalloon/122/ne#";
var 边框上 = "#fUI/ChatBalloon/122/n#";
var 边框下拐角左 = "#fUI/ChatBalloon/122/sw#";
var 边框下拐角右 = "#fUI/ChatBalloon/122/se#";
var 边框下 = "#fUI/ChatBalloon/122/s#";
var 兔子头 = "#fUI/ChatBalloon/122/head#";
var 小金币 = "#fUI/UIWindow.img/Item/BtCoin/normal/0#";
var 点券图标 = "#fUI/CashShop/CashItem/0#";