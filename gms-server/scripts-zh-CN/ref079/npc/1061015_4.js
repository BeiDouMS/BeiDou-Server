//时光不会老
//副本物品兑换NPC
        importPackage(net.sf.odinms.client);
var status = 0;

var ttt = "#fUI/UIWindow.img/Quest/icon9/0#";
var xxx = "#fUI/UIWindow.img/Quest/icon8/0#";
var sss = "#fUI/UIWindow.img/QuestIcon/3/0#";


function start() {
    status = -1;
    action(1, 0, 0);
}
function action(mode, type, selection) {
    if (mode == -1) {
        cm.dispose();
    } else {
        if (status >= 0 && mode == 0) {
            cm.dispose();
            return;
        }
        if (mode == 1)
            status++;
        else
            status--;



        if (status == 0) {

            var textz = "\r\n#e#b你好如果你需要选择魂族庇护可以找我。#b)#n\r\n#d#e选择后将不可更改#n\r\n";

            //textz += "#d#L1#使用1000点券购买 10#d个 黄金枫叶#v4000313##l\r\n\r\n";
            //textz += "#d#L2#使用10000点券购买 1#d个 高等水晶#v4251202##l\r\n\r\n";
            //textz += "#d#L3#使用4000点券购买 1#d个 中等水晶#v4251201##l\r\n\r\n";
            //textz += "#d#L4#使用2000点券购买 1#d个 下等水晶#v4251200##l\r\n\r\n";
            textz += "#d#L1#转职灵族魂力（智力+10敏捷+20 移动+300）#l\r\n\r\n";
            textz += "#d#L2#转职仙族魂力（智力+20运气+10 移动+300）#l\r\n\r\n";
            textz += "#d#L3#转职剑族魂力（力量+10运气+20 移动+300）#l\r\n\r\n";
            textz += "#d#L4#转职蛮族魂力（力量+20敏捷+10 移动+300）#l\r\n\r\n";
            textz += "#d#L5#转职魔族魂力（全属性+10 移动+500）#l\r\n\r\n";
            textz += "    \r\n";


            cm.sendSimple(textz);


        } else if (status == 1) {
            if (selection == 0) {
                if (cm.haveItem(4033334, 1)) {
                    cm.gainItem(4033334, -1);
                    cm.gainItem(4290002, 1);
				//cm.gainItem(代码,力量,敏捷,智力,运气,血,蓝,攻击,魔法攻击,防御力,魔法防御力,命中,回避,移动,跳跃,时间);						
				cm.gainItem(1022148,1,20,10,2,3,4,8,8,100,200,100,300,50,0);//皮鞍子					
                    cm.sendOk("#r#e选择成功");
                    cm.dispose();
                } else
                    cm.sendOk("请检查是否有足够的物品。#v4001158# ");
                cm.dispose();
            } else if (selection == 1) {

                if (cm.haveItem(4033334, 1)) {
                    cm.gainItem(4033334, -1);
                    cm.gainItem(4290002, 1);	
                    cm.gainItem(2019071, 1);	
//cm.gainItem(代码,力量,敏捷,运气,智力,血,蓝,攻击,魔法攻击,防御力,魔法防御力,命中,回避,移动,跳跃,时间);						
				cm.gainItem(1022148,0,20,0,10,3000,3000,0,0,0,0,0,0,0,300,0);//皮鞍子	
				
                    cm.sendOk("#r#e选择成功");
                    cm.dispose();
                } else
                    cm.sendOk("你没有完成终极考验无法寻求庇护 ");
                cm.dispose();



            } else if (selection == 2) {
                if (cm.haveItem(4033334, 1)) {
                    cm.gainItem(4033334, -1);
                    cm.gainItem(4290008, 1);
                    cm.gainItem(2019071, 1);						
				cm.gainItem(1022148,0,0,10,20,3000,3000,0,0,0,0,0,0,0,300,0);//皮鞍子
                    cm.sendOk("#r#e选择成功");
                    cm.dispose();
                } else
                    cm.sendOk("你没有完成终极考验无法寻求庇护 ");
                cm.dispose();

            } else if (selection == 3) {
                if (cm.haveItem(4033334, 1)) {
                    cm.gainItem(4033334, -1);
					cm.gainItem(4290006, 1);
					cm.gainItem(2019071, 1);	
				cm.gainItem(1022148,10,0,20,0,3000,3000,0,0,0,0,0,0,0,300,0);//皮鞍子		
                    cm.sendOk("#r#e选择成功");
                    cm.dispose();
                } else
                    cm.sendOk("你没有完成终极考验无法寻求庇护 ");
                cm.dispose();
            } else if (selection == 4) {
                if (cm.haveItem(4033334, 1)) {
                    cm.gainItem(4033334, -1);
					cm.gainItem(4290007, 1);
                    cm.gainItem(2019071, 1);						
				cm.gainItem(1022148,20,10,0,0,3000,3000,0,0,0,0,0,0,0,300,0);//皮鞍子	
                    cm.sendOk("#r#e选择成功");
                    cm.dispose();
                } else
                    cm.sendOk("你没有完成终极考验无法寻求庇护 ");
                cm.dispose();
            } else if (selection == 5) {
                if (cm.haveItem(4033334, 1)) {
                    cm.gainItem(4033334, -1);
					cm.gainItem(4290005, 1);
                    cm.gainItem(2019071, 1);						
				cm.gainItem(1022148,10,10,10,10,3000,3000,0,0,0,0,0,0,0,500,0);//皮鞍子	
                    cm.sendOk("#r#e选择成功");
                    cm.dispose();
                } else
                    cm.sendOk("你没有完成终极考验无法寻求庇护 ");
                cm.dispose();
            } else if (selection == 6) {
                if(cm.getBossRank9("从前币",2) >= 10){
                   cm.setBossRankCount9("从前币",-10);
                   cm.getPlayer().dropMessage(5,"从前币 - 10");
                    cm.gainItem(4000487, 1);
                    cm.sendOk("#r#e选择成功");
                    cm.dispose();
                } else
                    cm.sendOk("请检查是否有足够的充值币 ");
                cm.dispose();
            } else if (selection == 7) {
                if(cm.getBossRank9("从前币",2) >= 1){
                   cm.setBossRankCount9("从前币",-1);
                   cm.getPlayer().dropMessage(5,"从前币 - 1");
                    cm.gainItem(2340000, 1);

                    cm.sendOk("#r#e选择成功");
                    cm.dispose();
                } else
                    cm.sendOk("请检查是否有足够的充值币 ");
                cm.dispose();
            } else if (selection == 8) {
                if (cm.getPlayer().getCSPoints(1)) {
                    cm.收点券(10000);
                    cm.gainItem(4000463, 1);
                    cm.sendOk("#r#e选择成功");
                    cm.dispose();

                } else
                    cm.sendOk("你没有完成终极考验无法寻求庇护 ");
                cm.dispose();
            } else if (selection == 9) {
                if(cm.getBossRank9("从前币",2) >= 10){
                   cm.setBossRankCount9("从前币",-10);
                   cm.getPlayer().dropMessage(5,"从前币 - 10");
                    cm.增加VIP(30);
                    cm.sendOk("#r#e选择成功");
                    cm.dispose();

                } else
                    cm.sendOk("请检查是否有足够的充值币 ");
                cm.dispose();






            }
        }
    }
}

