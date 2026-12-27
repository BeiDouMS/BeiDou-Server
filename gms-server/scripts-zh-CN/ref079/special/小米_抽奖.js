
var mi0 = "┏━━━━━━━━━━━┓";
var mi1 = "┃     - XiaoMiMS -     ┃";
var mi2 = "┃ 脚本仿制  　定制脚本 ┃";
var mi3 = "┃ 技术支持 　 游戏顾问 ┃";
var mi4 = "┃ ＷＺ添加　  地图制作 ┃";
var mi5 = "┣━━━━━━━━━━━┫";
var mi6 = "┃　唯一QQ:526703257    ┃";
var mi7 = "┗━━━━━━━━━━━┛";

status = -1;
var itemList = new Array(






Array(2040015,201,1,1), //头盔命中率诅咒卷轴30%
Array(2040108,201,1,1), //脸部装饰回避率诅咒卷轴30%
Array(2040203,201,1,1), //眼部装饰命中率诅咒卷轴30%
Array(2040208,201,1,1), //眼部装饰智力诅咒卷轴30%
Array(2040305,201,1,1), //耳环智力诅咒卷轴
Array(2040411,201,1,1), //上衣运气诅咒卷轴30%
Array(2040509,201,1,1), //全身铠甲敏捷诅咒卷轴
Array(2040611,201,1,1), //裤裙敏捷诅咒卷轴30%
Array(2040715,201,1,1), //鞋子跳跃诅咒卷轴
Array(2040811,201,1,1), //手套攻击诅咒卷轴
Array(2040815,201,1,1), //手套魔力诅咒卷轴30%
Array(2040917,201,1,1), //盾牌攻击诅咒卷轴30%
Array(2041035,201,1,1), //披风力量诅咒卷轴
Array(2041037,201,1,1), //披风智力诅咒卷轴
Array(2041039,201,1,1), //披风敏捷诅咒卷轴
Array(2041041,201,1,1), //披风运气诅咒卷轴
Array(2041204,201,1,1), //项链运气诅咒卷轴30%
Array(2041209,201,1,1), //项链力量诅咒卷轴30%
Array(2043005,201,1,1), //单手剑攻击诅咒卷轴
Array(2043007,201,1,1), //单手剑魔力诅咒卷轴30%
Array(2043305,201,1,1), //短剑攻击诅咒卷轴
Array(2043705,201,1,1), //短杖魔力诅咒卷轴
Array(2043805,201,1,1), //长杖魔力诅咒卷轴
Array(2044005,201,1,1), //双手剑攻击诅咒卷轴
Array(2044105,201,1,1), //双手斧攻击诅咒卷轴
Array(2044205,201,1,1), //双手钝器攻击诅咒卷轴
Array(2044305,201,1,1), //枪攻击诅咒卷轴
Array(2044405,201,1,1), //矛攻击诅咒卷轴
Array(2044505,201,1,1), //弓攻击诅咒卷轴
Array(2044605,201,1,1), //弩攻击诅咒卷轴
Array(2044705,201,1,1) //拳套攻击诅咒卷轴




);



var 喇叭开关 = 1;//0为关1为开

var 抽奖需要物品 = 5220040;
var 抽奖需要数量 = 1;

function start() {
	/*
	if (!cm.getPlayer().isGM()){
            cm.sendOk("飞天猪抽奖调整中.....");
            cm.dispose();		
	}	*/
	
    action(1, 0, 0);
}

