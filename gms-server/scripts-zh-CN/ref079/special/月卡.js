var status = 0;
var 红星星 ="#fItem/Etc/0427/04270001/Icon8/5#";
var 黄星星 ="#fItem/Etc/0427/04270001/Icon9/0#";
var 月卡一 = Array(
Array (4010000,1),//金蛋
Array (4010000,10),//中介币
Array (4010000,1),//狩猎
Array (4010000,1),//花语
//Array (2046913,1),//正义卷
//Array (5211060,1),//三倍卡
Array (4010000,1),//星火卷
Array (4010000,1500),//大星
Array (4010000,40),//太阳
Array (4010000,2),//BOSS门票
Array (4010000,4)//放大晶
);

var 月卡二 = Array(
Array (4010000,2),//金蛋
Array (4010000,20),//中介币
Array (4010000,2),//狩猎
Array (4010000,2),//花语
Array (4010000,1),//正义卷
Array (4010000,3),//星火卷
Array (4010000,3000),//大星
Array (4010000,80),//太阳
Array (4010000,4),//BOSS门票
Array (4010000,8)//放大镜
);

var 月卡三 = Array(
Array (4010000,4),//金蛋
Array (4010000,30),//中介币
Array (4010000,4),//狩猎
Array (4010000,4),//花语
Array (4010000,1),//正义卷
Array (4010000,6),//星火卷
Array (4010000,5000),//大星
Array (4010000,120),//太阳
Array (4010000,10),//BOSS门票
Array (4010000,15),//放大镜
Array (4010000,1)
);


function start() {
	status = -1;
	action(1, 0, 0);
}

function action(mode, type, selection) {
	if (mode == -1) {
		cm.dispose();
	} else {
		if ((mode == 0 && status == 2) || (mode == 0 && status == 13)) {
			cm.dispose();
			return;
		}
		if (mode == 1)
			status++;
		else
			status--;
		if (status == 0) {
			var text = "";
			    text +="            "+红星星+" #b欢迎来到 #r月卡福利 #b功能 "+红星星+"\r\n\r\n";
				text += ""+黄星星+" #r月卡介绍:\r\n";
				text += "            "+黄星星+" #d#n当前拥有#v4031890#数量为: #r#c4031890# "+黄星星+"\r\n";
				text += "             #L0#"+黄星星+" #k购买月卡 [280元宝]#l\r\n\r\n";
                text += "#L1##k---------------月卡礼包(#r每日可领取#k)---------------#l\r\n\r\n";
			for (var a=0; a<月卡一.length; a++){
				text += "                #b#v"+月卡一[a][0]+"##z"+月卡一[a][0]+"# * #r"+月卡一[a][1]+"\r\n";
			}
				text += "\r\n#L2##k------------三张月卡礼包(#r每日可领取#k)-------------#l\r\n\r\n";
			for (var a=0; a<月卡二.length; a++){
				text += "                #b#v"+月卡二[a][0]+"##z"+月卡二[a][0]+"# * #r"+月卡二[a][1]+"\r\n";
			}
			    text += "\r\n#L3##k------------五张月卡礼包(#r每日可领取#k)-------------#l\r\n\r\n";
			for (var a=0; a<月卡三.length; a++){
				text += "                #b#v"+月卡三[a][0]+"##z"+月卡三[a][0]+"# * #r"+月卡三[a][1]+"\r\n";
			}
			cm.sendSimple(text);
		}else if (status == 1)
		{
			if (selection == 0)
			{
				if(cm.getmoneyb() >= 280)
				{
					cm.gainItem(4031890,1);
					cm.setmoneyb(-280);
					cm.playerMessage(1,"购买成功"); 
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1,"你的元宝不足"); 
					cm.dispose();
				}
			}
			else if (selection == 1){
				if (cm.getPlayer().getItemQuantity(4031890,false)<1){
					cm.sendOk("购买#z4031890##v4031890#,请认准 #r天真岛群主:3561845759~");
					cm.dispose();
					return;
				}else if (cm.getBossLog("月卡领取") > 0 ){
					cm.sendOk("哎呀呀,你今日领取月卡福利的次数已经用完了哦~");
					cm.dispose();
					return;
				}else if (cm.getInventory(1).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
                } else if (cm.getInventory(2).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
                } else if (cm.getInventory(3).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
                } else if (cm.getInventory(4).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
                } else if (cm.getInventory(5).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
			    }else{
					for (var a=0; a<月卡一.length; a++){
						cm.gainItem(月卡一[a][0],月卡一[a][1]);
					}
					var 道具代码 = 5211060;
					var ii = Packages.server.MapleItemInformationProvider.getInstance();
                    var toDrop = ii.randomizeStats(ii.getEquipById(道具代码)).copy();
	                var 时间 = 60000 * 60 * 5 ;
                    toDrop.setExpiration(java.lang.System.currentTimeMillis()+时间);
			        Packages.server.MapleInventoryManipulator.addFromDrop(cm.getC(), toDrop, false);
					cm.setBossLog("月卡领取");
					Packages.handling.world.World.Broadcast.broadcastMessage(Packages.tools.MaplePacketCreator.serverNotice(12, cm.getClient().getChannel(), "月卡功能" + " : " + "恭喜『" + cm.getChar().getName() + "』成功领取今日的1月卡福利哦~"));
					cm.sendOk("恭喜你,成功领取每日月卡福利哦~");
					cm.dispose();
					return;
				}
			}else if (selection == 2){
				if (cm.getPlayer().getItemQuantity(4031890,false)<3){
					cm.sendOk("购买#z4031890##v4031890#");
					cm.dispose();
					return;
				}else if (cm.getBossLog("三月卡领取") > 0){
					cm.sendOk("哎呀呀,你今日领取月卡福利的次数已经用完了哦~");
					cm.dispose();
					return;
				}else if (cm.getInventory(1).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
                } else if (cm.getInventory(2).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
                } else if (cm.getInventory(3).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
                } else if (cm.getInventory(4).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
                } else if (cm.getInventory(5).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
				 }else{
					for (var a=0; a<月卡二.length; a++){
						cm.gainItem(月卡二[a][0],月卡二[a][1]);
					}
					var 道具代码 = 5211060;
					var ii = Packages.server.MapleItemInformationProvider.getInstance();
                    var toDrop = ii.randomizeStats(ii.getEquipById(道具代码)).copy();
	                var 时间 = 60000 * 60 * 10 ;
                    toDrop.setExpiration(java.lang.System.currentTimeMillis()+时间);
			        Packages.server.MapleInventoryManipulator.addFromDrop(cm.getC(), toDrop, false);
					cm.setBossLog("三月卡领取");
					Packages.handling.world.World.Broadcast.broadcastMessage(Packages.tools.MaplePacketCreator.serverNotice(12, cm.getClient().getChannel(), "月卡功能" + " : " + "恭喜『" + cm.getChar().getName() + "』成功领取今日的3月卡福利哦~"));
					cm.sendOk("恭喜你,成功领取每日月卡福利哦~");
					cm.dispose();
					return;
				}
			}else if (selection == 3){
				if (cm.getPlayer().getItemQuantity(4031890,false)<5){
					cm.sendOk("购买#z4031890##v4031890#");
					cm.dispose();
					return;
				}else if (cm.getBossLog("五月卡领取") > 0){
					cm.sendOk("哎呀呀,你今日领取月卡福利的次数已经用完了哦~");
					cm.dispose();
					return;
				}else if (cm.getInventory(1).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
                } else if (cm.getInventory(2).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
                } else if (cm.getInventory(3).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
                } else if (cm.getInventory(4).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
                } else if (cm.getInventory(5).isFull(5) == true){
                    cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有 5 格以上的空间。");
                    cm.dispose();
				    return;
				 }else{
					for (var a=0; a<月卡三.length; a++){
						cm.gainItem(月卡三[a][0],月卡三[a][1]);
					}
					var 道具代码 = 5211060;
					var ii = Packages.server.MapleItemInformationProvider.getInstance();
                    var toDrop = ii.randomizeStats(ii.getEquipById(道具代码)).copy();
	                var 时间 = 60000 * 60 * 24 ;
                    toDrop.setExpiration(java.lang.System.currentTimeMillis()+时间);
			        Packages.server.MapleInventoryManipulator.addFromDrop(cm.getC(), toDrop, false);
					cm.setBossLog("五月卡领取");
					Packages.handling.world.World.Broadcast.broadcastMessage(Packages.tools.MaplePacketCreator.serverNotice(12, cm.getClient().getChannel(), "月卡功能" + " : " + "恭喜『" + cm.getChar().getName() + "』成功领取今日的5月卡福利哦~"));
					cm.sendOk("恭喜你,成功领取每日月卡福利哦~");
					cm.dispose();
					return;
				}
			}
			
		}
	}
}



