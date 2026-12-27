/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc> 
                       Matthias Butz <matze@odinms.de>
                       Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License version 3
    as published by the Free Software Foundation. You may not use, modify
    or distribute this program under any other version of the
    GNU Affero General Public License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/
/*
 *
 *@author Ronan
 */

var status = 0;
var expedition;
var expedMembers;
var player;
var em;
const ExpeditionType = Java.type('org.gms.server.expeditions.ExpeditionType');
var exped;
var eventName;
var selectedRun;
// 副本键必须和 BalrogBattle 的 setup 一致，不能拼接本地化显示名。
var instancePrefix = "Balrog";
var expedName = "巨魔蝙蝠怪";
var expedBoss = "巨魔蝙蝠怪";
var expedMap = "蝙蝠怪之墓";

var list = "你想做什么？#b\r\n\r\n#L1#查看当前远征队成员#l\r\n#L2#开始战斗！#l\r\n#L3#退出远征队#l";

function start() {
    // Return directly to the player's registered run. Never join the other queue implicitly.
    var player = cm.getPlayer();
    var normal = cm.getExpedition(ExpeditionType.BALROG_NORMAL);
    var easy = cm.getExpedition(ExpeditionType.BALROG_EASY);
    if (normal != null && normal.contains(player)) return action(1, 0, 1);
    if (easy != null && easy.contains(player)) return action(1, 0, 2);
    cm.sendSimple("#e巨魔蝙蝠怪 · 选择远征难度#n\r\n\r\n#b#L1#普通#l\r\n#L2#简单#l#k");
}

