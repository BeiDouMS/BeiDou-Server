/* var 美化1 = "#fUI/ChatBalloon.img/pet/120/nw#";//选择道具
var 美化3 = "#fUI/ChatBalloon.img/pet/120/ne#";//选择道具
var 美化2 = "#fUI/ChatBalloon.img/pet/120/n#";//选择道具
var 美化4 = "#fUI/ChatBalloon.img/pet/120/sw#";//选择道具
var 美化5 = "#fUI/ChatBalloon.img/pet/120/se#";//选择道具
var 美化6 = "#fUI/ChatBalloon.img/pet/120/s#";//选择道具
var 美化7 = "#fUI/ChatBalloon.img/156/arrow#";//选择道具 */
var 黄1 ="#fUI/GuildMark.img/Mark/Letter/00005027/3#";
var 黄2 ="#fUI/GuildMark.img/Mark/Letter/00005028/3#";
var 黄3 ="#fUI/GuildMark.img/Mark/Letter/00005029/3#";
var 黄4 ="#fUI/GuildMark.img/Mark/Letter/00005030/3#";
var 黄5 ="#fUI/GuildMark.img/Mark/Letter/00005031/3#";
var 黄6 ="#fUI/GuildMark.img/Mark/Letter/00005032/3#";
var 黄7 ="#fUI/GuildMark.img/Mark/Letter/00005033/3#";
var 黄8 ="#fUI/GuildMark.img/Mark/Letter/00005034/3#";
var 黄9 ="#fUI/GuildMark.img/Mark/Letter/00005035/3#";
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
			
			
				var add = "   \t\t"+彩虹+"  #e#d 主线任务 #k#n  #r  "+彩虹+"#b#k#n\r\r\n";
				add += "               #r[ #d每个玩家必做的任务 #r]\r\n";
				add += "\r\n\r\n"
				add += "\t\t      #L1##d"+黄1+" #k[初级] #b初识浩浩岛#l\r\n";
				add += "\t\t      #L2##d"+黄2+" #k[中级] #b略展身手#l\r\n";
				//add += "\t\t      #L3##d"+黄3+" #k[高级] #b扬名立万#l\r\n";
				//add += "\t\t      #L4##d"+黄4+" #k[终极] #b名扬四海#l\r\n";
				//add += "\t\t      #L5##d"+黄5+" #k[秘密] #b哥只是个传说#l\r\n";
				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
					cm.dispose();
					cm.openNpc(3003332, "主线任务1");
			}
			if (selection == 2) 
			{
				if(cm.getPlayer().getPrizeLog("初级主线任务10") != 0)
				{
					cm.dispose();
					cm.openNpc(3003332, "主线任务2");
				}
				else
				{
					cm.playerMessage(1, "你还没完成初级主线任务"); 
					cm.dispose();
				}
			}
			if (selection == 3) 
			{
					cm.dispose();
					cm.sendOk("暂不开放");
			}
			if (selection == 4) 
			{
					cm.dispose();
					cm.sendOk("暂不开放");
			}
			if (selection == 5) 
			{
					cm.dispose();
					cm.sendOk("暂不开放");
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