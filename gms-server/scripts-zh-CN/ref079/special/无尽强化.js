importPackage(java.util);
importPackage(Packages.client);
importPackage(Packages.server);
importPackage(Packages.tools);
importPackage(Packages.tools.packet);
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var 彩虹 ="#fEffect/ItemEff/1071085/effect/walk1/2#";
var 皇冠白 ="#fUI/GuildMark/Mark/Etc/00009004/16#";
var 概率 = Math.floor(Math.random()*100);
var 中条猫 ="#fUI/ChatBalloon/37/n#";
var 强化次数 = 311;//每日强化次数限制
var 物品 = 4032398;//炼器所需物品
var 物品数量 = 1;//炼器需要的物品数量
var 力量 = Math.floor(Math.random()*3);
var 敏捷 = Math.floor(Math.random()*3);
var 运气 = Math.floor(Math.random()*3);
var 智力 = Math.floor(Math.random()*3);
var 攻击 = Math.floor(Math.random()*3);
var 魔攻 = Math.floor(Math.random()*3);
var 魔防 = Math.floor(Math.random()*3);
var 命中 = Math.floor(Math.random()*3);
var 回避 = Math.floor(Math.random()*3);
var 跳跃 = Math.floor(Math.random()*3);
var 移速 = Math.floor(Math.random()*3);
var 红 = Math.floor(Math.random()*10);
var 蓝 = Math.floor(Math.random()*10);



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
			var textx ="   \t\t"+彩虹+"  #e#d 无限制强化 #k#n  #r  "+彩虹+"#b#k#n\r\r\n";
			textx+="\n\r "
			textx+= ""+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n";			 	
			textx+="\n\r "
			textx+=" #d            你可以强化任何装备,包括点装\r"	
		    textx+=" #d               #r每天#d可以强化#r3次#d,没有上限\r"	
		    textx+=" #d                #r每次强化有20%的几率失败\r"
			textx+=" #d           将需要强化的装备放在装备栏第一格\r"
			textx+="\n\r "
			textx+= ""+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n";			 	
			cm.sendNext(textx);
			//cm.sendNext("欢迎来到#r"+cm.getChannelServer().getServerName()+"装备升阶强化系统!\r\n\r\n#k#d#r60%#k的概率强化一次饰品，全属性+4，攻击力+4，魔法力+4,随机1-4 ");
		} 
		else if (status == 1) 
		{   
		   if(cm.getPlayer().getBossLog("正向混沌") >= 强化次数){//判断bosslog记录
		    cm.sendOk("#e每天只能强化#r"+强化次数+"次#k哦!");		
			cm.dispose();
		} 
/* 		else if (cm.getInventory(1).getItem(1).getUpgradeSlots() <= 0)
		{
				cm.sendOk("您选择的装备剩余强化次数不足！");
				cm.dispose();
	    }  */
		else if(cm.getInventory(1).getItem(1).getExpiration() != -1) 
		{
		    cm.sendOk("限时装备不能进行强化.");
			cm.dispose();
        } 
/* 		else if (cm.getInventory(1).getItem(1).getUniqueId() > 0) 
		{
            cm.sendOk("现金装备无法进行强化。");
            cm.dispose();
		}  */
		else
		{
           var statup = new java.util.ArrayList();
           var itemId1 = cm.getInventory(1).getItem(1).getItemId();
           var citem = cm.getInventory(1).getItem(1).copy();
           var cii = MapleItemInformationProvider.getInstance();
           var stype =  cii.getInventoryType(itemId1);


			var textx ="   \t\t"+彩虹+"  #e#d 无限制强化 #k#n  #r  "+彩虹+"#b#k#n\r\r\n";
			textx+=" #d               今天还可以强化#b["+cm.getPlayer().getBossLog("正向混沌")+"/3]#d次#l\n\r"
			textx+=" \n\r"	
			textx+=" #k    ----------------------------------------------\n\r"	
			textx+=" #d         当前装备 #v"+cm.getInventory(1).getItem(1).getItemId()+""
			textx+=" #         消耗"+物品数量+"个#v"+物品+"##l\n\r"
			textx+="#         每次强化可获得#r10-20#d点的随机全属性#l\n\r\n\r"
			textx+=" #k    ----------------------------------------------\n\r"	
			textx+=" #r                                      "+正方箭头+" 是否强化？\n\r\n\r"
			cm.sendYesNo(textx);
			} 
		} else if (status == 2) {
		if (!cm.haveItem(物品, 物品数量)) {
			cm.sendOk("#b你没有"+物品数量+"个#v"+物品+"#.");
		    cm.dispose();					
		} else {
			cm.getPlayer().setBossLog("正向混沌");//给bosslog记录
			if (概率 <= 20) {//失败概率10为百分之10 20为百分之20.。。。。。
			cm.gainItem(物品,-物品数量);//扣除物品
			cm.ShowWZEffect("Effect/BasicEff.img/SkillBook/Failure/0"); //卷轴失败效果
			cm.sendOk("#b强化失败.");
			cm.全服黄色喇叭("【无限制强化】 : 玩家 "+cm.getPlayer().getName()+" 强化装备失败了！真惨啊！")
		    cm.dispose();
			} else {
		 cm.gainItem(物品,-物品数量);	//扣除物品
		var statup = new java.util.ArrayList();
		var itemId1 = cm.getInventory(1).getItem(1).getItemId();
	    var citem = cm.getInventory(1).getItem(1).copy();
		var cii = MapleItemInformationProvider.getInstance();
		var stype =  cii.getInventoryType(itemId1);
		citem.setFlag(0);//上锁
		citem.setStr(citem.getStr()+力量+10);//给力量
		citem.setDex(citem.getDex()+敏捷+10);//给敏捷 
		citem.setInt(citem.getInt()+智力+10);//给智力
		citem.setLuk(citem.getLuk()+运气+10);//给运气
		citem.setHp(citem.getHp()+红);//给HP
		citem.setMp(citem.getMp()+蓝);//给MP
		citem.setMatk(citem.getMatk()+攻击+10);//攻击
		citem.setWatk(citem.getWatk()+魔攻+10);//魔法力
		citem.setLevel(citem.getLevel()+1);//加升级次数
		citem.setMdef(citem.getMdef()+魔防+10);//魔法防御
		citem.setAcc(citem.getAcc()+命中+10);//命中
		citem.setAvoid(citem.getAvoid()+回避+10);//回避
		//citem.setHands(citem.getHands()+1);//手技
	    citem.setSpeed(citem.getSpeed()+移速+1);//移动
		citem.setJump(citem.getJump()+跳跃+1);//跳跃				
		MapleInventoryManipulator.removeFromSlot(cm.getC(),stype,1,1, false);//背包第一个装备栏目第一个装备
		MapleInventoryManipulator.addFromDrop(cm.getC(), citem,false);//背包第一个装备栏目第一个装备
		cm.playerMessage(5, "<无限制强化>              恭喜你成功强化!");	 
		cm.playerMessage(5, "<无限制强化>              恭喜你成功强化!");	
		cm.playerMessage(5, "<无限制强化>              恭喜你成功强化!");			
		//cm.itemlaba("【混沌强化】恭喜玩家" +cm.getPlayer().getName() + "将装备进行了强化！", citem)//显示属性的喇叭
		//cm.serverNotice("『无限制强化』：恭喜玩家强化装备成功！");
		cm.ShowWZEffect("Effect/BasicEff.img/SkillBook/Success/0"); //成功效果
		cm.全服黄色喇叭("【无限制强化】 : 恭喜玩家 "+cm.getPlayer().getName()+" 强化成功！")
		//cm.喇叭(2,"<无限制强化>   恭喜玩家[" + cm.getPlayer().getName() + "] 强化装备成功！");
		cm.dispose();
		}
		}
	 }
   }
}	
