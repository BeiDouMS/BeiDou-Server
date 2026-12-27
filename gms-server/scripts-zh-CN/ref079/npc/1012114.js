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


//通关年糕数量
var 通关数量 = 10;
var 通关经验 = 3000000;


var status = -1;

function action(mode, type, selection) {
    if (mode == 0 && status == 0) {
        cm.对话结束();
        return;
    }
    if (mode == 1)
        status++;
    else
        status--;
    if (status == 0) {
        cm.sendSimple("我是这里的老虎，你给我我想要的，我就给你奖励，谁给我好吃的，我就会记住谁。#r队员无法获得总通关次数#k#b\r\n#L0##v4001101# x " + 通关数量 + " 通关#l\r\n#k#L1##v4001101# x 50 换 #v1002798#[全属性20]#l#k\r\n#L2##v4001101# x 50 换 #v1102289#[全属性20]#l#k\r\n#L4##v4001101# x 50 换 #v1052345#[全属性20时装]#l#k\r\n\r\n#L3##b我想离开这里#l");
    } else if (status == 1) {
        if (selection == 0) {
            if (!cm.isLeader()) {
                cm.sendNext("只有队长给的我才要吃");
                cm.对话结束();
            } else {
                if (cm.haveItem(4001101, 通关数量)) {
                    cm.gainItem(4001101, -通关数量);
					
					cm.removeAll(4001095);//扣除背包全部这个物品
					cm.removeAll(4001096);//扣除背包全部这个物品
					cm.removeAll(4001097);//扣除背包全部这个物品
					cm.removeAll(4001098);//扣除背包全部这个物品
					cm.removeAll(4001099);//扣除背包全部这个物品
					cm.removeAll(4001100);//扣除背包全部这个物品
					
                    cm.showEffect(true, "quest/party/clear");
                    cm.playSound(true, "Party1/Clear");
                    cm.givePartyExp(通关经验);
					cm.gainzdjf(+1);//组队任务积分
					//给团队枫叶
					cm.给团队道具(4000089,cm.随机数(10));////黑金硬币
					cm.给团队道具(4031095,cm.随机数(2));////普通矿石宝箱
					cm.给团队道具(4001752,cm.随机数(2));///副本币
                    //记录通关信息
					cm.endPartyQuest(1200);
                    cm.warpParty(100000200);
                    cm.setBossRankCount("月妙", 1);
                    cm.给团队每日("月妙");
                    cm.worldMessage(2, "[副本-月妙] : 恭喜 " + cm.getPlayer().getName() + " 带领队伍，完成月妙副本。");
                    cm.对话结束();
                } 
				else 
				{
                    cm.sendNext("你没有年糕啊？");
                    cm.对话结束();
                }
            }
        } 
		else if (selection == 1) 
		{
            if (cm.haveItem(1002798, 1)) 
			{
                cm.sendOk("你已经有了");
            } 
			else if (!cm.canHold(1002798, 1)) 
			{
                cm.sendOk("你已经有了");
            } 
			else if (cm.haveItem(4001101, 50)) 
			{
                cm.gainItem(4001101, -50); 
                cm.gainItem(1002798,20,20,20,20,20,20,20,20,1,1,1,1,1,1,0,"无法强化");
            } else {
                cm.sendOk("你需要50个月妙的年糕");
            }
            cm.对话结束();
        }
		else if (selection == 2) 
		{
            if (cm.haveItem(1102289, 1)) 
			{
                cm.sendOk("你已经有了");
            } 
			else if (!cm.canHold(1102289, 1)) 
			{
                cm.sendOk("你已经有了");
            } 
			else if (cm.haveItem(4001101, 50)) 
			{
                cm.gainItem(4001101, -50); 
                cm.gainItem(1102289,20,20,20,20,20,20,20,20,1,1,1,1,1,1,0,"无法强化");
            } else {
                cm.sendOk("你需要50个月妙的年糕");
            }
            cm.对话结束();
        }
		else if (selection == 3) {
			cm.removeAll(4001095);//扣除背包全部这个物品
			cm.removeAll(4001096);//扣除背包全部这个物品
			cm.removeAll(4001097);//扣除背包全部这个物品
			cm.removeAll(4001098);//扣除背包全部这个物品
			cm.removeAll(4001099);//扣除背包全部这个物品
			cm.removeAll(4001100);//扣除背包全部这个物品
            cm.warp(100000200);
			cm.对话结束();
        }
		else if (selection == 4) 
		{
            if (cm.haveItem(1102289, 1)) 
			{
                cm.sendOk("你已经有了");
            } 
			else if (!cm.canHold(1102289, 1)) 
			{
                cm.sendOk("你已经有了");
            } 
			else if (cm.haveItem(4001101, 50)) 
			{
                cm.gainItem(4001101, -50); 
                cm.gainItem(1052345,20,20,20,20,20,20,20,20,1,1,1,1,1,1,0,"无法强化");
            } else {
                cm.sendOk("你需要50个月妙的年糕");
            }
            cm.对话结束();
        }
    }
}