/*
 
 脚本内容：怪物挑战
 制作人：林一.QQ：1500663066
 制作时间：2020-10-15 23:30:56
 
 */
var 花1 = "#fEffect/CharacterEff/1050334/0/3#";  //紫色大花

function start() {
    status = -1;
    action(1, 0, 0);
}

function action(mode, type, selection) {
    if (status == 0 && mode == 0) {
        cm.dispose();
        return;
    }
    if (mode == 1) {
        status++;
    } else {
        status--;
    }
    if (status == 0) {
		var selStr = "			#r#e "+花1+"< 终极BOSS挑战 >"+花1+" #k#n\r\n\r\n#l";
		
	    selStr += "   #b这是里终极BOSS挑战地点,一共有5轮,挑战完所有关卡后即可领取最终奖励.!!!\r\n\r\n#l";
		selStr += "   #L888##bBOSS介绍\r\n\r\n#l";
		if(cm.getBossLog("挑战完成") > 0){//如果没有打完最终的BOSS,则此选项不会出现.
		selStr += " #L999##e#r领取最终奖励\r\n\r\n#l";//打完最终BOSS后,此选项出现.	
		selStr += " 你已经完成了今日的挑战!!!\r\n#l";
		}
		if(cm.getBossLog("挑战BOSS") == 0){//开始挑战第一个BOSS.
		selStr += " #L1##e#r开始挑战 - 第一关(第一个)\r\n#l";
		}
		if(cm.getBossLog("挑战BOSS") == 1){//第一轮如果没有打完,则不会选择打第二个BOSS的选项框.
		selStr += " #L2##e#r开始挑战 - 第二关(第二个)\r\n#l";
		}
		if(cm.getBossLog("挑战BOSS") == 2){//第一轮如果没有打完,则不会选择打第二个BOSS的选项框.
		selStr += " #L3##e#r开始挑战 - 第三关(第三个)\r\n#l";
		}
		if(cm.getBossLog("挑战BOSS") == 3){//第一轮如果没有打完,则不会选择打第二个BOSS的选项框.
		selStr += " #L4##e#r开始挑战 - 第四关(第四个)\r\n#l";
		}
		if(cm.getBossLog("挑战BOSS") == 4){//第一轮如果没有打完,则不会选择打第二个BOSS的选项框.
		selStr += " #L5##e#r开始挑战 - 第五关(第五个)\r\n#l";
		}
		cm.sendSimple(selStr);
		}else if (status == 1) {
        switch (selection) {
		    
		case 1:
			if (!cm.isLeader()) { 
            cm.sendOk("请让你的队长和我说话!");
            
			} else if(cm.partyMembersInMap() > 3){
			cm.sendOk("你的队伍人数不能超过3人!!!");
						
			} else if (cm.getPlayer().getMap().getMonsterById(9900000)){//判断是否召唤过BOSS,如果召唤了则无法继续召唤.
			cm.sendOk("无法重复召唤BOSS!!!");
			
			} else if(cm.getPlayer().getMeso() < 2000000){
			cm.sendOk("金币不足,需要200W!");	
			} else {
			var mob1 = 9900000; 
			cm.gainMeso(-2000000);
			cm.spawnMobOnMap(mob1,1,2,190,970000005);//括号内分别对应,怪物ID、怪物数量、X坐标、Y坐标、召唤地图。
			cm.setBossLog("挑战BOSS");
			cm.sendOk(" #b挑战开始,请击杀 #r#o9900000# #b后再点击我进行下一轮!!!#k");
			
			}
			cm.dispose();
			break;
		case 2:
			if (!cm.isLeader()) { 
            cm.sendOk("请让你的队长和我说话!");
            
			} else if(cm.partyMembersInMap() > 3){
			cm.sendOk("你的队伍人数不能超过3人!!!");
			
			} else if (cm.getPlayer().getMap().getMonsterById(9900000)){//判断上一轮BOSS是否死亡,如果没有死亡则无法召唤此轮BOSS.
			cm.sendOk("你还未击杀第一轮BOSS.\r\n\r\n请先击杀 #r#o9700000# 后再召唤第二轮BOSS.");
			
			} else if (cm.getPlayer().getMap().getMonsterById(9900001)){//判断是否召唤过BOSS,如果召唤了则无法继续召唤.
			cm.sendOk("无法重复召唤BOSS!!!");
			
			} else if(cm.getPlayer().getMeso() < 2000000){
			cm.sendOk("金币不足,需要200W!");	
			} else {
			var mob2 = 9900001; 
			cm.gainMeso(-2000000);
			cm.spawnMobOnMap(mob2,1,2,190,970000005);//括号内分别对应,怪物ID、怪物数量、X坐标、Y坐标、召唤地图。
			cm.setBossLog("挑战BOSS");
			cm.sendOk(" #b挑战开始,请击杀 #r#o9900001# #b后再点击我进行下一轮!!!#k");
						
			}
			cm.dispose();
			break;
		case 3:
			if (!cm.isLeader()) { 
            cm.sendOk("请让你的队长和我说话!");
            
			} else if(cm.partyMembersInMap() > 3){
			cm.sendOk("你的队伍人数不能超过3人!!!");
						
			} else if (cm.getPlayer().getMap().getMonsterById(9900001)){//判断上一轮BOSS是否死亡,如果没有死亡则无法召唤此轮BOSS.
			cm.sendOk("你还未击杀第二轮BOSS.\r\n\r\n请先击杀 #r#o9700001# 后再召唤第三轮BOSS.");
			
			} else if (cm.getPlayer().getMap().getMonsterById(9900002)){//判断是否召唤过BOSS,如果召唤了则无法继续召唤.
			cm.sendOk("无法重复召唤BOSS!!!");
			
			} else if (cm.getPlayer().getMeso() < 2000000){
			cm.sendOk("金币不足,需要200W!");	
			} else {
			var mob3 = 9900002; 
			cm.gainMeso(-2000000);
			cm.spawnMobOnMap(mob3,1,2,190,970000005);//括号内分别对应,怪物ID、怪物数量、X坐标、Y坐标、召唤地图。
			cm.setBossLog("挑战BOSS");
			//cm.setBossLog("挑战完成");//最后一个boss用加这个  表示完成 然后可以领取奖励
			cm.sendOk(" #b挑战开始,请击杀 #r#o9900002# #b后再点击我进行下一轮!!!#k");
						
			}
			cm.dispose();
			break;

					case 4:
			if (!cm.isLeader()) { 
            cm.sendOk("请让你的队长和我说话!");
            
			} else if(cm.partyMembersInMap() > 3){
			cm.sendOk("你的队伍人数不能超过3人!!!");
						
			} else if (cm.getPlayer().getMap().getMonsterById(9900002)){//判断上一轮BOSS是否死亡,如果没有死亡则无法召唤此轮BOSS.
			cm.sendOk("你还未击杀第三轮BOSS.\r\n\r\n请先击杀 #r#o9700002# 后再召唤第三轮BOSS.");
			
			} else if (cm.getPlayer().getMap().getMonsterById(9900003)){//判断是否召唤过BOSS,如果召唤了则无法继续召唤.
			cm.sendOk("无法重复召唤BOSS!!!");
			
			} else if (cm.getPlayer().getMeso() < 2000000){
			cm.sendOk("金币不足,需要200W!");	
			} else {
			var mob3 = 9900003; 
			cm.gainMeso(-2000000);
			cm.spawnMobOnMap(mob3,1,2,190,970000005);//括号内分别对应,怪物ID、怪物数量、X坐标、Y坐标、召唤地图。
			cm.setBossLog("挑战BOSS");
			//cm.setBossLog("挑战完成");//最后一个boss用加这个  表示完成 然后可以领取奖励
			cm.sendOk(" #b挑战开始,请击杀 #r#o9900003# #b后再点击我进行下一轮!!!#k");
						
			}
			cm.dispose();
			break;

					case 5:
			if (!cm.isLeader()) { 
            cm.sendOk("请让你的队长和我说话!");
            
			} else if(cm.partyMembersInMap() > 3){
			cm.sendOk("你的队伍人数不能超过3人!!!");
						
			} else if (cm.getPlayer().getMap().getMonsterById(9900003)){//判断上一轮BOSS是否死亡,如果没有死亡则无法召唤此轮BOSS.
			cm.sendOk("你还未击杀第三轮BOSS.\r\n\r\n请先击杀 #r#o9700005# 后再召唤第三轮BOSS.");
			
			} else if (cm.getPlayer().getMap().getMonsterById(9900004)){//判断是否召唤过BOSS,如果召唤了则无法继续召唤.
			cm.sendOk("无法重复召唤BOSS!!!");
			
			} else if (cm.getPlayer().getMeso() < 2000000){
			cm.sendOk("金币不足,需要200W!");	
			} else {
			var mob3 = 9900004; 
			cm.gainMeso(-2000000);
			cm.spawnMobOnMap(mob3,1,2,190,970000005);//括号内分别对应,怪物ID、怪物数量、X坐标、Y坐标、召唤地图。
			cm.setBossLog("挑战BOSS");
			cm.setBossLog("挑战完成");//最后一个boss用加这个  表示完成 然后可以领取奖励
			cm.sendOk(" #b挑战开始,请击杀 #r#o9900004# #b后再点击我领取奖励!!!#k");
						
			}
			cm.dispose();
			break;
		case 888:
			
			cm.sendOk("此处修改为副本介绍!");
			
			cm.dispose();
			break;
		case 999:
			if(cm.getBossLog("挑战完成奖励") >= 1){//判断该奖励每天只能领取1次.
			cm.sendOk("该奖励每天只能领取1次!!!");
			
			}else if(cm.getBossLog("挑战完成") < 1){//打完最终关卡时,存入一个"挑战完成"的bosslog,判断是否通关,通关则给奖励.
			cm.sendOk("你还没有挑战完成哦!!!");
			
			}else{
			cm.gainMeso(+10000000);//给奖励的位子,自行添加奖励.
			cm.gainItem(4000313,100);//黄金枫叶
			cm.gainItem(2340000,5);//祝福卷
			cm.gainItem(2049100,5);//混沌卷
			cm.setmoneyb(30);//奖励元宝
			cm.sendOk("领取最终奖励成功.\r\n\r\n奖励:1000万金币!");
			cm.setBossLog("挑战完成奖励");
			
			}
			cm.dispose();
			break;
			
        }
    }
}