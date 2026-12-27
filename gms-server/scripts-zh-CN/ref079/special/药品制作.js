/* 风雨，  N换 装备  609 654 666 */
/*importPackage(java.lang);
importPackage(Packages.tools);
importPackage(Packages.client);
importPackage(Packages.server);
importPackage(Packages.tools.packet);*/
var 要兑换的物品id = -1;
var 已经制作次数 = -1;
var 要兑换的物品编号 = -1;
var 材料足够 = false;
var 活动 = "2020国庆"
var ItemId = Array(//材料
    //物品  需要的多少个  隶属那个装
    //Array(需要的物品id, 需要的多少个,隶属那个装备的编号),
    //如果   需要的物品id = 0 就是代表金币
    //需要的物品id = 1 就是代表点卷
    //需要的物品id = 2 就是代表抵用卷
    Array(4000041, 10, 1),
	Array(4007007, 10, 1),
	Array(4007005, 5, 1),
	Array(4007005, 5, 1),
    Array(4260001, 10, 2),
    Array(4260002, 10, 3),
	Array(4001128, 100, 3),
    Array(4260004, 10, 5),
	Array(4001128, 100, 5),
    Array(4260005, 10, 6),
	Array(4001128, 100, 6),
    Array(4260006, 10, 7),
	Array(4001128, 100, 7),
	Array(4260007, 10, 8),
	Array(4000089, 10, 8),
    Array(4001128, 100, 8)
    //--------------------------------------

);

