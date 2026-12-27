var FY0 = "┏━━━━━━━━━━━┓";
var FY1 = "┃       - 枫叶 -       ┃";
var FY2 = "┃ 脚本仿制  　定制脚本 ┃";
var FY3 = "┃ 技术支持 　 游戏顾问 ┃";
var FY4 = "┃ ＷＺ添加　  地图制作 ┃";
var FY5 = "┣━━━━━━━━━━━┫";
var FY6 = "┃ 唯一QQ:1848350048    ┃";
var FY7 = "┗━━━━━━━━━━━┛";

var MapleInventoryManipulator = Java.type('server.MapleInventoryManipulator');
var MapleItemInformationProvider = Java.type('server.MapleItemInformationProvider');
var DatabaseConnection = Java.type('database.DatabaseConnection');

var status = 0;
var ringnum = 0;
var id = 0;
var itemIndex;
var itemList = Array(//Array(id,Num)
Array(4000023,100),Array(4001126,100),Array(4000017,100),
Array(4000001,100),Array(4000024,100),Array(4000039,100),
Array(4000003,100),Array(4000018,100),Array(4000005,100),
Array(4000033,100),Array(4000032,100),Array(4000021,100),
Array(4000034,100),Array(4000037,100),Array(4000035,100),
Array(4000036,100),Array(4000004,100),Array(4000026,100),
Array(4000029,100),Array(4000041,100),Array(4000013,100),
Array(4000007,100),Array(4000043,100),Array(4000073,100),
Array(4000015,100),Array(4000008,100),Array(4000006,100),
Array(4000154,100),Array(4000161,100),Array(4000163,100),
Array(4000170,100),Array(4000108,100),Array(4000127,100),
Array(4000191,100),Array(4000166,100),Array(4000045,100),
Array(4000088,100),Array(4000107,100),Array(4000115,100),
Array(4000030,100),Array(4000042,100),Array(4000059,100)

);
var myDate = new Date();
var year = myDate.getFullYear();
var month = myDate.getMonth() + 1;
var days = myDate.getDate();
var giftList = Array(//Array(id,Num)
	Array(2022468,3)//
);
var finalGiftList = Array(//Array(id,Num)
	Array(2022468,5)//
);
//重置需要物品
var items = [4000089, 1];//重置任务需要的物品和数量
var 奖励次数 = 1;//随机奖励几次

