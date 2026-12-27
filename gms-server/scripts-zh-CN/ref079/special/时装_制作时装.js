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
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var 是否为药王;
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
		if(cm.getPlayer().getPrizeLog("1级药王"))
		{
			var selStr = "#k我可以帮你制作一些特殊的药水，前提是你得有材料 \r\n#b你的副职业是药王，将获得双倍制作#k";
			是否为药王 = true;
		}
		else
		{
			var selStr = "我的手艺是这个大陆最好的，给我材料，我帮你做最好的时装，当然，我也要收取一点点金币作为费用！";
		}
        var options = new Array(正方箭头+"#b 材料如何获得？",正方箭头+"#b - 制作套装时装",正方箭头+"#b - 制作远古时装");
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
        if (selectedType == 1) { //mineral refine
            var selStr = "你想制作哪种时装？#b\r\n每件时装全属性5";
            var minerals = new Array(
			"#v1005802# #z1005802#", //1
			"#v1052593# #z1052593#", //1
			"#v1082620# #z1082620#", //1
			"#v1072658# #z1072658#", //1
			"#v1005967# #z1005967#", //2
			"#v1053922# #z1053922#", //2
			"#v1082551# #z1082551#", //2
			"#v1072998# #z1072998#", //2
			"#v1006066# #z1006066#", //3
			"#v1053563# #z1053563#", //3
			"#v1082169# #z1082169#", //3
			"#v1073328# #z1073328#", //3
			"#v1004095# #z1004095#", //4
			"#v1052709# #z1052709#", //4
			"#v1082750# #z1082750#", //4
			"#v1072911# #z1072911#",//4
			"#v1004202# #z1004202#",//5
			"#v1052774# #z1052774#",//5
			"#v1082591# #z1082591#",//5
			"#v1072945# #z1072945#",//5
			"#v1005862# #z1005862#",//6
			"#v1053143# #z1053143#",//6
			"#v1082700# #z1082700#",//6
			"#v1073117# #z1073117#"//6
			);
            
			
			for (var i = 0; i < minerals.length; i++) {
                selStr += "\r\n#L" + i + "# " + minerals[i] + "#l";
            }
            equip = false;
            cm.sendSimple(selStr);
        }
		else if (selectedType == 0)
		{
			cm.sendOk("#b各类矿石：#k通过击杀小怪或抽奖获得\r\n#bBOSS材料：#k通过击杀BOSS获得\r\n#b黑火药：#k任意怪物掉落");
			cm.dispose();
		}
		else if(selectedType == 2)
		{
            var selStr = "你想制作哪种时装？#b\r\n时装属性为： #r全属性100";
            var minerals = new Array(
			"#k#v1703193# #z1703193#", //1
			"#k#v1703089# #z1703089#", //1
			"#k#v1702453# #z1702453#", //1
			"#k#v1702985# #z1702985#", //1
			"#k#v1702879# #z1702879#", //2
			"#k#v1703214# #z1703214#"//2
			);
			for (var i = 0; i < minerals.length; i++) {
                selStr += "\r\n#L" + i + "# " + minerals[i] + "#l";
            }
            equip = false;
            cm.sendSimple(selStr);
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
		if (selectedType == 1) 
		{ 
            var itemSet = new Array(
			1005802, //1
			1052593, //1
			1082620, //1
			1072658, //1
			1005967, //2
			1053922, //2
			1082551, //2
			1072998, //2
			1006066, //3
			1053563, //3
			1082169, //3
			1073328, //3
			1004095, //4
			1052709, //4
			1082750, //4
			1072911,//4
			1004202,//5
			1052774,//5
			1082591,//5
			1072945,//5
			1005862,//6
			1053143,//6
			1082700,//6
			1073117//6
			);
            var matSet = new Array(
			new Array(4001399, 4021003,4021005,4021000,4001128), //1
			new Array(4001399, 4021002,4021003,4011002,4001128), //2
			new Array(4001399, 4011000,4011003,4011006,4001128), //3
			new Array(4001399, 4011001, 4021005,4021003,4001128),//4
			new Array(4001399, 4021003, 4021004, 4021006,4001128),//5
			new Array(4001399, 4021000, 4011003, 4007002,4001128),//6
			new Array(4001399, 4011000, 4011001, 4011002,4001128),//7
			new Array(4001399, 4011003, 4011004, 4011005,4001128),//8
			new Array(4001399, 4021000, 4021001, 4021002,4001128),//9
			new Array(4001399, 4021003, 4021004, 4021005,4001128),//10
			new Array(4001399, 4021003,4021005,4021000,4001128),//11
			new Array(4001399, 4021002,4021003,4011002,4001128),//12
			new Array(4001399, 4011000,4011003,4011006,4001128),//13
			new Array(4001399, 4011001, 4021005,4021003,4001128),//14
			new Array(4001399, 4021003, 4021004, 4021006,4001128),//15
			new Array(4001399, 4021000, 4011003, 4007002,4001128),//16
			new Array(4001399, 4021000, 4011003, 4007002,4001128),//17
			new Array(4001399, 4011003, 4011004, 4011005,4001128),//18
			new Array(4001399, 4021000, 4021001, 4021002,4001128),//19
			new Array(4001399, 4021002,4021003,4011002,4001128),//20
			new Array(4001399, 4011001, 4021005,4021003,4001128),//21
			new Array(4001399, 4021000, 4011003, 4007002,4001128),//22
			new Array(4001399, 4021000, 4011003, 4007002,4001128),//23
			new Array(4001399, 4021003,4021005,4021000,4001128)//24
			);
            var matQtySet = new Array(
			new Array(3, 5, 4,8,300), //1
			new Array(3, 6, 3,4,300), //2
			new Array(3, 3, 3,4,300), 
			new Array(3, 7, 3,1,300), 
			new Array(3, 6, 3,4,300), 
			new Array(3, 2, 3,4,300), 
			new Array(3, 6, 3,4,300), 
			new Array(3, 5, 5,4,300), 
			new Array(3, 1, 8,4,300), 
			new Array(3, 7, 1,4,300), 
			new Array(3, 6, 4,4,300), 
			new Array(3, 1, 3,4,300), 
			new Array(3, 1, 3,4,300), 
			new Array(3, 6, 2,4,300), 
			new Array(3, 6, 3,3,300), new Array(3, 1, 2,4,300), 
			new Array(3, 2, 3,4,300), new Array(3, 3, 3,4,300), 
			new Array(3, 3, 3,4,300), new Array(3, 5, 1,4,300), 
			new Array(3, 1, 3,5,300), new Array(3, 3, 3,4,300), 
			new Array(3, 4, 3,4,300), 
			new Array(3, 8, 2,8,300)//24
			);
            var costSet = new Array(2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000, 2800000);
            item = itemSet[selectedItem];
            mats = matSet[selectedItem];
            matQty = matQtySet[selectedItem];
            cost = costSet[selectedItem];
        }
		else if (selectedType == 2) { //其它时装制作
            var itemSet = new Array(
			1703193,
			1703089, //1
			1702453, //1
			1702985, //1
			1702879, //2
			1703214//2
			);
            var matSet = new Array(
			new Array(4001399, 4001433,4000894,4021008,4001128), //1
			new Array(4001399, 4001433,4000894,4021008,4001128), //2
			new Array(4001399, 4001433,4000894,4021008,4001128), //3
			new Array(4001399, 4001433, 4000894,4021008,4001128),//4
			new Array(4001399, 4001433, 4000894, 4021008,4001128),//5
			new Array(4001399, 4001433, 4000894, 4021008,4001128)//6
			);
            var matQtySet = new Array(
			new Array(35, 72, 32,100,1500), //1
			new Array(35, 72, 32,100,1500), //2
			new Array(18, 55, 18,58,1500), 
			new Array(18, 57, 17,68,1500), 
			new Array(18, 54, 15,65,1500), 
			new Array(18, 52, 13,77,1500)
			);
            var costSet = new Array(102800000, 102800000, 102800000, 102800000, 102800000, 102800000);
            item = itemSet[selectedItem];
            mats = matSet[selectedItem];
            matQty = matQtySet[selectedItem];
            cost = costSet[selectedItem];
        }

        var prompt = "你想做多少个#b#z" + item + "# ？";

        cm.sendGetNumber(prompt, 1, 1, 1)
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

        if (selectedType == 3) { //claw refine
            var itemSet = new Array(1472023, 1472024, 1472025);
            var matSet = new Array(new Array(1472022, 4011007, 4021000, 2012000), new Array(1472022, 4011007, 4021005, 2012002), new Array(1472022, 4011007, 4021008, 4000046));
            var matQtySet = new Array(new Array(1, 1, 8, 10), new Array(1, 1, 8, 10), new Array(1, 1, 3, 5));
            var costSet = new Array(80000, 80000, 100000)
            item = itemSet[selectedItem];
            mats = matSet[selectedItem];
            matQty = matQtySet[selectedItem];
            cost = costSet[selectedItem];
            if (selectedItem != 2)
                last_use = true;
        }

        var prompt = "你想要制作 ";
        if (qty == 1)
            prompt += "1个 #t" + item + "#?";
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
            prompt += "\r\n#i4031138# " + cost * qty + " 金币";
        }
        cm.sendYesNo(prompt);
    } else if (status == 4) {
        var complete = true;

        if (cm.getMeso() < cost * qty) {
            cm.sendOk("你没钱你来找我做什么")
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
            cm.sendOk("你的材料不够啊，仔细检查一下，我可不做亏本的买卖");
        else {
            if (mats instanceof Array) {
                for (var i = 0; i < mats.length; i++) {
                    cm.gainItem(mats[i], -matQty[i] * qty);
                }
            } else {
                cm.gainItem(mats, -matQty * qty);
            }
			if(selectedType == 2)
			{
				cm.gainMeso(-cost * qty);
				cm.gainItem(item,100,100,100,100,100,100,100,100,0,0,0,0,0,0,0,"远古时装0阶");
			}
			else
			{
				cm.gainMeso(-cost * qty);
				cm.gainItem(item,5,5,5,5,5,5,5,5,0,0,0,0,0,0,0,"待激活套装");
			}
        }
        cm.dispose();
    }
}