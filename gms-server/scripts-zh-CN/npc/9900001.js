/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

/**
 * @description 拍卖行中心脚本
 */
var OldTitle ="\t\t\t\t\t#e欢迎来到#rBeiDou#k脚本中心#n\t\t\t\t\r\n";
var status = -1;
var i = 0;
function start() {
    // 2026-12-02 修正：脚本引擎按 Client 缓存(Client.java:130)，同一次登录内二次打开
    // 时 status 残留上次的值，导致 action 走错分支、只显示局部菜单(GM区)/滚动条错位。
    // 每次打开强制从 -1 起，action(1,0,0) 后 status=0 显示完整主菜单。
    status = -1;
    i = 0;
    action(1, 0, 0)
}

function action(mode, type, selection) {
    if (mode === 1) {
        status++;
    } else if (mode === -1) {
        status--;
    } else {
        cm.dispose();
        return;
    }

    if (status === 0) {
		let text = OldTitle;
        text += "当前点券：" + cm.getPlayer().getCashShop().getCash(1) + "\r\n";
        text += "当前抵用券：" + cm.getPlayer().getCashShop().getCash(2) + "\r\n";
        text += "当前信用券：" + cm.getPlayer().getCashShop().getCash(4) + "\r\n";
		text += "当前金币：" + cm.getPlayer().getMeso() + "\r\n";
        text += " \r\n\r\n";
		text += "#L3#传送自由#l \t #L69#快速转职#l \t #L70#学习技能#l\r\n";
		text += "#L71#超级传送#l \t #L4#爆率一览#l \t #L2#在线奖励#l\r\n";
        text += "#L0#新人福利#l \t #L1#每日签到#l  \t #L72#转世重生#l\r\n";
		text += "#L5#野外BOSS刷新#l \t #L76#匠人街与首领追货#l\r\n";
        if (cm.getPlayer().isGM()) text += "#L6#高版本首领测试#l\r\n";
		text += "#L73#宠物购买#l \t #L74#坐骑购买#l\r\n"; // 2026-12-02 新增
		text += "#L75#079MAX4脚本中心#l\r\n"; // 2026-12-24 移植主菜单入口
		// text += "#L999#测试脚本>>>未上线#l \t \r\n";
        if (cm.getPlayer().isGM()) {
            text += "\r\n\r\n";
            text += "\t\t\t\t#r=====以下内容仅GM可见=====\r\n";
            text += "#L61#超级传送#l \t #L62#超级商店#l \t #L63#整容集合#l\r\n\r\n";
			text += "#L64#UI查询#l \t #L65#一键删除道具#l \t #L66#一键刷道具#l\r\n\r\n";
			text += "#L67#有状态脚本示例#l \t #L68#NextLevel脚本示例#l";
        }
        cm.sendSimple(text);
    } else if (status === 1) {
        doSelect(selection);
    } else {
        cm.dispose();
    }
}

function doSelect(selection) {
    switch (selection) {
        // 非GM功能
		case 999:
            openNpc("测试脚本");
            break;
        case 69:
            openNpc("快速转职");
            break;
        case 70:
            openNpc("技能学习");
            break;
        case 71:
            openNpc("万能传送");
            break;
        case 72:
            openNpc("转世重生");
            break;
        case 0:
            openNpc("新人福利");
            break;
        case 1:
            openNpc("每日签到");
            break;
        case 2:
            openNpc("在线奖励_nextlevel");
            break;
        case 3:
            cm.getPlayer().saveLocation("FREE_MARKET");
            cm.warp(910000000, "out00");
            break;
        case 4:
            openNpc("当前地图掉落");
            break;
        case 5:
            openNpc("AreaBossRefresh");
            break;
        case 76:
            cm.dispose();
            cm.openNpc(9031000);
            break;
        case 6:
            if (!cm.getPlayer().isGM()) { cm.dispose(); break; }
            openNpc("HighVersionBoss");
            break;
        // 2026-12-02 新增：宠物/坐骑购买（显示道具图标）
        case 73:
            openNpc("宠物购买");
            break;
        case 74:
            openNpc("坐骑购买");
            break;
        case 75:
            openNpc("拍卖功能");
            break;
        // GM功能
        case 61:
            openNpc("万能传送");
            break;
        case 62:
            cm.dispose();
            cm.openShopNPC(9900001);
            cm.dispose();
            break;
        case 63:
            openNpc("Salon");
            break;
        case 64:
            openNpc("UI查询");
            break;	
        case 65:
            openNpc("一键删除道具");
            break;
        case 66:
            openNpc("一键刷道具");
            break;
        case 67:
            openNpc("Example1")
            break;
        case 68:
            openNpc("Example2")
            break;


        default:
            cm.sendOk("该功能暂不支持，敬请期待！");
            cm.dispose();
    }
}

function openNpc(scriptName) {
    cm.dispose();
    cm.openNpc(9900001, scriptName);
}
