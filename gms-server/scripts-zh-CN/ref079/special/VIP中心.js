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


var 黄1 ="#fUI/GuildMark.img/Mark/Letter/00005027/3#";
var 黄2 ="#fUI/GuildMark.img/Mark/Letter/00005028/3#";
var 黄3 ="#fUI/GuildMark.img/Mark/Letter/00005029/3#";
var 黄4 ="#fUI/GuildMark.img/Mark/Letter/00005030/3#";
var 黄5 ="#fUI/GuildMark.img/Mark/Letter/00005031/3#";
var 黄6 ="#fUI/GuildMark.img/Mark/Letter/00005032/3#";
var 黄7 ="#fUI/GuildMark.img/Mark/Letter/00005033/3#";
var 黄8 ="#fUI/GuildMark.img/Mark/Letter/00005034/3#";
var 黄9 ="#fUI/GuildMark.img/Mark/Letter/00005035/3#";
var 白银会员价格= 680;
var 黄金会员价格= 1380;
var 钻石会员价格= 3800;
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
			
				var 差价1 = 黄金会员价格-白银会员价格;
				var 差价2 = 钻石会员价格-白银会员价格;
				var 差价3 = 钻石会员价格-黄金会员价格;
				var add = "                  #v3010509##v3010508##v3010507#\r\n";
				add += "       #r            [ - 请叫我VIP - ]\r\n";
				add += "     #b\r\n\r\n";
				if(cm.getPlayer().getPrizeLog("白银会员"))
				{
					add += "\t\t    #L1##d"+蓝色箭头+红色箭头+" #b购买永久白银会员#r[已开通]#l\r\n";
				}
				else
				{
					add += "\t\t    #L1##d"+蓝色箭头+红色箭头+" #b购买永久白银会员[680元宝]#l\r\n";
				}
				if(cm.getPlayer().getPrizeLog("黄金会员"))
				{
					add += "\t\t    #L2##d"+蓝色箭头+红色箭头+" #b购买永久黄金会员#r[已开通]#l\r\n";
				}
				else if(cm.getPlayer().getPrizeLog("白银会员"))
				{
					add += "\t\t    #L2##d"+蓝色箭头+红色箭头+" #b购买永久黄金会员#r[补差价"+差价1+"元宝]#l\r\n";
				}
				else
				{
					add += "\t\t    #L2##d"+蓝色箭头+红色箭头+" #b购买永久黄金会员[1380元宝]#l\r\n";
				}
				if(cm.getPlayer().getPrizeLog("钻石会员"))
				{
					add += "\t\t    #L3##d"+蓝色箭头+红色箭头+" #b购买永久钻石会员[已开通]#l\r\n";
				}
				else if(cm.getPlayer().getPrizeLog("白银会员"))
				{
					add += "\t\t    #L3##d"+蓝色箭头+红色箭头+" #b购买永久钻石会员#r[补差价"+差价2+"元宝]#l\r\n";
				}
				else if(cm.getPlayer().getPrizeLog("黄金会员"))
				{
					add += "\t\t    #L3##d"+蓝色箭头+红色箭头+" #b购买永久钻石会员#r[补差价"+差价3+"元宝]#l\r\n";
				}
				else
				{
					add += "\t\t    #L3##d"+蓝色箭头+红色箭头+" #b购买永久钻石会员[3800元宝]#l\r\n";
				}
				add += "\t\t    #L4##d"+蓝色箭头+红色箭头+" #b查看VIP介绍#l\r\n";
				add += "\t\t    #L5##d"+蓝色箭头+红色箭头+" #b领取VIP每日礼包#l\r\n";
				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 4) {
					var textx ="   \t\t"+彩虹+"  #e#d VIP介绍 #k#n  #r  "+彩虹+"#b#k#n\r\r\n";
			textx+="\n\r "
			textx+= ""+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n";			 	
			textx+="\n\r "
			textx+="#d白银会员680元宝\r\n"
textx+="#r福利："
textx+="1.专属名片戒指，"
textx+="2.全属性2000专属聊天戒指"
textx+="3.全属性100专属白银会员称号"
textx+="4.超叼炫酷坐骑 一套"
textx+="5.超叼特效椅子 一个"
textx+="6.点券100万"
textx+="7.会员专属椅子一个"
textx+="8.开通时会给当前地图所有玩家发100000点券红包"
textx+="特权:"
textx+="1.专属上线提示"
textx+="2.每日专属会员礼包"
textx+="3.1.5倍每日签到奖励"
textx+="4.2次每日大金猪副本"
textx+="5.双倍每日礼包"
textx+="6.2倍BOSS副本进入次数"
textx+="7.2倍活跃度礼包\r\n\r\n"


textx+="#d黄金会员1680元宝\r\n"
textx+="#r福利："
textx+="1.专属名片戒指，"
textx+="2.全属性5000专属聊天戒指"
textx+="3.全属性200专属黄金会员称号"
textx+="4.超叼炫酷坐骑 2套"
textx+="5.超叼特效椅子 2个"
textx+="6.点券200万"
textx+="7.全属性500限定武器时装 1件"
textx+="8.开通时会给当前地图所有玩家发200000点券红包"
textx+="特权:"
textx+="1.专属上线提示"
textx+="2.每日专属会员礼包"
textx+="3.2倍每日签到奖励"
textx+="4.3次每日大金猪副本"
textx+="5.双倍每日礼包"
textx+="6.2倍BOSS副本进入次数"
textx+="7.3倍活跃度礼包"
textx+="8.专享内挂\r\n\r\n"


textx+="#d钻石会员3800元宝\r\n"
textx+="#r福利："
textx+="1.专属名片戒指，"
textx+="2.专属聊天戒指"
textx+="3.全属性10000专属钻石会员称号"
textx+="4.超叼炫酷坐骑3套"
textx+="5.超叼特效椅子3个"
textx+="6.点券300万"
textx+="7.全属性2000限定武器时装 2件"
textx+="8.超炫酷头顶称号1个 [哥是高富帅]"

textx+="特权:"
textx+="1.专属上线提示"
textx+="2.每日专属会员礼包"
textx+="3.2倍每日签到奖励"
textx+="4.3次每日大金猪副本"
textx+="5.双倍每日礼包"
textx+="6.2倍BOSS副本进入次数"
textx+="7.3倍活跃度礼包"
textx+="8.专享内挂"

			textx+="\n\r "
			textx+= ""+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n";			 	
			cm.sendNext(textx);
			}
			if (selection == 5) {
					cm.dispose();
					cm.openNpc(3003332,  "氪金_VIP每日礼包");
			}
			if (selection == 1) 
			{
				if(cm.getPlayer().getPrizeLog("白银会员"))
				{
					cm.playerMessage(1,"你已经是白银会员了，请开通更高级别的会员！");
					cm.dispose();
				
				}
				else
				{
					if(cm.getmoneyb() >= 白银会员价格)
					{
						cm.setmoneyb(-白银会员价格);
						cm.gainNX(1000000);
						cm.gainItem(1115100,1); //名片戒指
						cm.gainItem(3010509,1); //专属椅子
						cm.gainItem(3010848,1); //特效椅子
						cm.gainItem(4031274,1); //白银会员证明
						cm.gainItem(1902423,1); //坐骑
						cm.gainItem(1912423,1); //坐骑鞍子
						cm.gainItem(1115012,1000,1000,1000,1000,500,500,500,500,0,0,0,0,0,0,0); //全属性名片戒指
						cm.gainItem(1142313,100,100,100,100,100,100,100,100,0,0,0,0,0,0,0); //全属性称号
						cm.getPlayer().setPrizeLog("白银会员");
						cm.playerMessage(1,"开通成功！");
						cm.changeMusic("BgmEventEU.img/Anniv1"); 
						cm.给当前地图发点卷(100000,1);
						cm.给指定地图发公告(cm.当前地图ID(),"【VIP】 恭喜玩家"+cm.getPlayer().getName()+"开通了VIP1白银会员，获得了大量牛逼道具，并且给大家发了10万点券红包！大家快谢谢他吧",5120009);
						cm.dispose();
					}
					else
					{
						cm.playerMessage(1,"元宝不够啊！白银会员需要680元宝！");
						cm.dispose();
					}
				}
			}
			//黄金
			if (selection == 2) 
			{
				if(cm.getPlayer().getPrizeLog("黄金会员"))
				{
					cm.playerMessage(1,"你已经是黄金会员了，请开通更高级别的会员！");
					cm.dispose();
				
				}
				else
				{
						if(cm.getmoneyb() >= 黄金会员价格)
						{
							cm.setmoneyb(-黄金会员价格);
							cm.gainItem(1115100,-1);
							cm.gainItem(1115012,-1);
							cm.gainItem(1142313,-1);
							cm.gainNX(2000000);
							cm.gainItem(1115101,1); //名片戒指
							cm.gainItem(3010508,1); //专属椅子
							cm.gainItem(3010965,1); //特效椅子
							cm.gainItem(3010737,1); //特效椅子
							cm.gainItem(4031275,1); //黄金会员证明
							cm.gainItem(1912416,1); //坐骑
							cm.gainItem(1902416,1); //坐骑鞍子
							cm.gainItem(1912419,1); //坐骑
							cm.gainItem(1902419,1); //坐骑鞍子
							cm.gainItem(1115013,1500,1500,1500,1500,750,750,750,750,0,0,0,0,0,0,0); //全属性聊天框戒指
							cm.gainItem(1142353,100,100,100,100,100,100,100,100,0,0,0,0,0,0,0); //全属性称号
							cm.gainItem(1703214,500,500,500,500,0,0,0,0,0,0,0,0,0,0,0); //全属性500时装
							cm.getPlayer().setPrizeLog("黄金会员");
							cm.playerMessage(1,"你已成功从白银会员升级成黄金会员！");
							cm.changeMusic("BgmEventEU.img/Anniv1"); 
							cm.给当前地图发点卷(200000,1);
							cm.给指定地图发公告(cm.当前地图ID(),"【VIP】 恭喜玩家"+cm.getPlayer().getName()+"升级了VIP2黄金会员，获得了大量牛逼道具，并且给大家发了20万点券红包！大家快谢谢他吧",5120009);
							cm.dispose();
						}
					else
					{
						cm.playerMessage(1,"元宝不够啊！黄金会员需要1380元宝！");
						cm.dispose();
					}
				}
			}
				
			if (selection == 3) 
			{
				if(cm.getPlayer().getPrizeLog("钻石会员"))
				{
					cm.playerMessage(1,"你已经是钻石会员了");
					cm.dispose();
				}
				else if(cm.getPlayer().getPrizeLog("黄金会员"))
				{
					var 黄金升钻石差价 = 钻石会员价格-黄金会员价格;
					// 判断背包内是否有黄金会员的属性物品
					if(cm.haveItem(1115101) && cm.haveItem(1115013) && cm.haveItem(1142353))
					{
						if(cm.getmoneyb() >= 黄金升钻石差价)
						{
							cm.setmoneyb(-黄金升钻石差价);
							cm.gainItem(1115101,-1);
							cm.gainItem(1115013,-1);
							cm.gainItem(1142353,-1);
							cm.gainNX(3000000);
							cm.gainItem(1115102,1); //名片戒指
							cm.gainItem(3010507,1); //专属椅子
							cm.gainItem(3010965,1); //特效椅子
							cm.gainItem(3010737,1); //特效椅子
							cm.gainItem(4031276,1); //钻石会员证明
							cm.gainItem(1912417,1); //坐骑
							cm.gainItem(1902417,1); //坐骑鞍子
							cm.gainItem(1912418,1); //坐骑
							cm.gainItem(1902418,1); //坐骑鞍子
							cm.gainItem(1115014,2000,2000,2000,2000,1000,1000,1000,1000,0,0,0,0,0,0,0); //全属性聊天框戒指
							cm.gainItem(1142314,200,200,200,200,200,200,200,200,0,0,0,0,0,0,0); //全属性称号
							cm.gainItem(1073432,1000,1000,1000,1000,0,0,0,0,0,0,0,0,0,0,0); //全属性1000时装
							cm.getPlayer().setPrizeLog("钻石会员");
							cm.playerMessage(1,"你已成功从黄金会员升级成钻石会员！");
							cm.changeMusic("BgmEventEU.img/Anniv1"); 
							cm.给当前地图发点卷(300000,1);
							cm.给指定地图发公告(cm.当前地图ID(),"【VIP】 恭喜玩家"+cm.getPlayer().getName()+"升级了VIP3钻石会员，获得了大量牛逼道具，并且给大家发了30万点券红包！大家快谢谢他吧",5120009);
							cm.dispose();
						}
						else
						{
							cm.playerMessage(1,"你的元宝不够!\r\n此次升级需补差价"+黄金升钻石差价+"元宝\r\n");
							cm.dispose();
						}
					}
					else
					{
						cm.playerMessage(1,"尊贵的黄金会员\r\n此次升级需补差价"+黄金升钻石差价+"元宝\r\n\r\n请先将以下物品放入背包\r\n黄金会员名片戒指\r\n黄金会员聊天戒指\r\n黄金会员勋章\r\n\r\n若已丢失，请联系GM升级");
						cm.dispose();
					}
				}
				else
				{
					if(cm.getmoneyb() >= 钻石会员价格)
					{
							cm.setmoneyb(-钻石会员价格);
							cm.gainNX(3000000);
							cm.gainItem(1115102,1); //名片戒指
							cm.gainItem(3010507,1); //专属椅子
							cm.gainItem(3010965,1); //特效椅子
							cm.gainItem(3010737,1); //特效椅子
							cm.gainItem(4031276,1); //钻石会员证明
							cm.gainItem(1912417,1); //坐骑
							cm.gainItem(1902417,1); //坐骑鞍子
							cm.gainItem(1912418,1); //坐骑
							cm.gainItem(1902418,1); //坐骑鞍子
							cm.gainItem(1115014,2000,2000,2000,2000,1000,1000,1000,1000,0,0,0,0,0,0,0); //全属性聊天框戒指
							cm.gainItem(1142314,200,200,200,200,200,200,200,200,0,0,0,0,0,0,0); //全属性称号
							cm.gainItem(1073432,1000,1000,1000,1000,0,0,0,0,0,0,0,0,0,0,0); //全属性1000时装
							cm.getPlayer().setPrizeLog("钻石会员");
							cm.playerMessage(1,"你已成功从黄金会员升级成钻石会员！");
							cm.changeMusic("BgmEventEU.img/Anniv1"); 
							cm.给当前地图发点卷(300000,1);
							cm.给指定地图发公告(cm.当前地图ID(),"【VIP】 恭喜玩家"+cm.getPlayer().getName()+"升级了VIP3钻石会员，获得了大量牛逼道具，并且给大家发了30万点券红包！大家快谢谢他吧",5120009);
							cm.dispose();
					}
					else
					{
						cm.playerMessage(1,"元宝不够啊！白银会员需要3800元宝！");
						cm.dispose();
					}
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