var jzid = Array(//
    //Array(物品代码0, 物品数量1, 时间（0表示不限时间小时）2, 可制作次数3, 编号4),
    Array(2022244, 20, 0, 0, 1),
    Array(4260002, 1, 0, 0, 2),
    Array(4260004, 1, 0, 0, 3),
    Array(4260005, 1, 0, 0, 5),
    Array(4260006, 1, 0, 0, 6),
    Array(4260007, 1, 0, 0, 7),
    Array(4260008, 1, 0, 0, 8)
);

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
            if (cm.getInventory(1).isFull(3) || cm.getInventory(2).isFull(3) || cm.getInventory(3).isFull(3) || cm.getInventory(4).isFull(3) || cm.getInventory(5).isFull(3)) {
                cm.sendNext("背包空间不足或你无法获得道具，抽奖终止！每栏都要留出至少3个格子");
                cm.dispose();
                return;
            }
            var text = "";
            text += "#r药品制作:\r\n\r\n"
            for (var c = 0; c < jzid.length; c++) { //需要固定材料
                text += "#L" + c + "##d制作#b#z" + jzid[c][0] + "# * " + jzid[c][1] + "  #l\r\n\r\n   #b需要:  "
                for (var o = 0; o < ItemId.length; o++) {
                    if (ItemId[o][2] == jzid[c][4]) {
                        text += "#i" + ItemId[o][0] + "#x" + ItemId[o][1] + ""
                    }

                }
                text += "\r\n      -----------------------------------------#l\r\n"
            }

            cm.sendSimple(text);
        } else if (status == 1) {
            要兑换的物品id = jzid[selection][0];
            要兑换的物品编号 = jzid[selection][4];
            if (jzid[selection][3] > 0) {
                已经制作次数 = cm.getPlayer().getOneTimeLoga(活动 + 要兑换的物品id);
                if (已经制作次数 >= jzid[selection][3]) {
                    cm.sendOk("#v" + 要兑换的物品id + "# 永久限制制作次数：" + jzid[selection][3]);
                    cm.dispose();
                    return;

                }
            }


            var selStr = "         #L1#[制作  1个]#l     #L10#[制作 10个]#l\r\n         #L50#[制作 50个]#l     #L100#[制作100个]#l\r\n\r\n------------------------------------------------\r\n制作#b#z" + 要兑换的物品id + "##k需要如下:\r\n";
            for (var i = 0; i < ItemId.length; i++) { //需要固定材料
                if (ItemId[i][2] == 要兑换的物品编号) {

                    if (ItemId[i][0] == 0) { //金币
                        selStr += "#r 金币 * " + ItemId[i][1] + "#k  [#r" + cm.getMeso() + "#k/" + ItemId[i][1] + "]\r\n";
                    } else if (ItemId[i][0] == 1) { //点卷
                        selStr += "#r 点卷 * " + ItemId[i][1] + "#k  [#r" + cm.getPlayer().getCSPoints(1) + "#k/" + ItemId[i][1] + "]\r\n";
                    } else if (ItemId[i][0] == 2) { //抵用券
                        selStr += "#r 抵用卷 * " + ItemId[i][1] + "#k  [#r" + cm.getPlayer().getCSPoints(2) + "#k/" + ItemId[i][1] + "]\r\n";
                    } else { //物品
                        selStr += "#r#i" + ItemId[i][0] + "##z" + ItemId[i][0] + "##k  [#r" + cm.getPlayer().getItemQuantity(ItemId[i][0], false) + "#k/" + ItemId[i][1] + "]\r\n";

                    }

                }
            }
            //------------------------------------------------------------	调试用
            /* 				for (var i = 0; i < ItemId.length; i++) {//需要固定材料
            cm.gainItem(ItemId[i][0], +ItemId[i][1]);
            } */
            //-----------------------------------------------------------------------------------

            selStr += "------------------------------------------------";

            cm.sendSimple(selStr);
        } else if (status == 2) {
            要兑换的数量 = selection;
            if (cm.getInventory(1).isFull(0) && cm.getInventory(2).isFull(0) && cm.getInventory(3).isFull(0) && cm.getInventory(4).isFull(0)) {
                cm.sendOk("#b请保证有1个空格,否则无法兑换.");
                cm.dispose();
                return;
            } else {
                //
                材料足够 = true;
                for (var i = 0; i < ItemId.length; i++) { //查询固定材料
                    if (ItemId[i][2] == 要兑换的物品编号) {

                        if (ItemId[i][0] == 0) { //金币
                            if (cm.getMeso() < ItemId[i][1] * 要兑换的数量) {
                                材料足够 = false;
                            }

                        } else if (ItemId[i][0] == 1) { //点卷

                            if (cm.getPlayer().getCSPoints(1) < ItemId[i][1] * 要兑换的数量) {
                                材料足够 = false;
                            }

                        } else if (ItemId[i][0] == 2) { //抵用券
                            if (cm.getPlayer().getCSPoints(2) < ItemId[i][1] * 要兑换的数量) {
                                材料足够 = false;
                            }
                        } else { //物品
                            if (!cm.haveItem(ItemId[i][0], ItemId[i][1] * 要兑换的数量)) {
                                材料足够 = false;

                            }

                        }

                    }

                }

                if (材料足够 == false) {
                    cm.sendOk("材料不足!");
                    cm.dispose();
                    return;
                }
                //
                //

                for (var i = 0; i < ItemId.length; i++) { //丢固定材料
                    if (ItemId[i][2] == 要兑换的物品编号) {
                        //------------------------------------------------------
                        if (ItemId[i][0] == 0) { //金币
                            cm.gainMeso(-ItemId[i][1] * 要兑换的数量); //扣除多少金币
                        } else if (ItemId[i][0] == 1) { //点卷
                            cm.getPlayer().modifyCSPoints(1, -ItemId[i][1] * 要兑换的数量, true); //点券
                        } else if (ItemId[i][0] == 2) { //抵用券
                            cm.getPlayer().modifyCSPoints(2, -ItemId[i][1] * 要兑换的数量, true); //抵用券
                        } else { //物品
                            cm.gainItem(ItemId[i][0], -ItemId[i][1] * 要兑换的数量);
                        }

                    }
                }
                cm.gainItem(要兑换的物品id, 要兑换的数量);
                cm.sendOk("#b#k制作成功");
                cm.dispose();
                return;
            }

        }
    }
}
