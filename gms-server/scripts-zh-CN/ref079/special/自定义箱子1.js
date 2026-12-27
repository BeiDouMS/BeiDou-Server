status = -1;
var itemList = Array(
1302289,//革命剑
1312165,//革命战斧
1402210,//革命双手剑
1412147,//革命双手战斧
1432178,//革命之矛
1442234,//革命枪
1332238,//革命切割者
1472226,//革命拳甲
1372188,//革命短杖
1382121,//革命长杖
1452216,//革命弓
1462093,//革命弩
1482179,//革命冲拳
1492190//革命红杰克
);
var suiji1 = Math.floor(Math.random()*100)+15;
var suiji2 = Math.floor(Math.random()*100)+15;
var suiji3 = Math.floor(Math.random()*100)+15;
var suiji4 = Math.floor(Math.random()*100)+15;
var suijigg = Math.floor(Math.random()*100)+150;
var suijigg2 = Math.floor(Math.random()*100)+150;
var suiji5 = Math.floor(Math.random()*200);

function start() {
    action(1, 0, 0);
}

function action(mode, type, selection) {
    if (mode == 1) {
        status++;
    } else {
       if (mode == 0 && status == 0) {
			im.dispose();
			return;
		}
        status--;
    }
    if (status == 0) {
        var text = "";
		for(var i=0; i<itemList.length; i++) {
			text+="#L"+i+"##v"+itemList[i]+"##z"+itemList[i]+"##l\r\n";
		}
		cm.sendSimple("请选择你需要的武器：\r\n#r"+text);
    } else if(status == 1) {
		var itemid = itemList[selection];
		var itemnum = Math.floor(Math.random()*1+1);
		cm.gainItem(2022466, -1);
		cm.gainItem(itemid,suiji1,suiji2,suiji3,suiji4,suiji5,suiji5,suijigg,suijigg2,0,0,0,0,0,0,0);
		cm.sendOk("恭喜您，获得了"+itemnum+"个#b#z"+itemid+"##v"+itemid+"#");
		cm.全服黄色喇叭("[革命宝箱] : 恭喜玩家 "+cm.getPlayer().getName()+" 从革命宝箱里抽取了一把史诗武器！大家快去py他吧！")
		cm.safeDispose();
	}
}
