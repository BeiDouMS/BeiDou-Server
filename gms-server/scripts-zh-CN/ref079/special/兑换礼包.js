// 枫之岛版权所有 92fzd.com
//兑换祝福卷轴
importPackage(net.sf.odinms.client);
var 红色箭头 = "#fUI/UIWindow/Quest/icon6/7#";
var status = 0;



function start() {
    status = -1;
    action(1, 0, 0);
}


function action(mode, type, selection) {
    if (mode == -1) {
        cm.dispose();
    } else {
        if (status >= 2 && mode == 0) {
            cm.sendOk("什么？");
            cm.dispose();
            return;
        }
        if (mode == 1)
            status++;
        else
            status--;
        if (status == 0) {
                cm.sendNext("#d收集100个#v4000001# 和 100个#v4000016#\r\n我可以送给你一份进阶新手礼包"+"\r\n"+"#r包含以下奖励：\r\n\r\n"+" #v1112904##b 全属性50点装戒指(限时) X 1\r\n"
				+""+" #v4031891##b 抵用券 X 10000000\r\n"+" #v4031891##b 金币 X 1000000\r\n#v2022336##v5150040##v4000435##v2000005##v4001126##v1114000#");
            }
        else if (status == 1) 
			{
				if(cm.getPlayer().getPrizeLog("初级主线任务1") != 0)
				{
					cm.sendOk("你已经领取过这个礼包了，只能领取一次！");
					cm.dispose();
					return;
				}
				else
				{
					if ((cm.haveItem(4000001, 100)) && (cm.haveItem(4000016, 100)) && (cm.getMeso() >= 1)) 
					{
						cm.sendYesNo("#d你的材料已经收集够了，确定兑换？");
					}
					else if (!cm.haveItem(4000001, 100)) 
					{
						cm.sendOk("你的#v4000001#不够啊，赶紧去收集吧");
						cm.dispose();
					}
					else if (!cm.haveItem(4000001, 100)) 
					{
						cm.sendOk("#d你的#v4000016#不够啊，赶紧去收集吧");
						cm.dispose();
					}
					else if (!cm.getMeso() <= 1) 
					{
						cm.sendOk("你的材料不够啊！");
						cm.dispose();
					}
				}
			}
        else if (status == 2) 
		{
            cm.getPlayer().setPrizeLog("初级主线任务1");//给永久记录
			cm.gainMeso(-1);
            cm.gainItem(4000001, -100);
            cm.gainItem(4000001, -100);
            cm.gainItem(1112904,50,50,50,50,0,0,100,100,0,0,0,0,0,0); //星星环绕戒指
			cm.gainDY(100000);
			cm.gainMeso(10000000);
			cm.gainItem(4001126,1000)
			cm.gainItem(2000005,999)
			cm.gainItem(5150040,20)
			cm.gainItem(2022336,5)
			cm.gainItem(4000435,5)
			cm.getChar().gainPGSXDJ(10000);		
			cm.喇叭(3,"【新手进阶礼包】 恭喜玩家"+cm.getPlayer().getName()+"领取了新手进阶礼包！还没领取的赶紧去领吧！ [拍卖-新手学院-新手礼包]");
			cm.ShowWZEffect("Effect/BasicEff.img/SkillBook/Success/0"); //成功
			cm.changeMusic("BgmEventEU.img/Anniv1"); 
			cm.给指定地图发公告(cm.当前地图ID(),"【新手进阶礼包】 恭喜玩家"+cm.getPlayer().getName()+"领取了新手进阶礼包",5120009);

			cm.dispose();
		}
}
}