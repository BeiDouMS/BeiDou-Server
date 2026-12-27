var 星星 = "#fUI/CN_Chat.img/roomList/Vip#";
var 奖励 = "#fUI/CashShop/CSDiscount/bonus#";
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
        } else {
            status--;
        }
        if (status == 0) {
			var tex2 = "";
            var text = "";
            for (i = 0; i < 10; i++) {
                text += "";
            }
            text += "#b领取礼包需要以下道具物品#l:\r\n\r\n" 
			text += ""+奖励+"\r\n" 
			text += "2.赞助点卷:数量 +80万\r\n" 
			text += "3.游戏金币:数量 +2亿\r\n" 
			text += "4.材料:#v4001126##z4001126# 数量 +10000\r\n"   
                        text += "#v1142803# 全属性:500，功魔:200，\r\n"
						text += "#v1112901# 全属性:250，功魔:150，\r\n"
                        text += "#v4310034#10个  #v4310029#10个 #v4000463#100个\r\n"
						text += "#v2614000#30个   #v2049116#30个   #v2340000#30个\r\n\r\n"
						text += "#L1##r#e#v4000422#兑换礼包#l\r\n\r\n"
            cm.sendOk(text); 
        } else if (selection == 1) {
			if (cm.getInventory(4).isFull(0)){//判断第四个也就是其它栏的装备栏是否有一个空格
		    cm.sendOk("#b请保证其它栏位至少有1个空格,否则无法兑换.");
		    cm.dispose();
            } else if (!cm.haveItem(4031506,1)) {//判断物品
		    cm.sendOk("请你尽快收集道具物品,赞助中心在线充值哦!#v4000422#");
		    cm.dispose();
			} else if (!cm.haveItem(1142178, 1)) {//判断物品
		    cm.sendOk("请你把会员VIP3放在背包里哦！#v1142178#");
		    cm.dispose();
			} else if (!cm.haveItem(1112901, 1)) {//判断物品
		    cm.sendOk("请你把闪电环绕戒指放在背包里哦！#v1112901#");
		    cm.dispose();
			} else {
			cm.gainItem(4031506, -1);//扣除物品
			cm.gainItem(1142178, -1);//扣除物品
			cm.gainItem(1112901, -1);//扣除物品
			cm.gainItem(4310034, 10);//正义币
			cm.gainItem(4310029, 10);//正义币
			//cm.gainItem(3010045, 1);//寒冰椅子
			cm.gainItem(4000463, 100);//国庆纪念币
			cm.gainItem(2614000, 30);//破功石
			cm.gainItem(2049116, +30);//强化混沌卷轴
			cm.gainItem(2340000, +30);//祝福
			cm.gainNX(+800000);//扣点卷10000点
			cm.gainMeso(+20000000);//扣金币1
                        //cm.给属性装备(1112422, 1, 0, 150, 150, 150, 150, 200, 200, 80, 80,150, 150, 0, 0, 0, 0, 0);
						cm.给属性装备(1142803, 1, 0, 500, 500, 500, 500, 500, 500, 200, 200,180, 180, 20, 20, 0, 0, 0);//徽章
			            cm.给属性装备(1112901, 1, 0, 250, 250, 250, 250, 0, 0, 150, 150,0, 0, 0, 0, 0, 0, 0);//闪电环绕戒指
			cm.sendOk("#b恭喜你成功领取了会员礼包:全属性+150！#v1142803##z1142803#");
			cm.worldMessage(6,"[会员公告]：玩家【"+cm.getName()+"】领取会员4礼包，感谢你对本服的大力支持！");//公告
		    cm.dispose();
			}
        }
    }
}