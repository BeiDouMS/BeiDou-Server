
/* ==================
 脚本类型:  双倍卡领取NPC	    
 =====================
 */
var xx;//
var xxdj;//
var sj1;//成功率
var sjsx=Math.floor(Math.random()*7)-2;
var sjsx2=Math.floor(Math.random()*10)-2;
var xuqiushuliang;
var status = 0;
var 装备代码=1114000;
var 强化装备=Array(
1114000,
1114000
);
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
			cm.sendNext("\t           "+红枫叶+"   #e#d 血盟戒指升阶#k#n  #r  "+红枫叶+"#b#k#n\r\r\n  "+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n\r\n  "+蓝色箭头+红色箭头+" #d你可以使用#r点券#d给你的#b#z1114000##d升阶\r\n  "+蓝色箭头+红色箭头+" #d每次升级消耗#r1000x强化等级#d的点券\r\n  "+蓝色箭头+红色箭头+" #d每次升级提升#r2点#d全属性以及#r100HP/MP\r\n  "+蓝色箭头+红色箭头+" #d30阶后每次升级提升#r5点#d全属性以及#r500HP/MP\r\n  "+蓝色箭头+红色箭头+" #d请把血盟戒指放在装备栏第一个格!#k\r\n\r\n  "+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"");
				} else if (status == 1) {
			var cc = cm.getInventory(1).getItem(1);
			for(var inumber=0;inumber<强化装备.length;inumber++)
			{   
		        if(cm.getInventory(1).getItem(1) == null) {
                cm.sendOk("第一格没有装备.");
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
			 cm.sendYesNo("你要升星的装备为:\r\n\r\n#v"+cc.getItemId()+"#\r\n\r\n#r#e确定要开始升星吗?");
			} else{
			cm.sendOk("#b装备栏第一格没有东西或者不是血盟戒指#k");	
			cm.dispose();
			} 	
		} else if (status == 2) {
			var item = cm.getInventory(1).getItem(1).copy();
			var xx = cm.getInventory(1).getItem(1).getOwner();
			if(cm.getInventory(1).getItem(1)== null ){
		            cm.sendOk("请把血盟戒指放在装备栏第一格才能进行.");
				    cm.dispose();
			}
             else if (imtenuber<0 ) {
             cm.sendOk("第一格装备#v" + item.getItemId() + "#,不是血盟戒指!");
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
			}else if (xx == "50阶"){
				cm.sendOk("你的血盟戒指已经升至满阶50阶了，不能再升级了");
				cm.dispose();
			}else if(xx == ""){
				sj = Math.floor(Math.random()*99);//随机100%
				shibai = 0;
				xxnew = "1阶";
				点卷数量 = 1000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "1阶"){
				sj = Math.floor(Math.random()*95);//随机95%
				shibai = 0;
				xxnew = "2阶";
				xxdj = 1;
				点卷数量 = 2000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "2阶"){
				sj = Math.floor(Math.random()*90);//随机90%
				shibai = 0;
				xxnew = "3阶";
				xxdj = 2;
				点卷数量 = 3000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "3阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "4阶";
				xxdj = 3;
				点卷数量 = 4000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "4阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "5阶";
				xxdj = 4;
				点卷数量 = 5000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "5阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "6阶";
				xxdj = 5;
				点卷数量 = 6000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "6阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "7阶";
				xxdj = 6;
				点卷数量 = 7000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "7阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "8阶";
				xxdj = 7;
				点卷数量 = 8000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "8阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "9阶";
				xxdj = 8;
				点卷数量 = 9000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "9阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "10阶";
				xxdj = 9;
				点卷数量 = 10000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "10阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "11阶";
				xxdj = 10;
				点卷数量 = 11000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "11阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "12阶";
				xxdj = 11;
				点卷数量 = 12000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "12阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "13阶";
				xxdj = 12;
				点卷数量 = 12000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "13阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "14阶";
				xxdj = 13;
				点卷数量 = 13000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "14阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "15阶";
				xxdj = 14;
				点卷数量 = 14000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "15阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "16阶";
				xxdj = 15;
				点卷数量 = 15000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "16阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "17阶";
				xxdj = 16;
				点卷数量 = 16000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "17阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "18阶";
				xxdj = 17;
				点卷数量 = 17000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "18阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "19阶";
				xxdj = 18;
				点卷数量 = 18000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "19阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "20阶";
				xxdj = 19;
				点卷数量 = 19000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "20阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "21阶";
				xxdj = 20;
				点卷数量 = 20000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "21阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "22阶";
				xxdj = 21;
				点卷数量 = 21000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "22阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "23阶";
				xxdj = 22;
				点卷数量 = xxdj * 1000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "23阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "24阶";
				xxdj = 23;
				点卷数量 = xxdj * 1000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "24阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "25阶";
				xxdj = 24;
				点卷数量 = xxdj * 1000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "25阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "26阶";
				xxdj = 25;
				点卷数量 = xxdj * 1000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "26阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "27阶";
				xxdj = 26;
				点卷数量 = xxdj * 1000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "27阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "28阶";
				xxdj = 27;
				点卷数量 = xxdj * 1000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "28阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "29阶";
				xxdj = 28;
				点卷数量 = xxdj * 1000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "29阶"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "30阶";
				xxdj = 29;
				点卷数量 = xxdj * 1000;
				四维属性 = 2;
				血量 =100;
				魔量 =100;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "30阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "31阶";
				xxdj = 30;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "31阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "32阶";
				xxdj = 31;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "32阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "33阶";
				xxdj = 32;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "33阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "34阶";
				xxdj = 33;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "34阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "35阶";
				xxdj = 34;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "35阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "36阶";
				xxdj = 35;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "36阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "37阶";
				xxdj = 36;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "37阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "38阶";
				xxdj = 37;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "38阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "39阶";
				xxdj = 38;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "39阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "40阶";
				xxdj = 39;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "40阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "41阶";
				xxdj = 40;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "41阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "42阶";
				xxdj = 41;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b50%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "42阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "43阶";
				xxdj = 42;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b50%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "43阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "44阶";
				xxdj = 43;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b50%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "44阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "45阶";
				xxdj = 44;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b50%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "45阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "46阶";
				xxdj = 45;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b50%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "46阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "47阶";
				xxdj = 46;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b50%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "47阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "48阶";
				xxdj = 47;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b50%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "48阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "49阶";
				xxdj = 48;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b50%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "49阶"){
				sj = Math.floor(Math.random()*30);//随机88%
				shibai = 0;
				xxnew = "50阶";
				xxdj = 49;
				点卷数量 = xxdj * 1000;
				四维属性 = 5;
				血量 =500;
				魔量 =500;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前血盟戒指级别为为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升阶成功几率#b50%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+"\r\n"+"#d- HP：#r+"+血量+"\r\n#d- MP：#r+"+魔量+" \r\n\r\n#k#b升阶需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}

				else
				{
					cm.sendOk("你这件装备不能升星！");
					cm.dispose();
					return;
				}
		} else if (status == 3) {
		         
			
			if (cm.getPlayer().getCSPoints(1) < 点卷数量){//判断多少点卷
				cm.sendOk("点卷不足"+点卷数量+"！");
				cm.dispose();
				return;
				}  else if(sj <= 10){//随机成功
			cm.gainNX(-点卷数量);//扣除多少点卷
			cm.ShowWZEffect("Effect/BasicEff.img/SkillBook/Failure/0"); //失败
			cm.sendOk("升星失败！");
			cm.全服黄色喇叭(  " 【翅膀升星】" + " : " + "["+cm.getPlayer().getName()+"]的小天使翅膀在升级至"+xxnew+"时失败了！")
			cm.dispose();
			} else {//随机失败
			cm.gainNX(-点卷数量);//扣除多少点卷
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
			item.setHp(sx4+血量);
			item.setMp(sx5+魔量);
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
			cm.全服黄色喇叭(  " 【血盟戒指升级】" + " : " + "["+cm.getPlayer().getName()+"]的血盟戒指成功提升至"+xxnew+"阶！大家祝贺他(她)吧！！")
			cm.dispose();
			cm.openNpc(9390122, "血盟戒指");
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