function action(mode, type, selection) {

    if (mode <= 0) {
        cm.dispose();
        return;
    }
    player = cm.getPlayer();
    if (exped == null) {
        if (selection != 1 && selection != 2) {
            cm.dispose();
            return;
        }
        var easy = selection == 2;
        exped = easy ? ExpeditionType.BALROG_EASY : ExpeditionType.BALROG_NORMAL;
        eventName = easy ? "BalrogBattle_Easy" : "BalrogBattle";
        instancePrefix = easy ? "BalrogEasy" : "Balrog";
        expedName += easy ? " (简单)" : " (普通)";
        expedBoss = expedName;
    }
    expedition = cm.getExpedition(exped);
    em = cm.getEventManager(eventName);
    if (em == null || em.getName() != eventName) {
        cm.sendOk("远征暂不可用，请稍后再试。");
        cm.dispose();
        return;
    }
    if (status == 0 || status == 1) {
        var other = cm.getExpedition(exped == ExpeditionType.BALROG_NORMAL
            ? ExpeditionType.BALROG_EASY : ExpeditionType.BALROG_NORMAL);
        if (other != null && other.contains(player)) {
            cm.dispose();
            return;
        }
    }
    if (status == 0) selectedRun = expedition;
    if (status == 2 || status == 4 || status == 6) {
        if (expedition == null || expedition != selectedRun || !expedition.isLeader(player)
                || !expedition.isRegistering()) {
            cm.sendOk("远征队信息已经变更，请重新报名。");
            cm.dispose();
            return;
        }
    }
    if (status == 0) {
        if (player.getLevel() < exped.getMinLevel() || player.getLevel() > exped.getMaxLevel()) { //Don't fit requirement, thanks Conrad
            cm.sendOk("您不符合与" + expedBoss + "战斗的条件！");
            cm.dispose();
        } else if (expedition == null) { //Start an expedition
            cm.sendSimple("#e#b<远征：" + expedName + ">\r\n#k#n" + em.getProperty("party") + "\r\n\r\n你想组建一个团队来挑战 #r" + expedBoss + "#k 吗？\r\n#b#L1#让我们开始吧！#l\r\n\#L2#不，我想再等一会儿...#l\r\n\#L3#我想了解一下这次远征的信息...#l");
            status = 1;
        } else if (expedition.isLeader(player) && expedition.isRegistering()) {
            cm.sendSimple(list);
            status = 2;
        } else if (expedition.isRegistering()) { //If the expedition is registering
            if (expedition.contains(player)) { //If you're in it but it hasn't started, be patient
                cm.sendOk("你已经注册了这次远征。请等待 #r" + expedition.getLeader().getName() + "#k 开始。");
                cm.dispose();
            } else { //If you aren't in it, you're going to get added
                cm.sendOk(expedition.addMember(cm.getPlayer()));
                cm.dispose();
            }
        } else if (expedition.isInProgress()) { //Only if the expedition is in progress
            if (expedition.contains(player)) { //If you're registered, warp you in
                var eim = em.getInstance(instancePrefix + player.getClient().getChannel());
                if (eim != null && !eim.isEventCleared() && eim.getTimeLeft() > 0
                        && player.isAlive() && player.getEventInstance() == null
                        && expedition.getLeader() != null && eim.getLeaderId() == expedition.getLeader().getId()
                        && eim.getIntProperty("admitted_" + player.getId()) == 1
                        && eim.getIntProperty("canJoin") == 1) {
                    eim.registerPlayer(player);
                } else {
                    cm.sendOk("当前场次无法重新进入。只有曾经入场的队员可在战斗结束前返回。");
                }

                cm.dispose();
            } else { //If you're not in by now, tough luck
                cm.sendOk("另一支探险队已经主动挑战了" + expedBoss + "，让我们为这些勇敢的灵魂祈祷吧。");
                cm.dispose();
            }
        }
    } else if (status == 1) {
        if (selection == 1) {
            expedition = cm.getExpedition(exped);
            if (expedition != null) {
                cm.sendOk("有人已经主动成为了远征队的领袖。试着加入他们吧！");
                cm.dispose();
                return;
            }

            var res = cm.createExpedition(exped);
            if (res == 0) {
                cm.sendOk("#r" + expedBoss + " 远征#k 已经创建。\r\n\r\n再次与我交谈，查看当前队伍，或开始战斗！");
            } else if (res > 0) {
                cm.sendOk("抱歉，您已经达到了此次远征的尝试配额！请另选他日再试……");
            } else {
                cm.sendOk("在开始远征时发生了意外错误，请稍后重试。");
            }

            cm.dispose();

        } else if (selection == 2) {
            cm.sendOk("当然，并非每个人都能挑战" + expedBoss + "。");
            cm.dispose();

        } else {
            cm.sendOk("开战一分钟后另一只爪才会出现。先击破双爪解除封印，然后击败本体。只有入过场的队员能在战斗结束前返回。");
            cm.dispose();
        }
    } else if (status == 2) {
        if (selection == 1) {
            if (expedition == null) {
                cm.sendOk("无法加载远征。");
                cm.dispose();
                return;
            }
            expedMembers = expedition.getMemberList();
            var size = expedMembers.size();
            if (size == 1) {
                cm.sendOk("你是探险队中唯一的成员。");
                cm.dispose();
                return;
            }
            var text = "以下成员组成了你的探险队（点击成员名字可以将其踢出探险队）：\r\n";
            text += "\r\n\t\t1." + expedition.getLeader().getName();
            for (var i = 1; i < size; i++) {
                text += "\r\n#b#L" + (i + 1) + "#" + (i + 1) + ". " + expedMembers.get(i).getValue() + "#l\n";
            }
            cm.sendSimple(text);
            status = 6;
        } else if (selection == 2) {
            var min = exped.getMinSize();
            var size = expedition.getMemberList().size();
            if (size < min) {
                cm.sendOk("你的远征队至少需要有" + min + "名玩家注册。");
                cm.dispose();
                return;
            }

            cm.sendOk("探险队即将出发，你现在将被护送到 #b" + expedMap + "#k。");
            status = 4;
        } else if (selection == 3) {
            const PacketCreator = Java.type('org.gms.util.PacketCreator');
            player.getMap().broadcastMessage(PacketCreator.serverNotice(6, expedition.getLeader().getName() + "探险结束了。"));
            cm.endExpedition(expedition);
            cm.sendOk("这次探险已经结束。有时候最好的策略就是逃跑。");
            cm.dispose();

        }
    } else if (status == 4) {
        if (expedition.getMemberList().size() < exped.getMinSize()) {
            cm.sendOk("队伍人数有变化，请重新确认。");
            cm.dispose();
            return;
        }
        if (em == null) {
            cm.sendOk("事件无法初始化，请在论坛上报告此问题。");
            cm.dispose();
            return;
        }

        em.setProperty("leader", player.getName());
        em.setProperty("channel", player.getClient().getChannel());
        if (!em.startInstance(expedition)) {
            cm.sendOk("开战失败。请确认战场空闲，所有报名者均在本频道入口、存活且有剩余次数。");
            cm.dispose();
            return;
        }

        cm.dispose();

    } else if (status == 6) {
        if (selection >= 2 && selection <= expedMembers.size()) {
            var banned = expedMembers.get(selection - 1);
            expedition.ban(banned);
            cm.sendOk("你已经从远征中禁止了 " + banned.getValue() + "。");
            cm.dispose();
        } else {
            cm.sendSimple(list);
            status = 2;
        }
    }
}
