/* ==================
 脚本类型: 在线奖励	    
 =====================
 */
var status = 0;
var Eventid = "站街奖励";
var OnlineLevel = [5, 15, 30, 60, 120, 180, 240, 300, 360, 420, 480, 540, 600, 720];//, 600, 720
var giftContent = [
        //5分钟
        [4001126, 100, 0], //枫叶

		
		//15分钟
        [4000089, 1, 1], //黑金硬币
		[4000081, 10, 1],//初级强化石
		[4001126, 100, 1], //枫叶
		
		//30分钟
        [4000089, 2, 2], //黑金硬币
		[4000081, 10, 2],//初级强化石
		[4001126, 150, 2], //枫叶
		
		//1小时
        [4000089, 2, 3], //黑金硬币
		[4000081, 10, 3],//初级强化石
		[4001126, 150, 3], //枫叶
		[2614000, 2, 3], //突破之石
        [4251200, 10, 3], //下级五彩水晶
						
        //2小时
        [4000089, 2, 4], //黑金硬币
		[4000081, 10, 4],//初级强化石
		[4001126, 180, 4], //枫叶
		[2614000, 3, 4], //突破之石
        [4251200, 10, 4], //下级五彩水晶
        
		//3小时
        [4000089, 2, 5], //黑金硬币
		[4000081, 10, 5],//初级强化石
		[4001126, 180, 5], //枫叶
		[2614000, 5, 5], //突破之石
        [4251200, 10, 5], //下级五彩水晶
		
        
		//4小时
        [4000089, 5, 6], //黑金硬币
		[4000081, 20, 6],//初级强化石
		[4001126, 200, 6], //枫叶
		[2614000, 5, 6], //突破之石
        [4251200, 10, 6], //下级五彩水晶
		
				//5小时
        [4000089, 5, 7], //黑金硬币
		[4000081, 20, 7],//初级强化石
		[4001126, 200, 7], //枫叶
		[2614000, 5, 7], //突破之石
        [4251200, 10, 7], //下级五彩水晶
		
		
						//6小时
        [4000089, 5, 8], //黑金硬币
		[4000081, 20, 8],//初级强化石
		[4001126, 300, 8], //枫叶
		[2614000, 10, 8], //突破之石
        [4251200, 10, 8], //下级五彩水晶
		
				//7小时
        [4000089, 5, 9], //黑金硬币
		[4000081, 20, 9],//初级强化石
		[4001126, 300, 9], //枫叶
		[2614000, 10, 9], //突破之石
		[4001028, 1, 9], //玩具兑换券
        [4251200, 10, 9], //下级五彩水晶
		
				//8小时
        [4000089, 5, 10], //黑金硬币
		[4000081, 20, 10],//初级强化石
		[4001126, 300,10], //枫叶
		[2614000, 10, 10], //突破之石
		[4001028, 1, 10], //玩具兑换券
        [4251200, 10, 10], //下级五彩水晶
		
				//9小时
        [4000089, 5, 11], //黑金硬币
		[4000081, 20, 11],//初级强化石
		[4001126, 300, 11], //枫叶
		[2614000, 10, 11], //突破之石
		[4001028, 1, 11], //玩具兑换券
		[2430402, 1, 11], //普通饰品宝箱
        [4251200, 10, 11], //下级五彩水晶
		
        
		//10小时
        [4000089, 5, 12], //黑金硬币
		[4000081, 20, 12],//初级强化石
		[4001126, 300, 12], //枫叶
		[2614000, 10, 12], //突破之石
		[4001028, 1, 12], //玩具兑换券
		[2430402, 1, 12], //普通饰品宝箱
        [4251201, 10, 12], //中级五彩水晶
        
		//12小时
        [4000089, 5, 13], //黑金硬币
		[4000081, 20, 13],//初级强化石
		[4001126, 500, 13], //枫叶
		[2614000, 15, 13], //突破之石
		[4001028, 1, 13], //玩具兑换券
		[2430402, 1, 13], //普通饰品宝箱
		[4032398, 1, 13], //出席
        [4251202, 1, 13], //高级五彩水晶
		[2028074, 1, 13] //椅子宝箱
       
        ];
