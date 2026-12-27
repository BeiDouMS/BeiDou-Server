/*
	Keroben - Leafre Cave of life - Entrance
*/

var morph;
var status = -1;

function start() {
    status = -1;
    morph = 0;
    action(1, 0, 0);
}

function action(mode, type, selection) {
    if (mode == 1) {
	status++;
    } else {
	status--;
    }

	
	
    if (status == 0) {
	/*if (cm.getPlayer().getBossLog("hlg") >= 2) {
	cm.playerMessage(5, "一天只能打2次黑龙。");
	cm.sendOk("一天只能进入黑龙挑战2次");
	cm.dispose();
	return ;
	}*/
	//pi.playerMessage(5, "一天只能打2次扎昆。");
	//
	
	morph = cm.getMorphState();
	if ((morph == 2210003  ||  cm.haveItem(5220006,1))&&(cm.getPlayer().getBossLog("hlg") <= 5)) {//判断每天小于等于5次可进入
		//if (morph == 2210003 || cm.isQuestFinished(7301)) {
	    cm.sendNext("哦，我的兄弟！不要担心人类的入侵。我会保护你的一切。进来。");
	} else {
	    var hp = cm.getPlayerStat("HP");
	    if (hp > 500) {
		cm.addHP(-500);
	    } else if (hp > 1 && hp <= 500) {
		cm.addHP(-(hp - 1));
	    }
	    cm.sendNext("请检查背包有没有入场券和是否变身为龙族，每天只能进入3次，请离开此处!");
	}
    } else if (status == 1) {

	if (morph == 2210003 ) {
		//if (morph == 2210003 || cm.isQuestFinished(7301)) {
	    cm.cancelItem(2210003);
	    cm.warp(240050400, 0);
	    if (cm.haveItem(4031454)) { // Paladin
		cm.gainItem(4031454, -1);
		cm.gainItem(4031455, 1);
	    }
	    if (cm.getQuestStatus(6169) == 1) { // Temporary
		cm.gainItem(4031461, 1);
	    }
	} else {
		if(cm.haveItem(5220006,1) &&(cm.getPlayer().getBossLog("hlg") <= 5)){//判断每天小于等于3次可进入
			cm.gainItem(5220006, -1);
			cm.setBossLog("hlg");
			cm.warp(240050400, 0);
		}
else{
	    cm.warp(240040600, "st00");
}
	}
	cm.dispose();
    }
}