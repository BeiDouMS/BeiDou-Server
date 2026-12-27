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
var 装备代码=1102644;
var 强化装备=Array(
1102644,
1102644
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
			cm.sendNext("\t           "+红枫叶+"   #e#d 翅膀强化中心#k#n  #r  "+红枫叶+"#b#k#n\r\r\n  "+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n\r\n  "+小黄星+" #d你可以使用#r点券#d给你的#b#z1102005##d升星\r\n"+小黄星+" #d  每次升级消耗#r10000x强化等级#d的点券\r\n"+小黄星+" #d  每次升级提升#r1x强化等级#d的全属性\r\n  "+小黄星+" 需要升星的时装请放在装备栏第一个格!#k\r\n\r\n  "+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"");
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
			cm.sendOk("#b第一格子无东西或者第一格物品不是小天使翅膀#k");	
			cm.dispose();
			} 	
		} else if (status == 2) {
			var item = cm.getInventory(1).getItem(1).copy();
			var xx = cm.getInventory(1).getItem(1).getOwner();
			if(cm.getInventory(1).getItem(1)== null ){
		            cm.sendOk("请把要升星的装备放在第一格才能进行.");
				    cm.dispose();
			}
             else if (imtenuber<0 ) {
             cm.sendOk("第一格装备#v" + item.getItemId() + "#,不是小天使翅膀!");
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
			}else if (xx == "满星待觉醒"){
				cm.sendOk("亲，恭喜您已经升到最高星级#r#e满星待觉醒\r\n#k我已经没有能力再为它提升了哦！\r\n你需要在#b终极地图#b[黎曼]#k进行#r觉醒！");
				cm.dispose();
			}else if(xx == ""){
				sj = Math.floor(Math.random()*99);//随机100%
				shibai = 0;
				xxnew = "☆";
				点卷数量 = 10000;
				四维属性 = 1;
				攻魔 = 1;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b99%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "☆"){
				sj = Math.floor(Math.random()*95);//随机95%
				shibai = 0;
				xxnew = "☆☆";
				xxdj = 1;
				点卷数量 = 20000;
				四维属性 = 2;
				攻魔 = 2;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b95%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "☆☆"){
				sj = Math.floor(Math.random()*90);//随机90%
				shibai = 0;
				xxnew = "☆☆☆";
				xxdj = 2;
				点卷数量 = 30000;
				四维属性 = 3;
				攻魔 = 3;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b90%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "☆☆☆"){
				sj = Math.floor(Math.random()*88);//随机88%
				shibai = 0;
				xxnew = "☆☆☆☆";
				xxdj = 3;
				点卷数量 = 40000;
				四维属性 = 4;
				攻魔 = 4;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b88%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "☆☆☆☆"){
				sj = Math.floor(Math.random()*85);//随机85%
				shibai = 0;
				xxnew = "☆☆☆☆☆";
				xxdj = 4;
				点卷数量 = 50000;
				四维属性 = 5;
				攻魔 = 5;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b85%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
			}else if (xx == "☆☆☆☆☆"){
				sj = Math.floor(Math.random()*82);//82%
				shibai = 0;
				xxnew = "★☆☆☆☆";
				xxdj = 5;
				点卷数量 = 60000;
				四维属性 = 6;
				攻魔 = 6;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b83%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}else if (xx == "★☆☆☆☆"){
				sj = Math.floor(Math.random()*80);
				shibai = 0;
				xxnew = "★★☆☆☆";
				xxdj = 6;
				点卷数量 = 70000;
				四维属性 = 7;
				攻魔 = 7;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b80%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}else if (xx == "★★☆☆☆"){
				sj = Math.floor(Math.random()*77);
				shibai = 0;
				xxnew = "★★★☆☆";
				xxdj = 7;
				点卷数量 = 80000;
				四维属性 = 8;
				攻魔 = 8;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b77%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}else if (xx == "★★★☆☆"){
				sj = Math.floor(Math.random()*74);
				shibai = 0;
				xxnew = "★★★★☆";
				xxdj = 8;
				点卷数量 = 90000;
				四维属性 = 9;
				攻魔 = 9;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b74%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}else if (xx == "★★★★☆"){
				sj = Math.floor(Math.random()*71);
				shibai = 0;
				xxnew = "★★★★★";
				xxdj = 9;
				点卷数量 = 100000;
				四维属性 = 10;
				攻魔 = 10;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b71%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}
				else if (xx == "★★★★☆"){
				sj = Math.floor(Math.random()*65);
				shibai = 0;
				xxnew = "★★★★★";
				xxdj = 10;
				点卷数量 = 110000;
				四维属性 = 11;
				攻魔 = 11;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b65%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}
				else if (xx == "★★★★★"){
				sj = Math.floor(Math.random()*60);
				shibai = 0;
				xxnew = "◇★★★★";
				xxdj = 11;
				点卷数量 = 120000;
				四维属性 = 12;
				攻魔 = 12;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b60%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}
				else if (xx == "◇★★★★"){
				sj = Math.floor(Math.random()*55);
				shibai = 0;
				xxnew = "◇◇★★★";
				xxdj = 12;
				点卷数量 = 130000;
				四维属性 = 13;
				攻魔 = 13;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b55%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}
				else if (xx == "◇◇★★★"){
				sj = Math.floor(Math.random()*50);
				shibai = 0;
				xxnew = "◇◇◇★★";
				xxdj = 13;
				点卷数量 = 140000;
				四维属性 = 14;
				攻魔 = 14;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b50%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}
				else if (xx == "◇◇◇★★"){
				sj = Math.floor(Math.random()*45);
				shibai = 0;
				xxnew = "◇◇◇◇★";
				xxdj = 14;
				点卷数量 = 150000;
				四维属性 = 15;
				攻魔 = 15;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b45%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}
				else if (xx == "◇◇◇◇★"){
				sj = Math.floor(Math.random()*40);
				shibai = 0;
				xxnew = "◇◇◇◇◇";
				xxdj = 15;
				点卷数量 = 160000;
				四维属性 = 16;
				攻魔 = 16;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b40%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}
				else if (xx == "◇◇◇◇◇"){
				sj = Math.floor(Math.random()*35);
				shibai = 0;
				xxnew = "◆◇◇◇◇";
				xxdj = 16;
				点卷数量 = 170000;
				四维属性 = 17;
				攻魔 = 17;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b35%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}
				else if (xx == "◆◇◇◇◇"){
				sj = Math.floor(Math.random()*30);
				shibai = 0;
				xxnew = "◆◆◇◇◇";
				xxdj = 17;
				点卷数量 = 180000;
				四维属性 = 18;
				攻魔 = 18;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b30%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}
				else if (xx == "◆◆◇◇◇"){
				sj = Math.floor(Math.random()*25);
				shibai = 0;
				xxnew = "◆◆◆◇◇";
				xxdj = 18;
				点卷数量 = 190000;
				四维属性 = 19;
				攻魔 = 19;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b25%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}
				else if (xx == "◆◆◆◇◇"){
				sj = Math.floor(Math.random()*25);
				shibai = 0;
				xxnew = "◆◆◆◆◇";
				xxdj = 19;
				点卷数量 = 200000;
				四维属性 = 20;
				攻魔 = 20;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b25%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}
				else if (xx == "◆◆◆◆◇"){
				sj = Math.floor(Math.random()*20);
				shibai = 0;
				xxnew = "◆◆◆◆◆";
				xxdj = 20;
				点卷数量 = 210000;
				四维属性 = 21;
				攻魔 = 21;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b20%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
				}
				else if (xx == "◆◆◆◆◆"){
				sj = Math.floor(Math.random()*20);
				shibai = 0;
				xxnew = "满星待觉醒";
				xxdj = 21;
				点卷数量 = 220000;
				四维属性 = 22;
				攻魔 = 22;
				cm.sendNext("您选择的装备是：#v"+cm.getInventory(1).getItem(1).getItemId()+"##t"+cm.getInventory(1).getItem(1).getItemId()+"#\r\n\r\n"+蓝色箭头+" #d当前星之力等级为：#r"+xx+"#k\r\n"+蓝色箭头+" #d升星成功几率#b20%\r\n\r\n#d成功后增加属性：\r\n#d- 全属性：#r+"+四维属性+"\r\n#d- 攻击力：#r+"+攻魔+" \r\n\r\n#k#b升星需要点卷：#r"+点卷数量+"\r\n\r\n#r                                    点击下一步进行升星");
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
			item.setHp(sx4);
			item.setMp(sx5);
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
			cm.全服黄色喇叭(  " 【翅膀升星】" + " : " + "["+cm.getPlayer().getName()+"]的小天使翅膀成功提升星之力至"+xxnew+"！大家祝贺他(她)吧！！")
			cm.全服黄色喇叭(  " 【翅膀升星】" + " : " + "["+cm.getPlayer().getName()+"]的小天使翅膀成功提升星之力至"+xxnew+"！大家祝贺他(她)吧！！")
			cm.全服黄色喇叭(  " 【翅膀升星】" + " : " + "["+cm.getPlayer().getName()+"]的小天使翅膀成功提升星之力至"+xxnew+"！大家祝贺他(她)吧！！")
			cm.dispose();
			cm.openNpc(9390122, "点券升级翅膀");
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