var giftId = -1;
var giftToken = [];
var gifts = null;
var time,TimeShow; 
var eff = "#fEffect/CharacterEff.img/1112924/0/0#";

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
	    if (cm.getGamePoints() < 60) {
	     time = "今日在线时间：#e#r"+ cm.getGamePoints() +"#k#n 分钟";
		} else {
		 time = "今日在线时间：#e#r"+ Math.floor(cm.getGamePoints() / 60) +"#k#n 小时 #e#r"+ (cm.getGamePoints() % 60) +"#k#n 分钟";
		}
        text = "\t\t"+彩虹+"  #e#d 在 线 奖 励 #k#n  #r  "+彩虹+"#b#k#n\r\r\n"+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n"+ time +"\r\n";
        for (var key in OnlineLevel) {
            var tips = "";
            giftToken[key] = false;
            if (cm.getGamePoints() >= OnlineLevel[key]) {
                if (cm.getEventCount(Eventid + OnlineLevel[key]) == 0) {
                    tips = "#g< 可领取 >";
                    giftToken[key] = true;
                } else {
                    tips = "#k< 今日已领取 >#b";
                }
            } else {
                tips = "#r< 在线时间不足 >#b";
            }
			if (OnlineLevel[key] < 60) {
	            TimeShow = "#r#e"+ OnlineLevel[key] +"分钟#n#b";
		    } else if (OnlineLevel[key] % 60 == 0){
				TimeShow = "#r#e"+ Math.floor(OnlineLevel[key] / 60) +"小时#n#b";
			} else {
		        TimeShow = "#r#e"+ Math.floor(OnlineLevel[key] / 60) +"小时#r#e"+ (OnlineLevel[key] % 60) +"分钟#n#b";
		    }
            text += "#b#L" + (parseInt(key)) + "#领取 "+ TimeShow +" 在线奖励 " + tips + "#l#k\r\n";
        }
        cm.sendSimple(text);
    } else if (status == 1) {
        giftId = parseInt(selection);
        var text = "\t\t  #b"+ eff +" 在线#r#e " + OnlineLevel[giftId] + " #n#b分钟奖励内容 "+ eff +"#k#n\r\n\r\n";
        gifts = getGift(giftId);
        for (var key in gifts) {
            var itemId = gifts[key][0];
            var itemQuantity = gifts[key][1];
            text += "\t\t\t#v" + itemId + "# #b#z" + itemId + "# #k[" + itemQuantity + "个]\r\n";
        }
        text += "\r\n#d（提示：领取礼包时请注意背包栏位#r是否有足够多的空位#d！）#k";
        cm.sendYesNo(text);
    } else if (status == 2) {
        if (giftId != -1 && gifts != null) {
            if (cm.getInventory(1).isFull(5) || cm.getInventory(2).isFull(5) || cm.getInventory(3).isFull(5) || cm.getInventory(4).isFull(5) || cm.getInventory(5).isFull(5)) {
                cm.sendOk("您的背包空间不足，请保证每个栏位至少8格的空间，以避免领取失败。");
                cm.dispose();
                return;
            }
            if (giftToken[giftId] && cm.getEventCount(Eventid + OnlineLevel[giftId], 1) == 0) {
                cm.setEventCount(Eventid + OnlineLevel[giftId]);
				cm.playerMessage(- 1,"获得 "+ ((giftId + 1) * 3) +" 点活力");
                for (var key in gifts) {
                    var itemId = gifts[key][0];
                    var itemQuantity = gifts[key][1];
                    cm.gainItem(itemId, itemQuantity);
                }
                cm.sendOk("恭喜您，领取成功！快打开包裹看看吧！");
			if (OnlineLevel[giftId] < 60) {
	            TimeShow = OnlineLevel[giftId] +"分钟";
		    } else if (OnlineLevel[giftId] % 60 == 0){
				TimeShow = + Math.floor(OnlineLevel[giftId] / 60) +"小时";
			} else {
		        TimeShow = + Math.floor(OnlineLevel[giftId] / 60) +"小时"+ (OnlineLevel[giftId] % 60) +"分钟";
		    }
			cm.playerMessage(6,"玩家："+cm.getName()+ " 领取了 " + OnlineLevel[giftId] + " 分钟在线奖励，恭喜他（她）吧！~");
                cm.dispose();
            } else {
                status = -1;
                cm.sendOk("您已经领过了该礼包或者在线时长未达到要求，无法领取。");
            }
        } else {
            cm.sendOk("领取错误！请联系管理员！");
            cm.dispose();
        }
    }
}
function getGift(id) {
    var lastGiftContent = Array();
    for (var key in giftContent) {
        if (giftContent[key][2] == id)
            lastGiftContent.push(giftContent[key]);
    }
    return lastGiftContent;
}
var 花草 ="#fEffect/SetEff/208/effect/walk2/4#";
var 花草1 ="#fEffect/SetEff/208/effect/walk2/3#";
var 小花 ="#fMap/MapHelper/weather/birthday/2#";
var 桃花 ="#fMap/MapHelper/weather/rose/4#";
var 金枫叶 ="#fMap/MapHelper/weather/maple/2#";
var 红枫叶 ="#fMap/MapHelper/weather/maple/1#";
var 彩虹 ="#fEffect/ItemEff/1071085/effect/walk1/2#";
var 中条猫 ="#fUI/ChatBalloon/37/n#";
var 猫右 =  "#fUI/ChatBalloon/37/ne#";
var 猫左 =  "#fUI/ChatBalloon/37/nw#";
var 右 =    "#fUI/ChatBalloon/37/e#";
var 左 =    "#fUI/ChatBalloon/37/w#";
var 下条猫 ="#fUI/ChatBalloon/37/s#";
var 猫下右 ="#fUI/ChatBalloon/37/se#";
var 猫下左 ="#fUI/ChatBalloon/37/sw#";