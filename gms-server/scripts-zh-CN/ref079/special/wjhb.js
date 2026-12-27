/*
 * gm开启红包功能，手速快的前10名领取物品。
 * 更新时间：2016年1月13日 20:27:18
 * 更新内容：
 * 玩家也可发放
 */


var LuckyMoney = 0;
var LuckMoneyType = 0;
var monArr = new Array();
//        id,luckmoneytype,LuckyMoney,AllowPeople,used
/*
 * 0 - 金币
 * 1 - 点券
 * 2 -  抵用券
 * 3 - 现金
 * 其它 - 物品id（默认数量为1个，你可以弄成礼包道具）
 */
var status = -1;

function action(mode, type, selection) {
    if (status >= 0 && mode == 0) {
        cm.sendOk("如果您有需要的话可以再来找我哦~");
        cm.dispose();
        return;
    }
    if (mode == 1) {
        status++;
    } else {
        status--;
    }
    if (status == 0) {
        var text = "\r\n #b亲爱的#r" + cm.getPlayer().getName() + "#k,#b欢迎来到#r" + cm.getServerName() + "#k! #b这里是管理员开启红包发放奖励，手速够快的幸运玩家将抢到管理员Gm发放的幸运红包，红包开启后全服有公共提示，请注意查看.\r\n\r\n#b";
        text += "#L0#  我想领取红包！！！\r\n";
        text += "#L2#  我想发放红包！！！\r\n"
        if (cm.getPlayer().isGM()) {
            text += "#L1#  #d[管理员选项]#r管理红包设置。"
        }
        cm.sendSimple(text);
    } else if (status == 1) {
        if (selection == 0) {//领取管理员发布的红包
            status = 5;
            var text = findLuckeyMoney(0);
            if (text == "你想做什么呢？\r\n#r") {
                cm.sendOk("#r目前红包已经被抢完，请期待下一次红包开启吧~");
                cm.dispose();
                return;
            }
            cm.sendSimple(text);
        } else if (selection == 1) {//管理红包设置
            cm.sendSimple("你想做什么呢？\r\n#b#L0# 生成一个红包数据 \r\n#L1# 管理目前的红包。");
        } else if (selection == 2) {
            cm.sendSimple("你想做什么呢？？\r\n#b#L0# 发放红包！！！");
        }
    } else if (status == 2) {
        if (selection == 0) {//生成一个红包
            /*
             * 0 - 金币
             * 1 - 点券
             * 2 -  抵用券
             * 3 - 现金
             * 其它 - 物品id（默认数量为1个，你可以弄成礼包道具）
             */
            cm.sendSimple("请选择你想要生成红包的类型！#b\r\n#L0# 金币 #L1# 点券 #L2# 抵用 ");
        } else if (selection == 1) {//管理目前的红包
            //TODO
            status = 6;
            var text = findLuckeyMoney(1);
            if (text == "你想做什么呢？\r\n#r") {
                cm.sendOk("#r暂时没有红包数据。");
                cm.dispose();
                return;
            }
            cm.sendSimple(findLuckeyMoney(1));
        }
    } else if (status == 3) {
        switch (selection) {
            case 0://金币
                cm.sendGetNumber("请输入您想要输入的金币数量，注意是每个人可以领取到的数量！", 0, 0, 2100000000);
                break;
            case 1://点券
                cm.sendGetNumber("请输入您想要输入的点券数量，注意是每个人可以领取到的数量", 0, 0, 10000);
                break;
            case 2://抵用
                cm.sendGetNumber("请输入您想要输入的抵用数量，注意是每个人可以领取到的数量", 0, 0, 10000000);
                break;
            case 3://现金
                cm.sendGetNumber("请输入您想要输入的现金数量", 0, 0, 100);
                break;
            case 4://道具
                cm.sendGetNumber("请输入道具ID", 0, 0, 9999999);
                break;
        }
        LuckMoneyType = selection; //记录红包内礼物的类别
    } else if (status == 4) {
        LuckyMoney = selection;
        cm.sendGetNumber("请输入该红包最大可供几人领取（1人只能领取一次）", 0, 0, 999);
    } else if (status == 5) {
        if (cm.getPlayer().isGM()) {//管理员的话就不用扣除道具了，直接发放！！
            setLuckeyMoney(LuckMoneyType, LuckyMoney, selection);
            cm.sendOk("生成红包数据成功！！");
	    cm.getMap().startMapEffect("『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 开启了限量抢红包活动。赶紧抓紧时间抢吧。", 5120012);
            cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 开启了限量抢红包活动。赶紧抓紧时间抢吧。");
            cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 开启了限量抢红包活动。赶紧抓紧时间抢吧。");
            cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 开启了限量抢红包活动。赶紧抓紧时间抢吧。");
            cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 开启了限量抢红包活动。赶紧抓紧时间抢吧。");
            cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 开启了限量抢红包活动。赶紧抓紧时间抢吧。");
            //cm.dispose();
        } else {
            switch (LuckMoneyType) {
                case 0://金币
                    if (cm.getMeso() >= LuckyMoney * selection) {
                        setLuckeyMoney(LuckMoneyType, LuckyMoney, selection);
                        cm.sendOk("生成红包数据成功！！");
                        cm.gainMeso(-LuckyMoney * selection);
	    cm.getMap().startMapEffect("『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 开启了限量抢红包活动。赶紧抓紧时间抢吧。", 5120012);
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                    } else {
                        cm.sendOk("对不起，你的金币不足！！\r\n需要" + LuckyMoney * selection + "金币！！");
                    }
                    break;
                case 1://点券
                    if (cm.getPlayer().getCSPoints(1) >= LuckyMoney * selection) {
                        setLuckeyMoney(LuckMoneyType, LuckyMoney, selection);
                        cm.sendOk("生成红包数据成功！！");
                        // cm.gainMeso(-LuckyMoney);
                        cm.gainNX(1,-LuckyMoney * selection);
	    cm.getMap().startMapEffect("『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 开启了限量抢红包活动。赶紧抓紧时间抢吧。", 5120012);
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                    } else {
                        cm.sendOk("对不起，你的点券不足。\r\n需要" + LuckyMoney * selection + "点券！！");
                    }
                    break;
                case 2://抵用
                    if (cm.getPlayer().getCSPoints(2) >= LuckyMoney) {
                        setLuckeyMoney(LuckMoneyType, LuckyMoney, selection);
                        cm.sendOk("生成红包数据成功！！");
                        // cm.gainMeso(-LuckyMoney);
                        cm.gainNX(2, -LuckyMoney * selection);
	    cm.getMap().startMapEffect("『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 开启了限量抢红包活动。赶紧抓紧时间抢吧。", 5120012);
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                    } else {
                        cm.sendOk("对不起，你的抵用券不足。\r\n需要" + LuckyMoney * selection + "抵用券！");
                    }
                    break;
                case 3://现金
                    cm.sendGetNumber("请输入您想要输入的现金数量", 0, 0, 100);
                    break;
                case 4://道具
                    if (cm.haveItem(LuckyMoney, selection)) {
                        setLuckeyMoney(LuckMoneyType, LuckyMoney, selection);
                        cm.sendOk("生成红包数据成功！！");
                        // cm.gainMeso(-LuckyMoney);
                        cm.gainItem(LuckyMoney, -selection);
	    cm.getMap().startMapEffect("『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 开启了限量抢红包活动。赶紧抓紧时间抢吧。", 5120012);
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                        cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "哇塞， " + cm.getChar().getName() + " 发放了一个红包。赶紧抓紧时间抢吧。");
                    } else {
                        cm.sendOk("对不起，你的道具数量不足。\r\n需要" + selection + "个#t" + LuckyMoney + "#！");
                    }
                    break;
            }
        }
        //LuckeyMoneyType红包类别，LuckeyMoney红包总额，selection最大领取人数
        status = -1;
    } else if (status == 6) {
        getLuckeyMoney(selection);
        cm.dispose();
    } else if (status == 7) {
        delMoney(monArr[selection]);
        cm.sendNext("删除数据成功！");
        status = -1;
    }
}
function getLuckeyMoney(which) {
    if (cm.getPQLog("红包" + monArr[which]) >= 1) {
        cm.sendOk("对不起，一个红包每个角色只能领取一次。");
        cm.dispose();
        return;
    }
    var getMoney = cm.getConnection().prepareStatement("SELECT * FROM LuckMoneyData where id =" + monArr[which] + " and  used < AllowPeople").executeQuery();
    //TODO 再次判断是否已经领取
    var ii = cm.getItemInfo();
    cm.getPlayer().dropMessage(-1, monArr[which]);
    while (getMoney.next()) {
        switch (parseInt(getMoney.getString("luckmoneytype"))) {
            case 0://金币
                cm.gainMeso(parseInt(getMoney.getString("LuckyMoney")));
                cm.sendOk("领取成功啦！！！");
                cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "玩家 " + cm.getChar().getName() + " 领取了管理员发放的 " + parseInt(getMoney.getString("LuckyMoney")) + " 金币红包。");
                break;
            case 1://点券
                cm.gainNX(1, parseInt(getMoney.getString("LuckyMoney")));
                cm.sendOk("领取成功啦！！！");
                cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "玩家 " + cm.getChar().getName() + " 领取了管理员发放的 " + parseInt(getMoney.getString("LuckyMoney")) + " 点卷红包。");
                break;
            case 2://抵用
                cm.gainNX(2, parseInt(getMoney.getString("LuckyMoney")));
                cm.sendOk("领取成功啦！！！");
                cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "玩家 " + cm.getChar().getName() + " 领取了管理员发放的 " + parseInt(getMoney.getString("LuckyMoney")) + " 抵用卷红包。");
                break;
            case 3://现金
                cm.addHyPay(-parseInt(getMoney.getString("LuckyMoney")));
                cm.sendOk("领取成功啦！！！");
                cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "玩家 " + cm.getChar().getName() + " 领取了管理员发放的 " + parseInt(getMoney.getString("LuckyMoney")) + " 现金红包。");
                break;
            case 4://道具
                cm.gainItem(parseInt(getMoney.getString("LuckyMoney")), 1);
                cm.sendOk("领取成功啦！！！");
                cm.worldSpouseMessage(0x0F, "『拼手速红包』" + " : " + "玩家 " + cm.getChar().getName() + " 领取了管理员发放的 " + ii.getName(parseInt(getMoney.getString("LuckyMoney"))) + " 道具红包。");
                break;
        }
        iUsed(monArr[which], parseInt(getMoney.getString("used")) + 1);
        cm.setPQLog("红包" + monArr[which]);
    }
}

