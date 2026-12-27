/* ==================
 脚本类型: NPC	    
 =====================
 */
/* importPackage(java.lang);
importPackage(java.util);
importPackage(Packages.tools);
importPackage(Packages.server.quest);
importPackage(Packages.client);
importPackage(Packages.scripting);
importPackage(Packages.handling.channel);
importPackage(Packages.handling);
importPackage(Packages.handling.word); */
var ca = java.util.Calendar.getInstance();
var year = ca.get(java.util.Calendar.YEAR); //获得年份
var month = ca.get(java.util.Calendar.MONTH) + 1; //获得月份
var day = ca.get(java.util.Calendar.DATE);//获取日
var hour = ca.get(java.util.Calendar.HOUR_OF_DAY); //获得小时
var minute = ca.get(java.util.Calendar.MINUTE);//获得分钟
var second = ca.get(java.util.Calendar.SECOND); //获得秒
var weekday = ca.get(java.util.Calendar.DAY_OF_WEEK);
var ca = java.util.Calendar.getInstance();
var year = ca.get(java.util.Calendar.YEAR); //获得年份
var month = ca.get(java.util.Calendar.MONTH) + 1; //获得月份
var day = ca.get(java.util.Calendar.DATE);//获取日
var hour = ca.get(java.util.Calendar.HOUR_OF_DAY); //获得小时
var minute = ca.get(java.util.Calendar.MINUTE);//获得分钟
var second = ca.get(java.util.Calendar.SECOND); //获得秒
add = "#fEffect/CharacterEff/1112903/0/0#";//红桃心
var aaa = "#fUI/UIWindow.img/Quest/icon9/0#";//红色右箭头
var zzz = "#fUI/UIWindow.img/Quest/icon8/0#";//蓝色右箭头
var sss = "#fUI/UIWindow.img/QuestIcon/3/0#";//选择道具
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var 感叹号 = "#fUI/UIWindow/Quest/icon0#";
var 美化new = "#fUI/UIWindow/Quest/icon5/1#";
var 红色箭头 = "#fEffect/CharacterEff/1112908/0/1#";  //彩光3
var ttt1 = "#fEffect/CharacterEff/1062114/1/0#";  //爱心
var 蓝色角点 = "#fUI/UIWindow.img/PvP/Scroll/enabled/next2#";
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var 爱心 = "#fEffect/CharacterEff/1022223/4/0#";
var 粉爱心 = "#fItem/Etc/0427/04270005/Icon8/1#";  //
var 菊花 = "#fUI/PredictHarmony/card/19#";//卡片效果菊花
var 笑 = "#fUI/GuildBBS/GuildBBS/Emoticon/Basic/0#";//笑脸
var 金枫叶 ="#fMap/MapHelper/weather/maple/2#";
var 红枫叶 ="#fMap/MapHelper/weather/maple/1#";
var 巫女 ="#fMap/MapHelper/weather/witch/0#";//巫女
var 气球 ="#fMap/MapHelper/weather/balloon/4#";//气球
var 射箭 ="#fMap/MapHelper/weather/LoveEffect2/4/0#";//射箭
var 玫瑰 ="#fMap/MapHelper/weather/rose/0#";//玫瑰花
var 烟花 ="#fMap/MapHelper/weather/squib/squib1/3#";//烟花
var 玫瑰 ="#fMap/MapHelper/weather/rose/0#";//玫瑰花
var 爱心 = "#fEffect/CharacterEff/1022223/4/0#";
var 大粉红爱心 = "#fItem/Etc/0427/04270001/Icon8/4#";  //
var 小粉红爱心 = "#fItem/Etc/0427/04270001/Icon8/5#";  //
var 小黄星 = "#fItem/Etc/0427/04270001/Icon9/0#";  //
var 大黄星 = "#fItem/Etc/0427/04270001/Icon9/1#";  //
var 小水滴 = "#fItem/Etc/0427/04270001/Icon10/5#";  //
var 大水滴 = "#fItem/Etc/0427/04270001/Icon10/4#";  //
var tz = "#fEffect/CharacterEff/1082565/4/0#";  //粉兔子
var tz1 = "#fEffect/CharacterEff/1082565/0/0#";  //橙兔子
var tz2 = "#fEffect/CharacterEff/1082565/2/0#";  //蓝兔子
var 邪恶小兔 = "#fEffect/CharacterEff/1112960/3/0#";  //邪恶小兔 【小】
var 邪恶小兔2 = "#fEffect/CharacterEff/1112960/3/1#";  //邪恶小兔 【大】
var 小游戏图标 = "#fUI/UIWindow/Minigame/Omok/stone/0/black/0#";
var 星星 ="#fMap/MapHelper/weather/witch/3#";
var 标题右 = "#fUI/ChatBalloon/119/se#";
var 标题左 = "#fUI/ChatBalloon/119/sw#";
var 边框上拐角左 = "#fUI/ChatBalloon/122/nw#";
var 边框上拐角右 = "#fUI/ChatBalloon/122/ne#";
var 边框上 = "#fUI/ChatBalloon/122/n#";
var 边框下拐角左 = "#fUI/ChatBalloon/122/sw#";
var 边框下拐角右 = "#fUI/ChatBalloon/122/se#";
var 边框下 = "#fUI/ChatBalloon/122/s#";
var 兔子头 = "#fUI/ChatBalloon/122/head#";
function start() {
    status = -1;

    action(1, 0, 0);
}

