var FY0 = "┏━━━━━━━━━━━┓";
var FY1 = "┃       079MAX4       ┃";
var FY2 = "┃ 脚本仿制  　定制脚本 ┃";
var FY3 = "┃ 技术支持 　 游戏顾问 ┃";
var FY4 = "┃ ＷＺ添加　  地图制作 ┃";
var FY5 = "┃ 售登陆器    售下载器 ┃";
var FY6 = "┣━━━━━━━━━━━┫";
var FY7 = "┃唯一QQ: 782772124┃";
var FY8 = "┗━━━━━━━━━━━┛";
var FY9 = "怀旧岛单机交流群免费分享";
var xx;//
var xxdj;//
var sj1;//成功率
var sjsx=Math.floor(Math.random()*7)-2;
var sjsx2=Math.floor(Math.random()*10)-2;
var xuqiushuliang;
var status = 0;
var 副本币ID =4001752;
var 远古星之力ID = 4009168;
var 强化装备=Array(1005802,1052593,1082620,1072658,1005967,1053922,1082551,1072998,1006066,1053563,1082169,1073328,1004095,1052709,1082750,1072911,1004202,1052774,1082591,1072945,1005862,1053143,1082700,1073117);

var imtenuber=-1;

importPackage(java.util);
importPackage(Packages.client);
importPackage(Packages.server);
importPackage(Packages.tools);
importPackage(Packages.tools.packet);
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
			cm.sendNext("\t           "+红枫叶+"   #e#d 套装时装升阶#k#n  #r  "+红枫叶+"#b#k#n\r\r\n  "+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n\r\n   #d你可以使用以下的材料给你的#b套装#d进阶\r\n\r\n #d  升级消耗: \r\n   "+红色箭头+"#b 200000x进阶等级#d的点券\r\n   "+红色箭头+" #b5x进阶等级#d的#z4001752#\r\n   "+红色箭头+" #b5x进阶等级#d的#z4009168#\r\n\r\n #d  每次进阶提升#r10点全属性#b[最高9阶]\r\n   #d需要升阶的时装请放在装备栏第一个格!#k\r\n\r\n  "+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"");
				} else if (status == 1) {
			var cc = cm.getInventory(1).getItem(1);
			for(var inumber=0;inumber<强化装备.length;inumber++)
			{   
		        if(cm.getInventory(1).getItem(1) == null) {
                cm.sendOk("第一格没有装备啊.");
                cm.dispose();
                return;
                }
				if(cc.getItemId()==强化装备[inumber])
				{
					imtenuber=cc.getItemId();
					break;
				}
			}
			if((cm.getInventory(1).getItem(1)!= null )||imtenuber>0){
			 cm.sendYesNo("你要升阶的装备为:\r\n\r\n#v"+cc.getItemId()+"##z"+cc.getItemId()+"#\r\n\r\n#r#e确定要开始升阶吗?");
			} else{
			cm.sendOk("#b第一格子无东西或者第一格物品不是套装时装#k");	
			cm.dispose();
			} 	
		} else if (status == 2) {
			var item = cm.getInventory(1).getItem(1).copy();
			var xx = cm.getInventory(1).getItem(1).getOwner();
			if(cm.getInventory(1).getItem(1)== null ){
		            cm.sendOk("请把要升阶的时装放在第一格才能进行.");
				    cm.dispose();
			}
             else if (imtenuber<0 ) {
             cm.sendOk("第一格装备#v" + item.getItemId() + "#,不是有效的套装时装,请确认!");
			 cm.dispose();    
			 return;
            }
			else if(MapleItemInformationProvider.getInstance().getReqLevel(cm.getInventory(1).getItem(1).getItemId()) < 0) {
				cm.sendOk("你的装备等级没有超过0级");
				cm.dispose();
				return;
				} else if(cm.getInventory(1).getItem(1).getExpiration() != -1) {
				cm.sendOk("限时装备不能升星.");
				cm.dispose();
				return;
			}
			else if (xx == "激活套装9阶")
			{
				cm.sendOk("你的时装已达到满级");
				cm.dispose();
				return;
			}
			else if (xx == "待激活套装")
			{
				cm.sendOk("你的时装还没激活套装,请先激活套装才可以升阶");
				cm.dispose();
				return;
			}
			else if(xx == "激活套装0阶")
			{
				sj = Math.floor(Math.random()*99);//随机100%
				shibai = 0;
				xxnew = "激活套装1阶";
				点卷数量 = 200000;
				副本币数量=5;
				四维属性 = 10;
				攻魔 = 10;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前阶段等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b99%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n#k#b升阶需要副本币：#r"+副本币数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}
			else if(xx == "激活套装1阶")
			{
				sj = Math.floor(Math.random()*99);//随机100%
				shibai = 0;
				xxnew = "激活套装2阶";
				点卷数量 = 400000;
				副本币数量=15;
				四维属性 = 10;
				攻魔 = 10;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前阶段等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b99%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n#k#b升阶需要副本币：#r"+副本币数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}
			else if(xx == "激活套装2阶")
			{
				sj = Math.floor(Math.random()*99);//随机100%
				shibai = 0;
				xxnew = "激活套装3阶";
				点卷数量 = 600000;
				副本币数量=20;
				四维属性 = 10;
				攻魔 = 10;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前阶段等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b99%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n#k#b升阶需要副本币：#r"+副本币数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}
			else if(xx == "激活套装3阶")
			{
				sj = Math.floor(Math.random()*99);//随机100%
				shibai = 0;
				xxnew = "激活套装4阶";
				点卷数量 = 800000;
				副本币数量=25;
				四维属性 = 10;
				攻魔 = 10;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前阶段等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b99%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n#k#b升阶需要副本币：#r"+副本币数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}
			else if(xx == "激活套装4阶")
			{
				sj = Math.floor(Math.random()*99);//随机100%
				shibai = 0;
				xxnew = "激活套装5阶";
				点卷数量 = 1000000;
				副本币数量=30;
				四维属性 = 10;
				攻魔 = 10;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前阶段等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b99%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n#k#b升阶需要副本币：#r"+副本币数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}
			else if(xx == "激活套装5阶")
			{
				sj = Math.floor(Math.random()*99);//随机100%
				shibai = 0;
				xxnew = "激活套装6阶";
				点卷数量 = 1200000;
				副本币数量=35;
				四维属性 = 10;
				攻魔 = 10;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前阶段等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b99%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n#k#b升阶需要副本币：#r"+副本币数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}
			else if(xx == "激活套装6阶")
			{
				sj = Math.floor(Math.random()*99);//随机100%
				shibai = 0;
				xxnew = "激活套装7阶";
				点卷数量 = 1400000;
				副本币数量=40;
				四维属性 = 10;
				攻魔 = 10;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前阶段等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b99%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n#k#b升阶需要副本币：#r"+副本币数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}
			else if(xx == "激活套装7阶")
			{
				sj = Math.floor(Math.random()*99);//随机100%
				shibai = 0;
				xxnew = "激活套装8阶";
				点卷数量 = 1600000;
				副本币数量=45;
				四维属性 = 10;
				攻魔 = 10;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前阶段等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b99%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n#k#b升阶需要副本币：#r"+副本币数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}
			else if(xx == "激活套装8阶")
			{
				sj = Math.floor(Math.random()*99);//随机100%
				shibai = 0;
				xxnew = "激活套装9阶";
				点卷数量 = 1800000;
				副本币数量=50;
				四维属性 = 10;
				攻魔 = 10;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前阶段等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b99%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n#k#b升阶需要副本币：#r"+副本币数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}
			else
			{
				cm.sendOk("你这件装备不能升阶！");
				cm.dispose();
				return;
			}
		} else if (status == 3) {
		         
			
			if (cm.getPlayer().getCSPoints(1) < 点卷数量)
			{//判断点卷
				cm.sendOk("点卷不足,需要"+点卷数量+"点券！而你只有"+cm.getPlayer().getCSPoints(1)+"点券");
				cm.dispose();
				return;
			}
			else if(!cm.haveItem(副本币ID,副本币数量))
			{//判断副本币
				cm.sendOk("副本币数量不足！需要"+副本币数量+"个,而你只有#c"+副本币ID+"#个");
				cm.dispose();
				return;
			}
			else if(!cm.haveItem(远古星之力ID,远古星之力数量))
			{//判断远古星之力
				cm.sendOk("副本币数量不足！需要"+远古星之力数量+"个,而你只有#c"+远古星之力ID+"#个");
				cm.dispose();
				return;
			}
			else if(sj <= 10)
			{//随机成功
				cm.gainNX(-点卷数量);//扣除多少点卷
				cm.gainItem(副本币ID,-副本币数量);
				cm.gainItem(远古星之力ID,-远古星之力数量);
				cm.ShowWZEffect("Effect/BasicEff.img/SkillBook/Failure/0"); //失败
				cm.sendOk("升星失败！");
				cm.全服黄色喇叭(  " 【时装进阶】" + " : " + "["+cm.getPlayer().getName()+"]的时装在进阶至"+xxnew+"时竟然失败了！")
				cm.dispose();
			} 
			else 
			{//随机失败
			cm.gainNX(-点卷数量);//扣除多少点卷
			cm.gainItem(副本币ID,-副本币数量);
			cm.gainItem(远古星之力ID,-远古星之力数量);
			var statup = new java.util.ArrayList();
			var itemId1 = cm.getInventory(1).getItem(1).getItemId();
			var item = cm.getInventory(1).getItem(1).copy();
			var ii = Packages.server.MapleItemInformationProvider.getInstance();
			var type =  Packages.constants.GameConstants.getInventoryType(itemId1);
			var sx0 = item.getStr();//获取装备当前力量0
			var sx1 = item.getDex();//获取装备当前敏捷1
			var sx2 = item.getInt();//获取装备当前智力2
			var sx3 = item.getLuk();//获取装备当前运气3
			var sx4 = item.getHp();//获取装备当前HP4
			var sx5 = item.getMp();//获取装备当前MP5
			var sx6 = item.getWatk();//获取装备当前物攻6
			var sx7 = item.getMatk();//获取装备当前魔攻7
			var sx8 = item.getWdef();//获取装备当前物防8
			var sx9 = item.getMdef();//获取装备当前魔防9
			var sx10= item.getAcc();//获取装备当前命中10
			var sx11= item.getAvoid();//获取装备当前回避11
			var sx12= item.getHands();//获取装备当前手技12
			var sx13= item.getSpeed();//获取装备当前移动速度13
			var sx14= item.getJump();//获取装备当前跳跃力14
			item.setFlag(1);//上锁
			item.setStr(sx0+四维属性);
			item.setDex(sx1+四维属性);
			item.setInt(sx2+四维属性);
			item.setLuk(sx3+四维属性);
			item.setHp(sx4+四维属性);
			item.setMp(sx5+四维属性);
			item.setWatk(sx6+攻魔);
			item.setMatk(sx7+攻魔);
			item.setWdef(sx8);
			item.setMdef(sx9);
			item.setAcc(sx10);
			item.setAvoid(sx11);
			item.setHands(sx12);
			item.setSpeed(sx13);
			item.setJump(sx14);
			item.setOwner(xxnew);
			cm.dispose();
			MapleInventoryManipulator.removeFromSlot(cm.getC(),type,1,1, false);
			MapleInventoryManipulator.addFromDrop(cm.getC(), item,false);
			cm.ShowWZEffect("Effect/BasicEff.img/SkillBook/Success/0"); //成功
			cm.全服黄色喇叭(  " 【时装升阶】" + " : " + "["+cm.getPlayer().getName()+"]的时装升级至"+xxnew+"！大家祝贺他(她)吧！！")
			cm.dispose();
			cm.openNpc(9031000, "时装_套装时装升阶");
				}
			}
	}}
var 红枫叶 ="#fMap/MapHelper/weather/maple/1#";
var 中条猫 ="#fUI/ChatBalloon/37/n#";
var 小黄星 = "#fItem/Etc/0427/04270001/Icon9/0#";
var 彩虹 ="#fEffect/ItemEff/1071085/effect/walk1/2#";
var 中条猫 ="#fUI/ChatBalloon/37/n#";
var 猫右 =  "#fUI/ChatBalloon/37/ne#";
var 猫左 =  "#fUI/ChatBalloon/37/nw#";
var 右 =    "#fUI/ChatBalloon/37/e#";
var 左 =    "#fUI/ChatBalloon/37/w#";
var 下条猫 ="#fUI/ChatBalloon/37/s#";
var 猫下右 ="#fUI/ChatBalloon/37/se#";
var 猫下左 ="#fUI/ChatBalloon/37/sw#";
var 蓝色角点 = "#fUI/UIWindow.img/PvP/Scroll/enabled/next2#";
var 蓝色箭头 = "#fUI/UIWindow/Quest/icon2/7#";
var 红色箭头 = "#fUI/UIWindow/Quest/icon6/7#";
var 圆形 = "#fUI/UIWindow/Quest/icon3/6#";
var 美化ne = "#fUI/UIWindow/Quest/icon6/7#";