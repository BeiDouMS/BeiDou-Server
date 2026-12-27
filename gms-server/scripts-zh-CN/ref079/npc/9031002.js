var status = 0;
var selectedType = -1;
var selectedItem = -1;
var item;
var mats;
var matQty;
var cost;
var qty;
var equip;
var last_use; //last item is a use item

function start() {
    status = -1;
    action(1, 0, 0);
}

function action(mode, type, selection) {
    if (mode == 1)
        status++;
    else
        cm.dispose();
    if (status == 0) {
        var selStr = "你好！"+cm.getChar().getName()+",我这里什么矿石都能炼#b";
        var options = new Array("提炼矿石", "提炼宝石", "提炼水晶","合成五彩水晶","提纯装备结晶");
        for (var i = 0; i < options.length; i++) {
            selStr += "\r\n#L" + i + "# " + options[i] + "#l";
        }

        cm.sendSimple(selStr);
    } else if (status == 1) {
        if (selection < 0) {
            cm.sendOk("腳本出錯，請聯繫管理員...");
            cm.dispose();
            return;
        }
        selectedType = selection;
        if (selectedType == 0) { //mineral refine
            var selStr = "選擇一個你提煉的礦石?#b";
            var minerals = new Array("青铜", "钢铁", "锂矿石", "朱矿石", "银", "紫矿石", "黃金", "锂");
            for (var i = 0; i < minerals.length; i++) {
                selStr += "\r\n#L" + i + "# " + minerals[i] + "#l";
            }
            equip = false;
            cm.sendSimple(selStr);
        } else if (selectedType == 1) { //jewel refine
            var selStr = "選擇一個你提煉的寶石礦?#b";
            var jewels = new Array("石榴石", "紫水晶", "海蓝宝石", "祖母绿", "蛋白石", "蓝宝石", "黃晶", "钻石", "黑水晶");
            for (var i = 0; i < jewels.length; i++) {
                selStr += "\r\n#L" + i + "# " + jewels[i] + "#l";
            }
            equip = false;
            cm.sendSimple(selStr);
        } 
		else if (selectedType == 2) 
		{ //Crystal refine
            var selStr = "選擇一個你細化晶礦石?#b";
            var crystals = new Array("力量水晶", "智慧水晶", "敏捷水晶", "幸運水晶");
            for (var i = 0; i < crystals.length; i++) {
                selStr += "\r\n#L" + i + "# " + crystals[i] + "#l";
            }
            cm.sendSimple(selStr);
            equip = false;
        }
		 
		else if (selectedType == 3) 
		{ //Crystal refine
            var selStr = "選擇一個你要合成的水晶?#b";
            var crystals = new Array("中等五彩水晶", "高等五彩水晶");
            for (var i = 0; i < crystals.length; i++) {
                selStr += "\r\n#L" + i + "# " + crystals[i] + "#l";
            }
            cm.sendSimple(selStr);
            equip = false;
        }
		else if (selectedType == 4)
		{
			cm.dispose();
			cm.openNpc(9031002,"提纯装备结晶");
		}
        if (equip)
            status++;
    } else if (status == 2 && mode == 1) {
        if (selection < 0) {
            cm.sendOk("腳本出錯，請聯繫管理員...");
            cm.dispose();
            return;
        }
        selectedItem = selection;
        if (selectedType == 0) { //mineral refine
            var itemSet = new Array(4011000, 4011001, 4011002, 4011003, 4011004, 4011005, 4011006, 4011008);
            var matSet = new Array(4010000, 4010001, 4010002, 4010003, 4010004, 4010005, 4010006, 4010007);
            var matQtySet = new Array(10, 10, 10, 10, 10, 10, 10, 10, 10);
            var costSet = new Array(2700, 2700, 2700, 4500, 4500, 4500, 7200, 2700);
            item = itemSet[selectedItem];
            mats = matSet[selectedItem];
            matQty = matQtySet[selectedItem];
            cost = costSet[selectedItem];
        } else if (selectedType == 1) { //jewel refine
            var itemSet = new Array(4021000, 4021001, 4021002, 4021003, 4021004, 4021005, 4021006, 4021007, 4021008);
            var matSet = new Array(4020000, 4020001, 4020002, 4020003, 4020004, 4020005, 4020006, 4020007, 4020008);
            var matQtySet = new Array(10, 10, 10, 10, 10, 10, 10, 10, 10);
            var costSet = new Array(4500, 4500, 4500, 4500, 4500, 4500, 4500, 9000, 27000);
            item = itemSet[selectedItem];
            mats = matSet[selectedItem];
            matQty = matQtySet[selectedItem];
            cost = costSet[selectedItem];
        } else if (selectedType == 2) { //special refine
            var itemSet = new Array(4005000, 4005001, 4005002, 4005003);
            var matSet = new Array(4004000, 4004001, 4004002, 4004003);
            var matQtySet = new Array(10, 10, 10, 10);
            var costSet = new Array(45000, 45000, 45000, 45000);
            item = itemSet[selectedItem];
            mats = matSet[selectedItem];
            matQty = matQtySet[selectedItem];
            cost = costSet[selectedItem];
        
		} else if (selectedType == 3) { //special refine
            var itemSet = new Array(4251201, 4251202);
            var matSet = new Array(4251200, 4251201);
            var matQtySet = new Array(5, 5);
            var costSet = new Array(50000, 50000);
            item = itemSet[selectedItem];
            mats = matSet[selectedItem];
            matQty = matQtySet[selectedItem];
            cost = costSet[selectedItem];

}
        var prompt = "你想做多少个#b#z" + item + "# ？";

        cm.sendGetNumber(prompt, 1, 1, 100)
    } else if (status == 3) {
        if (selection < 0) {
            cm.sendOk("腳本出錯，請聯繫管理員...");
            cm.dispose();
            return;
        }
        if (equip)
        {
            selectedItem = selection;
            qty = 1;
        } else
            qty = selection;

        last_use = false;

        

        var prompt = "你想要制作 ";
        if (qty == 1)
            prompt += "一個 #t" + item + "#?";
        else
            prompt += qty + " 个 #t" + item + "#?\r\n";

        prompt += "请确保你的背包有足够的空间，丢失概不负责#b\r\n\r\n#d需要材料：";

        if (mats instanceof Array) {
            for (var i = 0; i < mats.length; i++) {
                prompt += "\r\n#i" + mats[i] + "# " + matQty[i] * qty + " #t" + mats[i] + "#";
            }
        } else {
            prompt += "\r\n#i" + mats + "# " + matQty * qty + " #t" + mats + "#";
        }

        if (cost > 0) {
            prompt += "\r\n#i4031138# " + cost * qty + " 楓幣";
        }
        cm.sendYesNo(prompt);
    } else if (status == 4) {
        var complete = true;

        if (cm.getMeso() < cost * qty) {
            cm.sendOk("糟糕...你的錢好像不夠哦...")
            cm.dispose();
            return;
        } else {
            if (mats instanceof Array) {

                for (var i = 0; complete && i < mats.length; i++)
                {
                    if (!cm.haveItem(mats[i], matQty[i] * qty))
                    {
                        complete = false;
                    }
                }
            } else {
                if (!cm.haveItem(mats, matQty * qty))
                {
                    complete = false;
                }
            }
        }

        if (!complete)
            cm.sendOk("我不能接受的替代品。如果你沒有什麼我需要的東西的話，我就不能來幫你.");
        else {
            if (mats instanceof Array) {
                for (var i = 0; i < mats.length; i++) {
                    cm.gainItem(mats[i], -matQty[i] * qty);
                }
            } else {
                cm.gainItem(mats, -matQty * qty);
            }
            cm.gainMeso(-cost * qty);
            cm.gainItem(item, qty);
            cm.sendNext("嗯...我差點沒想到會工作的第二個......好吧，反正我希望你喜歡它.");
        }
        cm.dispose();
    }
}