function action(mode, type, selection) {
    if (mode == -1) {
        cm.dispose();
    } else {
        if (status >= 0 && mode == 0) {

            cm.sendOk("感谢你的光临！");
            cm.dispose();
            return;
        }
        if (mode == 1) {
            status++;
        } else {
            status--;
        }
        if (status == 0) {

			
			var tex2 = "";
            var text = "";
            for (i = 0; i < 10; i++) {
                text += "";
            }
			text += "                 "+标题左+"#b#e - #k#n#e"+"#b怪物卡片"+"#b#e - #k#n#e#r"+标题右+"\r\n\r\n"
			text += "    "+边框上拐角左+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+兔子头+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上拐角右+"\r\n"
			text += "             #L11##e#r"+正方箭头+"   免费卡片   "+正方箭头+"#l\r\n\r\n"
			text += "   #L1##e#d"+正方箭头+"   第一阶段   "+正方箭头+"#l #L6##e#d"+正方箭头+"   第六阶段   "+正方箭头+"#l\r\n\r\n"
			text += "   #L2##e#d"+正方箭头+"   第二阶段   "+正方箭头+"#l #L7##e#d"+正方箭头+"   第七阶段   "+正方箭头+"#l\r\n\r\n"
			text += "   #L3##e#d"+正方箭头+"   第三阶段   "+正方箭头+"#l #L8##e#d"+正方箭头+"   第八阶段   "+正方箭头+"#l\r\n\r\n"
            text += "   #L4##e#d"+正方箭头+"   第四阶段   "+正方箭头+"#l #L9##e#d"+正方箭头+"   第九阶段   "+正方箭头+"#l\r\n\r\n"
			text += "   #L5##e#d"+正方箭头+"   第五阶段   "+正方箭头+"#l #L10##e#d"+正方箭头+"   第十阶段   "+正方箭头+"#l\r\n\r\n"
            text+= "    "+边框下拐角左+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下拐角右+"\r\n"

            cm.sendOk(text); 
        } else if (selection == 1) {//第一阶段
            cm.openNpc(3003332,  "怪物卡片1");
			cm.dispose();
		} else if (selection == 2) {//第二阶段
            cm.openNpc(9900004, "怪物卡片2");
			cm.dispose();
        } else if (selection == 3) {//第三阶段
            cm.openNpc(9900004, "怪物卡片3");
			cm.dispose();			
		} else if (selection == 4) {//第四阶段
            cm.openNpc(9900004, "怪物卡片4");
			cm.dispose();			
		} else if (selection == 5) {//第五阶段
            cm.openNpc(9900004, "怪物卡片5");
			cm.dispose();
        } else if (selection == 6) {//第六阶段
            cm.openNpc(9900004, "怪物卡片6");	
			cm.dispose();			
	    } else if (selection == 7) {//第七阶段
            cm.openNpc(9900004, "怪物卡片7");
			cm.dispose();
		} else if (selection == 8) {//第八阶段
            cm.openNpc(9900004, "怪物卡片8");
			cm.dispose();
		} else if (selection == 9) {//第八阶段
            cm.openNpc(9900004, "怪物卡片9");
			cm.dispose();
		} else if (selection == 10) {//第八阶段
            cm.openNpc(9900004, "怪物卡片10");
			cm.dispose();
		} else if (selection == 11) {//第八阶段
            cm.openNpc(9900004, "怪物卡片免费");
			cm.dispose();

	}}}
		
    
    