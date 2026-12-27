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
				add += "                 "+标题左+"#b#e - #k#n#e"+"#b怪物卡片"+"#b#e - #k#n#e#r"+标题右+"\r\n\r\n";
				add += "    "+边框上拐角左+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+兔子头+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上拐角右+"\r\n";
				add += "   #L1##e#d"+正方箭头+"   第一阶段   "+正方箭头+"#l #L6##e#d"+正方箭头+"   第六阶段   "+正方箭头+"#l\r\n\r\n";
				add += "   #L2##e#d"+正方箭头+"   第二阶段   "+正方箭头+"#l #L7##e#d"+正方箭头+"   第七阶段   "+正方箭头+"#l\r\n\r\n";
				add += "   #L3##e#d"+正方箭头+"   第三阶段   "+正方箭头+"#l #L8##e#d"+正方箭头+"   第八阶段   "+正方箭头+"#l\r\n\r\n";
				add += "   #L4##e#d"+正方箭头+"   第四阶段   "+正方箭头+"#l #L9##e#d"+正方箭头+"   第九阶段   "+正方箭头+"#l\r\n\r\n";
				add += "   #L5##e#d"+正方箭头+"   第五阶段   "+正方箭头+"#l #L10##e#d"+正方箭头+"   第十阶段   "+正方箭头+"#l\r\n\r\n";
				add+= "    "+边框下拐角左+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下拐角右+"\r\n";
				add += "\r\n       #L12##r[ #b收集完成我可以获得什么奖励？ #r]\r\n\r\n";
				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 12) 
			{
					cm.dispose();
					cm.sendOk("#b[ #d第1阶段 #b] #d获得#r全属性10#d的#b#z1112961##d一枚\r\n#b[ #d第2阶段 #b] #d升级为#r全属性20#d的#b#z1112961#\r\n#b[ #d第3阶段 #b] #d升级为#r全属性30#d的#b#z1112961#\r\n#b[ #d第4阶段 #b] #d升级为#r全属性40#d的#b#z1112961#\r\n#b[ #d第5阶段 #b] #d升级为#r全属性50#d的#b#z1112961#\r\n#b[ #d第6阶段 #b] #d获得#r全属性10#d的#b#z1112905#\r\n#b[ #d第7阶段 #b] #d升级为#r全属性20#d的#b#z1112905#\r\n#b[ #d第8阶段 #b] #d升级为#r全属性30#d的#b#z1112905#\r\n#b[ #d第9阶段 #b] #d升级为#r全属性40#d的#b#z1112905#\r\n#b[ #d第10阶段 #b] #d升级为#r全属性50#d的#b#z1112905#\r\n\r\n#b[ #d全收集奖励 #b] \r\n#d获得#r全属性100#d的#b#z1142726#勋章#d一枚\r\n#v1902241# #v1912241# #r全属性20#d新版坐骑一套\r\n");
			}
			if (selection == 1) 
			{
					cm.dispose();
					cm.openNpc(3003332, "怪物卡片1");
			}
			if (selection == 2) 
			{
					cm.dispose();
					cm.openNpc(3003332, "怪物卡片2");
			}
			if (selection == 3) 
			{
					cm.dispose();
					cm.openNpc(3003332, "怪物卡片3");
			}
			if (selection == 4) 
			{
					cm.dispose();
					cm.openNpc(3003332, "怪物卡片4");
			}
			if (selection == 5) 
			{
					cm.dispose();
					cm.openNpc(3003332, "怪物卡片5");
			}
			if (selection == 6) 
			{
					cm.dispose();
					cm.openNpc(3003332, "怪物卡片6");
			}
			if (selection == 7) 
			{
					cm.dispose();
					cm.openNpc(3003332, "怪物卡片7");
			}
			if (selection == 8) 
			{
					cm.dispose();
					cm.openNpc(3003332, "怪物卡片8");
			}
			if (selection == 9) 
			{
					cm.dispose();
					cm.openNpc(3003332, "怪物卡片9");
			}
			if (selection == 10) 
			{
					cm.dispose();
					cm.openNpc(3003332, "怪物卡片10");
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