//随机物品ID    随机几率0-100    奖励数量    注意：装备数量只能填1
var 奖励随机=[
[2430026, 1, 1,],
[3010105, 10, 1,],
[3010106, 10, 1,],
[3010107, 10, 1,],
[3010108, 10, 1,],
[3010109, 10, 1,],
[3010110, 10, 1,],
[3010111, 10, 1,],
[3010112, 10, 1,],
[3010113, 10, 1,],
[3010114, 10, 1,],
[3010115, 10, 1,],
[3010116, 10, 1,],
[3010117, 10, 1,],
[3010118, 10, 1,],
[3010119, 10, 1,],
[3010120, 10, 1,],
[4000435, 30, 10,],
[4000081, 30, 20,],
[4021009, 10, 10,],
[4032278, 10, 3,],
[1702374, 10, 1,],
[2101120, 50, 1,] 


];
var 小黄星 = "#fItem/Etc/0427/04270001/Icon9/0#";
function start() {
    status = -1;
    action(1, 0, 0);
}
function action(mode, type, selection) {
    if (mode == -1) {
        cm.dispose();
    } else {
        if (mode == 1)
            status++;
        else
            status--;
        if (status == 0) {
        	id = cm.getPlayer().getId();
        	ringnum = cm.getBossLog("paoshang");
			
        	var strlen = "#d\r\n#e#r我需要的东西你已经准备好了吗？\r\n";
        	if(ringnum == 0)
            	strlen += "#r玩法详情： #b每次您都会接收到一个任务，您需要将我需要的材料拿来，满足我的条件后，我会给你一个巨大的奖品哦，每天我都会提供给你20次任务，做完就能领取巨额大奖！";
            else if (ringnum <= 20){
				strlen +=    "#e#b#L1#"+小黄星+"提交本次任务#l\t\t#L2#"+小黄星+"重置本次任务#l\r\n\r\n\r\n\r\n";
            	strlen += "#d固定奖励：#v4000089# #v4000081# #v4000403# #v2022336# #v4032278#\r\n";
				strlen += "#d每#r5/10/15/20#k环为#b双倍奖励#k，有几率获得#b#r#z2430026##k\r\n#k";
            	
            }else{
				strlen = "真厉害！您已经完成了今天的每日任务！\r\n#r接下来你可以去做无限环跑,或是其它的日常及副本任务";
				cm.sendOk(strlen);
				cm.dispose();
				return;
			}
            cm.sendNext(strlen);
        }else if(status == 1){
			if (selection == 2) {
				if (cm.haveItem(items[0], items[1])) {
					var ran = Math.floor(Math.random() * itemList.length);
					var itmeid = itemList[ran][0];
					var itemnum = itemList[ran][1];
					changeOneTimeLog(ran,cm.getPlayer().getId());
					var strlen1 = "您当前跑环环数为： "+(ringnum)+"\r\n\r\n";
					strlen1 += "您已经成功的领取了本次跑环！";
					strlen1 += " 这次您需要帮我搜集"+itemnum +"个#v"+itmeid+"#\r\n期待您的好消息";
					cm.sendOk(strlen1);
					cm.gainItem(items[0], -items[1])
				} else {
					cm.sendOk("#r重置本环需要#b"+items[1]+"个#v"+items[0]+"##z"+items[0]+"#");
				}
				cm.dispose();
				return;
			}
			if(cm.getInventory(4).isFull()){
    		cm.sendOk("#b请保证其他栏位至少有2个空格,否则无法继续.");
    		cm.dispose();
    		return;
			}
			if (cm.getInventory(2).isFull()){
            cm.sendOk("#b请保证消耗栏位至少有2个空格,否则无法继续.");
            cm.dispose();
            return;
			}
        	itemIndex = getOneTimeLog(id);
        	if(ringnum > 0 && ringnum < 20){//大于第一轮和小于20轮   走这里
        		if(cm.haveItem(itemList[itemIndex][0],itemList[itemIndex][1])){
        			cm.gainItem(itemList[itemIndex][0],-itemList[itemIndex][1]);
        			cm.sendNext("恭喜您提交了材料，点下一页完成本次任务并领取奖励！");
        		}else{
        		    cm.sendOk("第"+ringnum+"环，对不起，您还没有拿来我需要的材料，加油哦！\r\n\r\n这次您需要帮我搜集"+itemList[itemIndex][1]+"个#v"+itemList[itemIndex][0]+"#\r\n期待您的好消息");
					cm.dispose();
					return;
        		}
        	}else if(ringnum == 20){//第二十关  走这里  最终奖励
        		if(cm.haveItem(itemList[itemIndex][0],itemList[itemIndex][1])){
        			cm.gainItem(itemList[itemIndex][0],-itemList[itemIndex][1]);
        			
					for (var i = 0; i < 1; i++) {
			var item;
			var ran = Math.floor(Math.random() * 100);
			var ran1 = null;
			ran1 = finalGift(奖励随机);
			cm.gainItem(ran1[0], ran1[2]);
						cm.gainItem(4000089, 2);
						cm.gainItem(4000081, 20);
						cm.gainItem(4000403, 20);
						cm.gainItem(2022336, 4);
						cm.gainItem(4032278, 2);
		}
					cm.setBossLog("paoshang");
        			cm.sendNext("恭喜您完成了这次任务，请继续下一个任务！");
        		}else{
        			cm.sendOk(""+ringnum+"对不起，您还没有拿来我需要的材料，加油哦！\r\n\r\n这次您需要帮我搜集"+itemList[itemIndex][1]+"个#v"+itemList[itemIndex][0]+"#\r\n期待您的好消息");
					cm.dispose();
					return;
        		}
        	}else{
        		var ran = Math.floor(Math.random() * itemList.length);
        		var itmeid = itemList[ran][0];
        		var itemnum = itemList[ran][1];
        		if(itemIndex == -1){
        			setOneTimeLog(ran,id);
        		}else{
        			changeOneTimeLog(ran,id);
        		}
        		var strlen1 = "您当前每日任务环数为： "+(ringnum+1)+"\r\n\r\n";
				strlen1 += "您已经成功的领取了本次任务！";
	        	strlen1 += " 这次您需要帮我搜集"+itemnum +"个#v"+itmeid+"#\r\n期待您的好消息";
        		cm.setBossLog("paoshang");
        		cm.sendOk(strlen1);
        		cm.dispose();
        	}
        }
		else if(status == 2)
		{
        	if(ringnum < 20)
			{
				if((ringnum != 0))
				{//每环都有奖励，大于4环起，给奖励ringnum == 4
        		for (var i = 0; i < 奖励次数; i++) {
				var item;
				var ran = Math.floor(Math.random() * 100);
				var ran1 = null;
				ran1 = finalGift(奖励随机);
				cm.gainItem(ran1[0], ran1[2]);
						cm.gainItem(4000089, 1);
						cm.gainItem(4000081, 10);
						cm.gainItem(4000403, 10);
						cm.gainItem(2022336, 2);
						cm.gainItem(4032278, 1);
				if(ringnum == 5 || ringnum == 10 || ringnum == 15 || ringnum == 20)
				{
						cm.gainItem(4000089, 1);
						cm.gainItem(4000081, 10);
						cm.gainItem(4000403, 10);
						cm.gainItem(2022336, 2);
						cm.gainItem(4032278, 1);
				}
			}

				}

	        	var ran = Math.floor(Math.random() * itemList.length);
	        	var itemid = itemList[ran][0];
	        	var itemnum = itemList[ran][1];
	        	if(itemIndex == -1){
	        		setOneTimeLog(ran,id);
	        	}else{
	        		changeOneTimeLog(ran,id);
	        	}
	        	var strlen = "您当每日任务环数为： "+ (ringnum+1) +"\r\n\r\n";
	        	strlen += " 这次您需要帮我搜集"+itemnum +"个#v"+itemid +"#\r\n期待您的好消息";;
	        	cm.setBossLog("paoshang");
	        	cm.sendOk(strlen);
	        	cm.dispose();
	        }else{
	        	cm.sendOk("您已经完成了每日任务！");
	        	cm.dispose();
	        }
	    }
    }          
}
function getBossLog(boss,id) {
        var con = DatabaseConnection.getConnection();
        var count = 0;
        var ps;
        //ps = con.prepareStatement("SELECT COUNT(*) FROM bosslog WHERE characterid = ? AND bossid = ? AND lastattempt >= subtime(CURRENT_TIMESTAMP, '23:0:0.0')");
		var day = ""+year+"-"+month+"-"+days+"";
		ps = con.prepareStatement("SELECT COUNT(*) FROM bosslog WHERE characterid = ? AND bossid = ?");// AND lastattempt >= ?
        ps.setInt(1, id);
        ps.setString(2, boss);
		//ps.setString(3,day);
        var rs = ps.executeQuery();
        if (rs.next()) {
            count = rs.getInt(1);
        } else {
            count = -1;
        }
        rs.close();
        ps.close();
        return count;
}

