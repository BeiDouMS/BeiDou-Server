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
var 转生材料 = [4001126,4001399];
var 材料数量 = [1000,5];
var 每日转生次数限制 = 10;
var 转生所需金币数量 = 10000000;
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
			
				var 当前转生次数=cm.getPlayer().getjf4();
				var add = "    \t\t"+彩虹+"  #e#d 转生系统 #k#n  #r  "+彩虹+"#b#k#n\r\r\n";
				add += "                    #r[ #d累计转生次数:  "+cm.getPlayer().getjf4()+"#r]\r\n\r\n";
				add += ""+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n";			 	
				add += "\r\n#k  你想进行转生吗？转生之后，你的等级将回到200级，同时增加属性和转生次数，转生次数可以用来兑换一些特别的高级装备，想清楚了吗？#n\r\n\r\n"
				add += "#e#k本次转生条件:#n\r\n"
				if(cm.getPlayer().getLevel() >= 250)
				{
					add += "#b等级 #k> 250级 #r[√]\r\n"
				}
				else
				{
					add += "#b等级 #k> 250级 #r[X]\r\n"
				}
				if(当前转生次数 == 0)
				{
					当前转生次数=1;
				}
				else
				{
					当前转生次数=cm.getPlayer().getjf4();
				}
				var 当前破功伤害=cm.getChar().getPGSXDJ()*10000+199999;
				var 本次升级所需破功=cm.getPlayer().getjf4()*10*10000+199999;
				var 本次升级所需金币=转生所需金币数量*当前转生次数;
				if(当前破功伤害 >= 本次升级所需破功)
				{
					add += "#b破攻伤害 #k> "+(cm.getPlayer().getjf4()*10*10000+199999)+" #r[√]\r\n"
				}
				else
				{
					add += "#b破攻伤害 #k> "+(cm.getPlayer().getjf4()*10*10000+199999)+" #r[X] 当前"+当前破功伤害+"\r\n"
				}
				if(cm.判断金币() >= 本次升级所需金币)
				{
					add += "#b需要金币：#k"+本次升级所需金币+" #r[√]\r\n"
				}
				else
				{
					add += "#b需要金币：#k"+本次升级所需金币+" #r[X] #r当前金币"+cm.判断金币()+"\r\n"
				}
				add += "#b需要材料：#v"+转生材料[0]+"#x"+材料数量[0]*当前转生次数+" #v"+转生材料[1]+"#x"+材料数量[1]*当前转生次数+"\r\n\r\n";
				add += ""+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n\r\n";
				add += "\r\n       #L1##d"+正方箭头+" #b开始转生#l     #L2##d"+正方箭头+" #b转生奖励领取#l";
				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
				if(cm.getBossLog("每日转生") == 每日转生次数限制)
				{
					cm.sendOk("你今日转生次数已达上限");
					cm.dispose();
				}
				else if(当前破功伤害 < 本次升级所需破功)
				{
					cm.sendOk("你的破功伤害达不到本次转生要求\r\n要求: "+"#b破攻伤害 #k> "+(cm.getPlayer().getjf4()*10*10000+199999)+" #r[X] 当前"+当前破功伤害+"\r\n");
					cm.dispose();
				}
				else if(cm.getPlayer().getLevel() < 250)
				{
					cm.sendOk("你的等级不足250级,无法转生");
					cm.dispose();
				}
				else if(!cm.haveItem(转生材料[0],材料数量[0]) || cm.haveItem(转生材料[1],材料数量[1]))
				{
					cm.sendOk("你的转生材料不足,请确认");
					cm.dispose();
				}
				else if(cm.判断金币() <本次升级所需金币)
				{
					cm.sendOk("你的金币不足啊,我很难帮你办事啊");
					cm.dispose();
				}
				else
				{
					cm.sendOk("1");
					cm.dispose();
				}
			}
			if (selection == 2) 
			{
					cm.dispose();
					cm.openNpc(3003332, "卷轴回收脚本");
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