function 累计充值积分(a){
var sql ="SELECT characterid,ljjf FROM paymoney";
var rs =cm.sql_Select(sql);	
var 数值 =0;
var 判定 =true;
for(var i=0;i<rs.size();i++){
	if(rs[i].get("characterid")==a){
	   	数值 =rs[i].get("ljjf");
		判定 =false;
	}
}

if(判定 ==true){
var sql1 ="INSERT INTO paymoney(id,characterid,syjf,ljjf,kydj) VALUE(?,?,?,?,?)";
cm.sql_Insert(sql1,null,a,0,0,0);	
}
return 数值;
}
function 增加累计积分(id,number){
var sql ="UPDATE paymoney SET ljjf = ? WHERE characterid = ?";
cm.sql_Update(sql,(累计充值积分(id)+number),id);	
}

function 剩余积分(a){
var sql ="SELECT characterid,syjf FROM paymoney";
var rs =cm.sql_Select(sql);	
var 数值 =0;
var 判定 =true;
for(var i=0;i<rs.size();i++){
	if(rs[i].get("characterid")==a){
	   	数值 =rs[i].get("syjf");
		判定 =false;
	}
}
if(判定 ==true){
var sql1 ="INSERT INTO paymoney(id,characterid,syjf,ljjf,kydj) VALUE(?,?,?,?,?)";
cm.sql_Insert(sql1,null,a,0,0,0);	
}
return 数值;
}

function 增加剩余积分(id,number){
var sql ="UPDATE paymoney SET syjf = ? WHERE characterid = ?";
cm.sql_Update(sql,(剩余积分(id)+number),id);	
}
