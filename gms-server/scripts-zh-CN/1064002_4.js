
var ca = java.util.Calendar.getInstance();
var year = ca.get(java.util.Calendar.YEAR); //获得年份
var month = ca.get(java.util.Calendar.MONTH) + 1; //获得月份
var day = ca.get(java.util.Calendar.DATE); //获取日
var hour = ca.get(java.util.Calendar.HOUR_OF_DAY); //获得小时
var minute = ca.get(java.util.Calendar.MINUTE); //获得分钟
var second = ca.get(java.util.Calendar.SECOND); //获得秒
var weekday = ca.get(java.util.Calendar.DAY_OF_WEEK);
var 礼包物品 = "#v1302000#";
var x1 = "1302000,+1"; // 物品ID,数量
var x2;
var x3;
var x4;

var 挑战次数 = 1;
var 进阶挑战次数 = 1;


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
        }
        else {
            status--;
        }
        if (status == 0) {
			if(cm.getPlayer().getMapId() == 271040100){
				cm.sendYesNo("你要出去么？");
			}else{
				var tex2 = "";
				var text = "";
				for (i = 0; i < 10; i++) {
					text += "";
				}
				
				//  text += "#e#r 这里是扎昆的祭台 .\r\n"//3     
					text += "#e#r #e<BOSS - 贝伦>#n\r\n进图要求:#v4110001#x1\r\n#r(玩家每个账号每天可以入场#e" + 挑战次数 + "次#n,入场记录#e每天午夜0点#n将会初始化)\r\n#b\r\n"
				  text += "#L1##d 申请进入贝伦(队员会同时移动。)#l\r\n" 
				  text += "#L3##d 申请进入进阶贝伦(队员会同时移动。)#l\r\n"				  
				  text += "#L2##d 返回自由 \r\n\r\n"//3
			 //   text += "#L5##d 回城自由 \r\n\r\n"//3
			 //   text += "#L2##d 拉回掉线队友 \r\n\r\n"//3
			 
			 
				  cm.sendSimple(text);
			} 
		} else if (status == 1){

			if (selection == 3) {
				if (cm.getParty() == null) { // 没有组队
					cm.sendOk("请组队后和我谈话。");
					cm.dispose();
				} else if (cm.getPlayerCount(105200800) > 1 || cm.getPlayerCount(105200810) > 1) {
					cm.sendOk("已经有人挑战进阶贝伦了，你无法进入!");
					cm.dispose();
				} else if (!cm.isLeader()) { // Not Party Leader
				   cm.sendOk("请让你的队长和我说话~");
				   cm.dispose();
				} else if (cm.判断团队每日a("进阶贝伦", 进阶挑战次数) == 0) {//召唤20次
					cm.sendOk("你好,系统限定每个账号每天只能挑战" + 进阶挑战次数 + "次!");
					cm.dispose();
				} else if(cm.haveItem(4110001,1)){//判断火焰
					cm.gainItem(4110001, -1);//扣去火焰   
					cm.重置目标地图(105200800); 
					cm.重置目标地图(105200810); 					
					cm.warpParty(105200800);
					cm.给团队每日a("进阶贝伦");
					// cm.spawnMobOnMap(8920100, 1, 40, 125, 105200310);
					cm.给当前地图时钟(10, true, true);
					cm.全服喇叭(6, "[系统公告]：" + cm.getPlayer().getName() + " 带领队伍开始挑战进阶贝伦，大家一起为他（她）鼓掌！");
					cm.dispose();

				}else{
					cm.sendOk("检测：你要有#v4110001#才能进入地图!");
					cm.dispose();
				}
			}else if (selection == 2) {
				cm.warpParty(910000000);//群体传送
				cm.dispose();
			
			}else if (selection == 1) {	
			
				if (cm.getParty() == null) { // 没有组队
					cm.sendOk("请组队后和我谈话。");
					cm.dispose();
				} else if (cm.getPlayerCount(105200400) > 1 || cm.getPlayerCount(105200410) > 1) {
					cm.sendOk("已经有人挑战贝伦了，你无法进入!");
					cm.dispose();
				} else if (!cm.isLeader()) { // Not Party Leader
				   cm.sendOk("请让你的队长和我说话~");
				   cm.dispose();
				} else if (cm.判断团队每日a("贝伦", 挑战次数) == 0) {//召唤20次
					cm.sendOk("你好,系统限定每个账号每天只能挑战" + 挑战次数 + "次!");
					cm.dispose();
				} else if(cm.haveItem(4110001,1)){//判断火焰
					cm.gainItem(4110001, -1);//扣去火焰   
					cm.重置目标地图(105200400); 
					cm.重置目标地图(105200410); 					
					cm.warpParty(105200400);
					cm.给团队每日a("贝伦");
					// cm.spawnMobOnMap(8920100, 1, 40, 125, 105200310);
					cm.给当前地图时钟(10, true, true);
					cm.全服喇叭(6, "[系统公告]：" + cm.getPlayer().getName() + " 带领队伍开始挑战贝伦，大家一起为他（她）鼓掌！");
					cm.dispose();

				}else{
					cm.sendOk("检测：你要有#v4110001#才能进入地图!");
					cm.dispose();
				}

			} else {
				if(cm.getPlayer().getMapId() == 105200410){
					cm.warp(105200000);
					cm.dispose();
				}
			}
		} 
    }
}


