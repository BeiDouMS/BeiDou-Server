/* ==================
 脚本类型: NPC	    
 =====================
 */
/* importPackage(java.lang);
importPackage(java.util);
importPackage(Packages.tools);
importPackage(Packages.server.quest);
importPackage(Packages.server);
importPackage(Packages.client);
importPackage(Packages.scripting);
importPackage(Packages.handling.channel);
importPackage(Packages.handling);
importPackage(Packages.handling.word);
importPackage(Packages.tools.packet); */
var ca = java.util.Calendar.getInstance();
var year = ca.get(java.util.Calendar.YEAR); //获得年份
var month = ca.get(java.util.Calendar.MONTH) + 1; //获得月份
var day = ca.get(java.util.Calendar.DATE);//获取日
var hour = ca.get(java.util.Calendar.HOUR_OF_DAY); //获得小时
var minute = ca.get(java.util.Calendar.MINUTE);//获得分钟
var second = ca.get(java.util.Calendar.SECOND); //获得秒
var weekday = ca.get(java.util.Calendar.DAY_OF_WEEK);
var 标题右 = "#fUI/ChatBalloon/119/se#";
var 标题左 = "#fUI/ChatBalloon/119/sw#";
var 边框上拐角左 = "#fUI/ChatBalloon/122/nw#";
var 边框上拐角右 = "#fUI/ChatBalloon/122/ne#";
var 边框上 = "#fUI/ChatBalloon/122/n#";
var 边框下拐角左 = "#fUI/ChatBalloon/122/sw#";
var 边框下拐角右 = "#fUI/ChatBalloon/122/se#";
var 边框下 = "#fUI/ChatBalloon/122/s#";
var 兔子头 = "#fUI/ChatBalloon/122/head#";
var 锁锁 = "#fUI/UIWindow/Minigame/Common/Lock#"
var 选择 = 0;
var BK1 = 0;
var BK2 = 0;
var BK21 = 0;
var BK3 = 0;
var BK4 = 0;
var BK5 = 0;
var BK6 = 0;
var BK7 = 0;
var BK8 = 0;
var GWIMG = "";
var PD = true;
function start() {
	status = -1;
	action(1, 0, 0);
}

function action(mode, type, selection) {
	if(mode == -1) {
		cm.dispose();
	} else {
		if(status >= 0 && mode == 0) {
			//点否之后
		}
		if(mode == 1) {
			status++;
		} else {
			status--;
		}
		if(status == 0) {
			var tex2 = "";
			var text = "";
			for(i = 0; i < 10; i++) {
				text += "";
			}

			text += "                " + 标题左 + "#b#e - #k#n#e#r" + "#r怪物卡片" + "#b#e - #k#n#e#r" + 标题右 + "\r\n\r\n#k#n";

			text += "    " + 边框上拐角左 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上 + 兔子头 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上 + 边框上拐角右 + "\r\n#k#n";
			//红色标签
			for(var a = 2388000; a < 2388020; a++) {
				BK1 = "0" + a;
				GWIMG = "#fItem/Consume/0238/" + BK1 + "/info/iconRaw#";
				var hr1 = (1 + a) % 4;
				if(hr1 == 1) {
					text += "          "
				}
				if(cm.getPlayer().getMonsterBook().getLevelByCard(BK1)<1){
					PD=false;
				}
				text += "" + GWIMG + "#e#b[#k#r" + cm.getPlayer().getMonsterBook().getLevelByCard(BK1) + "#k#b]#k#n ";
				var hr = (6 + a) % 4;
				if(hr == 1) {
					text += "\r\n" 
				}
			}
			text += "\r\n"
			text += "\r\n"
			if(cm.getPlayer().getOneTimeLog("怪物卡片X") >= 10){//判断永久记录 
			text += "        #r#e你已完成以上所有卡片收集,并已领取奖励#k#l\r\n\r\n"
			cm.dispose();
			} else {
			text += "        #L1##r完成以上所有卡片收集,点击领取奖励#k#l\r\n\r\n"
			}
			//橙色标签

			text += "    " + 边框下拐角左 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下 + 边框下拐角右 + "\r\n";

			cm.sendOk(text);
		} else if(selection == 1) {
			if(cm.getPlayer().getOneTimeLog("怪物卡片X") >= 10){//判断永久记录
            cm.sendOk("#b你已经领取过怪物卡片10阶段奖励,请冲刺下一阶段吧.");	
            cm.dispose();	
        } else if(PD == false){//判断永久记录
		    cm.sendOk("#b你的卡片不足,请继续努力吧.");	
			cm.dispose();
		} else {
			cm.getPlayer().setOneTimeLog("怪物卡片X");//给永久记录
	   var ii = MapleItemInformationProvider.getInstance();		                
       var type = ii.getInventoryType(1112961); //获得装备的类形
       var toDrop = ii.randomizeStats(ii.getEquipById(1112961)).copy(); // 生成一个Equip类
	   //var temptime = (System.currentTimeMillis() + 1 * 72 * 60 * 60 * 1000); //时间  24这个位置代表小时
//toDrop.setExpiration(temptime); 
toDrop. setFlag(1);//上锁
toDrop. setStr(1);//给力量
toDrop. setDex(1);//给敏捷 
toDrop. setInt(1);//给智力
toDrop. setLuk(1);//给运气
//toDrop. setHp(2000);//给HP
//toDrop. setMp(1000);//给MP
toDrop. setWatk(1);//攻击
toDrop. setMatk(1);//魔法力
toDrop. setWdef(0);//物理防御
toDrop. setMdef(0);//魔法防御
toDrop. setAcc(0);//命中
toDrop. setAvoid(0);//回避
toDrop. setHands(0);//手技
toDrop. setSpeed(0);//移动
toDrop. setJump(0);//跳跃*/
cm.getPlayer().getInventory(type).addItem(toDrop);//将这个装备放入包中
cm.getC().getSession().write(MaplePacketCreator.addInventorySlot(type, toDrop, false)); //刷新背包

        cm.sendOk("恭喜你,成功领取了怪物卡片第10阶段!");
        cm.itemlaba("【怪物卡片系统】","恭喜玩家 " + cm.getPlayer().getName() + " 成功完成怪物卡片第10阶段.", toDrop, 15);
		status = -1; 

}

		}
	}
}