function action(mode, type, selection) {
    if (mode == 1) {
        status++;
    } else {
        if (status == 0) {
            cm.sendOk("不想使用吗？…我的肚子里有各类#b奇特座椅或卷轴、装备、新奇道具#k哦！");
            cm.dispose();
        }
        status--;
    }
    if (status == 0) {
		MapleItemInformationProvider = Packages.server.MapleItemInformationProvider;
		ii = MapleItemInformationProvider.getInstance();
           var text = "";
		   for (var i = 0; i < itemList.length;  i++){
                   text += "#i"+itemList[i][0]+":#";
				  
           }		
        
            cm.sendYesNo("冒险岛转蛋机中有各类#b装备、卷轴或稀有新奇的道具#k噢！使用“#b#t5220040##k”就可以交换. 游戏商城中的“其他”－“游戏”区里有噢。 假如不买转蛋券的话，是不可以使用我的。现在要玩转蛋机么?\r\n   #e#b#L1#抽奖一次#l   #L2#连抽10次   \r\n\r\n#r以下为奖池物品：\r\n\r\n"+text);
        
    } else if (status == 1) {  //for (var i = 0; i < 自定义属性.length; i++) {
        
		var cjcs = 1;
		if (selection == 1) {
			if (!cm.haveItem(抽奖需要物品,抽奖需要数量*1)) {
				cm.sendOk("需要的物品不足，无法进行抽奖");
				cm.dispose();
                return;
			}	
		var chance = Math.floor(Math.random() * 600);
        var finalitem = Array();
		     
        for (var i = 0; i < itemList.length; i++) {
            if (itemList[i][1] >= chance) {
                finalitem.push(itemList[i]);
            }
        }
        if (finalitem.length != 0) {
			
            var item;
            var random = new java.util.Random();
            var finalchance = random.nextInt(finalitem.length);
            var itemId = finalitem[finalchance][0];
            var quantity = finalitem[finalchance][2];
            var notice = finalitem[finalchance][3];
			
			
			
            if (cm.getPlayer().canHoldSlots(1)) {
				cm.gainItem(抽奖需要物品, -抽奖需要数量);
				
				if (ii.getInventoryType(itemId).getType() == 1) {
					var toDrop = ii.randomizeStats(ii.getEquipById(itemId)).copy();
					// MapleInventoryManipulator.addFromDrop(cm.getC(), toDrop, false);
					cm.addFromDrop(toDrop);
				} else {
					var toDrop = new Equip(itemId, 0).copy();
					cm.gainItem(itemId, quantity);
				}
				
				if (喇叭开关 == 1) {
				cm.itemlaba("【飞天猪抽奖】" + cm.getPlayer().getName() + "", "恭喜中奖了.获得非常不错的道具", toDrop, 14);
				}
				cm.sendOk("你获得了 #b#t" + itemId + "##k " + quantity + "个。");
				
            } else {
                cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有一格以上的空间。");
            }
            //cm.safeDispose();
			status = -1;
        } else {
            cm.sendOk("今天的运气可真差，什么都没有拿到。");
            cm.gainItem(抽奖需要物品, -抽奖需要数量*cjcs);
            // cm.gainItem(4001322, 1);
            cm.safeDispose();
        }
		
		} else if (selection == 2) {
			if (!cm.haveItem(抽奖需要物品,抽奖需要数量*10)) {
				cm.sendOk("需要的物品不足，无法进行10连抽");
				cm.dispose();
                return;
			}
			if (!cm.getPlayer().canHoldSlots(10)) {
				cm.sendOk("请你确认在背包的装备，消耗，其他窗口中是否有10格以上的空间。");
				cm.dispose();
                return;
				
			}
			cjcs = 10;
			
		

		var slcwpjl = "";
		for (var C = 0; C < cjcs; C++) {
			
		var chance = Math.floor(Math.random() * 400);
        var finalitem = Array();
		     
        for (var i = 0; i < itemList.length; i++) {
            if (itemList[i][1] >= chance) {
                finalitem.push(itemList[i]);
            }
        }
        if (finalitem.length != 0) {
            var item;
            var random = new java.util.Random();
            var finalchance = random.nextInt(finalitem.length);
            var itemId = finalitem[finalchance][0];
            var quantity = finalitem[finalchance][2];
            var notice = finalitem[finalchance][3];
			

			if (ii.getInventoryType(itemId).getType() == 1) {
				var toDrop = ii.randomizeStats(ii.getEquipById(itemId)).copy();
				MapleInventoryManipulator.addFromDrop(cm.getC(), toDrop, false);
			} else {
				var toDrop = new Equip(itemId, 0).copy();
				cm.gainItem(itemId, quantity);
			}
			slcwpjl += "#i"+itemId+":#"
            cm.gainItem(抽奖需要物品, -抽奖需要数量);
			
			if (喇叭开关 == 1) {
			cm.itemlaba("【飞天猪十连抽奖】" + cm.getPlayer().getName() + "", "恭喜中奖了.获得非常不错的道具", toDrop, 14);
            }
            
			
        } else {
            
            // cm.gainItem(抽奖需要物品, -1);
            // cm.gainItem(4001322, 1);
            
        }
		
		}
		// cm.dispose();
		
		cm.sendOk("十连抽获得的物品：\r\n"+slcwpjl);
		
		// cm.dispose();
		status = -1;
		} else if (selection == 3) {
			
			
		}
    
	
	
	
	
	}
}

