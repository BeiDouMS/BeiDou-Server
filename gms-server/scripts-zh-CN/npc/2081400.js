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
/*
 *@Author:  Moogra
 *@NPC:     4th Job Thief Advancement NPC
 *@Purpose: Handles 4th job.
 */

var pendingJob = null;

function start() {
    pendingJob = null;
    var job = cm.getJobId();

    // 双刀独立晋升，不套用飞侠的 6934 考验，也不对已经四转的 434 加一。
    if (job >= 430 && job <= 434) {
        if (job == 433 && cm.getLevel() >= 120) {
            pendingJob = job;
            cm.sendYesNo("你准备好晋升为#b暗影双刀#k了吗？");
            return;
        }
        if (job == 434) {
            cm.sendOk("你已经完成了暗影双刀的晋升。");
        } else if (job == 433) {
            cm.sendOk("达到 #b120 级#k后再来找我。");
        } else if (job == 432) {
            cm.sendOk("达到 #b70 级#k后，请先去冰峰雪域找#b#p2020011##k晋升为血刀。");
        } else {
            cm.sendOk("请先找#b#p1056000##k完成二转阶段的修炼。");
        }
        cm.dispose();
        return;
    }

    if (cm.getLevel() < 120 || (job != 411 && job != 421 && job != 412 && job != 422)) {
        cm.sendOk("请不要现在打扰我，我正在集中精力。");
    } else if (!cm.isQuestCompleted(6934)) {
        cm.sendOk("你还没有通过我的考验。在你通过考验之前，我无法提升你的等级。");
    } else {
        pendingJob = job;
        if (job == 411 || job == 421) {
            cm.sendYesNo("你通过了我的测试，做得非常出色。你准备好晋升到第四职业了吗？");
        } else {
            cm.sendSimple("如果必要的话，我可以教你你职业的技能。\r\n#b#L0#教我我的职业技能。#l");
        }
        return;
    }
    cm.dispose();
}

function action(mode, type, selection) {
    var job = pendingJob;
    pendingJob = null;
    if (mode != 1 || job == null || cm.getJobId() != job || cm.getLevel() < 120) {
        cm.dispose();
        return;
    }

    if (job == 433) {
        if (type == 1) {
            cm.changeJobById(434);
            cm.sendOk(cm.getJobId() == 434 ? "从今往后，你是#b暗影双刀#k。" : "转职未完成，请重新和我对话。");
        }
        cm.dispose();
        return;
    }

    if (!cm.isQuestCompleted(6934)) {
        cm.dispose();
        return;
    }
    if (type == 1 && (job == 411 || job == 421)) {
        if (cm.canHold(2280003, 1)) {
            cm.changeJobById(job + 1);
            if (cm.getJobId() == 412) {
                cm.teachSkill(4120002, 0, 10, -1);
                cm.teachSkill(4120005, 0, 10, -1);
                cm.teachSkill(4121006, 0, 10, -1);
            } else if (cm.getJobId() == 422) {
                cm.teachSkill(4220002, 0, 10, -1);
                cm.teachSkill(4220005, 0, 10, -1);
                cm.teachSkill(4221007, 0, 10, -1);
            }
            cm.gainItem(2280003, 1);
        } else {
            cm.sendOk("请在#b使用#k的物品栏中留出一个空位，以便接收技能书。");
        }
    } else if (type == 4 && selection == 0 && (job == 412 || job == 422)) {
        var skills = job == 412 ? [4121008, 4121004] : [4221004, 4221001];
        for (var i = 0; i < skills.length; i++) {
            if (cm.getPlayer().getSkillLevel(skills[i]) == 0) {
                cm.teachSkill(skills[i], 0, 10, -1);
            }
        }
        cm.sendOk("事情已经完成。现在离开我。");
    }
    cm.dispose();
}
