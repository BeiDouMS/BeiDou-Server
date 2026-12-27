var weapon = [



1112774

];
var req = [
     //	[1112775 , 1],
    [4005001 , 3],
    [4010002 , 10],
    [4010003, 10],
	[4010004, 10],
	[4001126, 1000],
];
var sels;
var status = -1;

function start() {
    action(1, 0, 0);
}

function action(mode, type, selection) {
    if (mode == 1) {
        status++;
    } else if (mode == 0) {
        status--;
    } else {
        cm.dispose();
        return;
    }
    if (status == 0) {
        var msg = "";
        msg += "\r\n#d需要:#b以下物品#e+500万金币";
        msg += "\r\n\r\n";
        for (var ii = 0; ii < req.length; ii++) {
            msg += "#i" + req[ii][0] + "##z" + req[ii][0] + "#x" + req[ii][1];
            if (ii % 3 == 0) {
                msg += "\r\n";
            }
        }
        msg += "\r\n";
        msg += "#g----------------------------------------------\r\n";
        for (var i = 0; i < weapon.length; i++) {
            msg += "#r#L" + i + "#";
            msg += "#i" + weapon[i] + "##z" + weapon[i] + "##l\r\n";
        }
        cm.sendSimple("#b#e您好，合成#r戒指#b需要以下材料，没有材料可不行哦\r\n\r\n" + msg + "");
    } else if (status == 1) {
        sels = selection;
        if (!cm.canHold(weapon[sels])) {
            cm.sendNext("#r背包空间不足");
            cm.dispose();
            return;
        }
        for (var i = 0; i < req.length; i++) {
            if (!cm.haveItem(req[i][0], req[i][1])) {
                cm.sendNext("#b你身上没有#r足够的材料#k，继续收集材料去吧！");
                cm.dispose();
                return;
				            }
 
			if (cm.getPlayer().getMeso()<= 5000000 ) {
                cm.sendNext("#b你的金币不足500W！");
                cm.dispose();
                return;
            }
			 }
        cm.sendYesNo("#b是否要合成#r#r #i" + weapon[sels] + "#? \r\n");
    } else if (status == 2) {
        for (var i = 0; i < req.length; i++) {
            cm.gainItem(req[i][0], -req[i][1]);
        }
		cm.gainMeso(-5000000);
          cm.gainItem(weapon[sels],0, 0, 0, 0, 0, 5, 0, 0,0, 0,  0, 0, 0, 0,0,0 );
		
        cm.sendNext("#b已经合成好了，请前往背包查看 #i" + weapon[sels] + "#");
        cm.喇叭(2, "恭喜[" + cm.getPlayer().getName() + "]成功合成C级智慧宝石戒指");
		cm.dispose();
    } else {
        //cm.sendNext("#r发生错误: mode : " + mode + " status : " + status);
        cm.dispose();
    }
}