function setOneTimeLog(bossid,id) {
    var con1 = DatabaseConnection.getConnection();
    var ps = con1.prepareStatement("insert into onetimelog (characterid, log) values (?,?)");
    ps.setInt(1, id);
    ps.setString(2, "跑环任务_" + bossid);
    ps.executeUpdate();
    ps.close();
}
function changeOneTimeLog(bossid,id) {
    var con1 = DatabaseConnection.getConnection();
    var ps = con1.prepareStatement("update onetimelog set log = ? where characterid = ? and log like '%跑环任务%'");
    ps.setString(1, "跑环任务_" + bossid);
    ps.setInt(2, id);
    ps.executeUpdate();
    ps.close();
}

function getOneTimeLog(id) {
        var con = DatabaseConnection.getConnection();
        var count = 0;
        var ps;
        ps = con.prepareStatement("SELECT log FROM onetimelog WHERE characterid = ? and log like '%跑环任务%'");
        ps.setInt(1, id);
        var rs = ps.executeQuery();
        if (rs.next()) {
            count = rs.getString("log").replace("跑环任务_", "");
        } else {
            count = -1;
        }
        rs.close();
        ps.close();
        return count;
}
function finalGift(lists) {
	var maxChance = 0;
	for (var i in lists) {
		if (lists[i][1] > maxChance) {
			maxChance = lists[i][1];
		}
	}
	var chance = Math.floor(Math.random() * maxChance);
	var finalitem = Array();
	for (var i = 0; i < lists.length; i++) {
		if (lists[i][1] >= chance) {
			finalitem.push(lists[i]);
		}
	}
	var ran1 = Math.floor(Math.random() * finalitem.length);
	return finalitem[ran1];
}