function iUsed(uid, times) {
    var usedpp = cm.getConnection().prepareStatement("update LuckMoneyData set used = ? where id =" + uid);
    usedpp.setString(1, times);
    usedpp.executeUpdate();
    usedpp.close();
}
function findLuckeyMoney(index) {
    var getMoney;
    if (index == 0) {//0显示可用， 1显示所有
        getMoney = cm.getConnection().prepareStatement("SELECT * FROM LuckMoneyData where used < AllowPeople").executeQuery();
    } else if (index == 1) {
        getMoney = cm.getConnection().prepareStatement("SELECT * FROM LuckMoneyData").executeQuery();
    }
    var text = "你想做什么呢？\r\n#r";
    var i = 0;
    while (getMoney.next()) {
        text += "#L" + i + "# 第" + (i + 1) + "个神秘哒红包!\r\n";
        monArr.push(getMoney.getString("id"));
        i++;
    }
    getMoney.close();
    return text;
}

function setLuckeyMoney(monType, monNumber, monMax) {
    var inserLuckeyMoney = cm.getConnection().prepareStatement("INSERT INTO LuckMoneyData(id, luckmoneytype, LuckyMoney, AllowPeople, used) value(?,?,?,?,?)");
    inserLuckeyMoney.setString(1, null);
    inserLuckeyMoney.setString(2, monType);
    inserLuckeyMoney.setString(3, monNumber);
    inserLuckeyMoney.setString(4, monMax);
    inserLuckeyMoney.setString(5, 0);
    inserLuckeyMoney.executeUpdate();
    inserLuckeyMoney.close();
}

function delMoney(uid) {
    var delectData = cm.getConnection().prepareStatement("delete from LuckMoneyData where id = " + uid + "");
    delectData.executeUpdate(); //删除数据
    delectData.close();

}