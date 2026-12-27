
var 红色左上 = "#fUI/ChatBalloon/33/nw#";
var 红色右上 = "#fUI/ChatBalloon/33/ne#";
var 红色上中 = "#fUI/ChatBalloon/33/n#";
var 红色下中 = "#fUI/ChatBalloon/33/s#";
var 红色左下 = "#fUI/ChatBalloon/33/sw#";
var 红色右下 = "#fUI/ChatBalloon/33/se#";
var 黄1 ="#fUI/GuildMark.img/Mark/Letter/00005027/3#";
var 黄2 ="#fUI/GuildMark.img/Mark/Letter/00005028/3#";
var 黄3 ="#fUI/GuildMark.img/Mark/Letter/00005029/3#";
var 黄4 ="#fUI/GuildMark.img/Mark/Letter/00005030/3#";
var 黄5 ="#fUI/GuildMark.img/Mark/Letter/00005031/3#";
var 黄6 ="#fUI/GuildMark.img/Mark/Letter/00005032/3#";
var 黄7 ="#fUI/GuildMark.img/Mark/Letter/00005033/3#";
var 黄8 ="#fUI/GuildMark.img/Mark/Letter/00005034/3#";
var 黄9 ="#fUI/GuildMark.img/Mark/Letter/00005035/3#";
var 黄色剑 ="#fUI/GuildMark.img/Mark/Etc/00009003/3#";
var 小hot = "#fUI/CashShop.img/CSEffect/hot/0#";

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
			
			
				var add = "\r\n";
				add += "   "+红色左上+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色上中+红色右上+"\r\n";

				add += "               #r[ #d鉴定后可随机获得装备品级 #r]\r\n";
				add += "               #d不同的方式会影响到最终的结果\r\n"
				add += "\r\n\r\n"
				add += "                      -  "+小hot+"  -\r\n";
				add += "\t\t #L1##d"+黄1+" #d使用金币鉴定 #b[最高可出传说]#l\r\n";
				add += "\t\t #L2##d"+黄2+" #d使用点券鉴定 #b[最高可出神赐]#l\r\n";
				add += "\t\t #L3##d"+黄3+" #d使用元宝鉴定 #b[可出永恒缔造]#l\r\n";
				add += "\t\t #L4##d"+黄4+" #d查看品级说明 #r[新手必看]#l\r\n\r\n";
				add+= "   "+红色左下+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色下中+红色右下+"\r\n";

				cm.sendSimple(add);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 4) 
			{//<精良<稀有<完美<卓越<史诗<传说<远古<不朽<圣物<神赐<惊绝一世<万古流芳<永恒缔造\r\n";
				var add = "                    #b装备品级说明   \r\n";
				add += "#d                装备一共分为14个等级\r\n\r\n";
				add += 蓝色角点+" #d普通 #b[全属性+3]\r\n"
				add += 蓝色角点+" #d稀有 #b[全属性+5]\r\n"
				add += 蓝色角点+" #d完美 #b[全属性+8]\r\n"
				add += 蓝色角点+" #d卓越 #b[全属性+12]\r\n"
				add += 蓝色角点+" #d史诗 #b[全属性+18]\r\n"
				add += 蓝色角点+" #d传说 #b[全属性+25]\r\n"
				add += 蓝色角点+" #d远古 #b[全属性+38]\r\n"
				add += 蓝色角点+" #d不朽 #b[全属性+50]\r\n"
				add += 蓝色角点+" #d圣物 #b[全属性+75]\r\n"
				add += 蓝色角点+" #d神赐 #b[全属性+88]\r\n"
				add += 蓝色角点+" #r惊绝一世 #b[全属性+116]\r\n"
				add += 蓝色角点+" #r万古流芳 #b[全属性+172]\r\n"
				add += 蓝色角点+" #r永恒缔造 #b[全属性+239]\r\n\r\n"

				add += 红色箭头+" #d鉴定后的装备可以进行#b洗练#d和#b觉醒\r\n"
				add += 红色箭头+" #d洗练可以让装备重新随机获得一个品级\r\n"
				add += 红色箭头+" #d觉醒会让装备变为最终状态(不可洗练，不可强化)\r\n   成功的话可以让装备属性翻倍\r\n"
				cm.sendOk(add);
				cm.dispose();
			}
			if (selection == 1) 
			{
					cm.dispose();
					cm.openNpc(9010041, "鉴定系统-金币");
			}
			if (selection == 2) 
			{
					cm.dispose();
					cm.openNpc(9010041, "鉴定系统-点券");
			}
			if (selection == 3) 
			{
					cm.dispose();
					cm.openNpc(9010041, "鉴定系统-元宝");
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
var 彩虹 ="#fSkill/1000.img/skill/10001011/affected/1#";
var 大黄星 = "#fItem/Etc/0427/04270001/Icon9/1#";  //
var 小兔 = "#fEffect/CharacterEff/1112960/3/0#";  //邪恶小兔 【小】
var 小水滴 = "#fItem/Etc/0427/04270001/Icon10/5#";  //
var 大水滴 = "#fItem/Etc/0427/04270001/Icon10/4#";  //
var 红爱心 ="#fEffect/CharacterEff/1112905/0/1#";
var 金币图标 = "#fUI/UIWindow.img/QuestIcon/7/0#";
var aaa = "#fUI/UIWindow.img/Quest/icon9/0#";
var zzz = "#fUI/UIWindow.img/Quest/icon8/0#";
var sss = "#fUI/UIWindow.img/QuestIcon/3/0#";