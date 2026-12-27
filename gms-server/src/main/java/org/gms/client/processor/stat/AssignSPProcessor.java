/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

    Copyleft (L) 2016 - 2019 RonanLana (HeavenMS)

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
package org.gms.client.processor.stat;

import org.gms.client.AranTraining;
import org.gms.client.CannoneerTraining;
import org.gms.client.MercedesTraining;
import org.gms.client.NightWalkerTraining;
import org.gms.client.PathfinderTraining;
import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.Client;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.autoban.AutobanFactory;
import org.gms.constants.game.GameConstants;
import org.gms.constants.skills.Aran;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.util.PacketCreator;

/**
 * @author RonanLana - synchronization of SP transaction modules
 */
public class AssignSPProcessor {
    private static final Logger log = LoggerFactory.getLogger(AssignSPProcessor.class);

    // 洗点卷会分别验证来源与目标。新战神链不能拆掉前置，也不能把专属领取资格退回普通 SP。
    public static boolean canSPAssign(Client c, int skillid) {
        return allowed(c, skillid, true);
    }

    private static boolean allowed(Client c, int skillid, boolean reset) {
        if (AranTraining.derived(skillid) || reset && AranTraining.governs(skillid)) {
            c.sendPacket(PacketCreator.enableActions());
            return false;
        }
        if (skillid == Aran.HIDDEN_FULL_DOUBLE || skillid == Aran.HIDDEN_FULL_TRIPLE || skillid == Aran.HIDDEN_OVER_DOUBLE || skillid == Aran.HIDDEN_OVER_TRIPLE) {
            c.sendPacket(PacketCreator.enableActions());
            return false;
        }

        Character player = c.getPlayer();
        if ((!GameConstants.isPqSkillMap(player.getMapId()) && GameConstants.isPqSkill(skillid)) || (!player.isGM() && GameConstants.isGMSkills(skillid)) || (!GameConstants.isInJobTree(skillid, player.getJob().getId()) && !player.isGM())) {
            AutobanFactory.PACKET_EDIT.alert(player, "tried to packet edit in distributing sp.");
            log.warn("Chr {} tried to use skill {} without it being in their job.", c.getPlayer().getName(), skillid);

            c.disconnect(true, false);
            return false;
        }

        return true;
    }

    public static void SPAssignAction(Client c, int skillid) {
        c.lockClient();
        try {
            if (!allowed(c, skillid, false)) {
                return;
            }

            Character player = c.getPlayer();
            if (skillid == AranTraining.HYPER) {
                AranTraining.claimHyper(player, SkillFactory.getSkill(skillid));
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            int[] books = player.getRemainingSps();
            int debitBook = JobSkillRules.debitBook(player.getJob().getId(),
                    GameConstants.getSkillBook(skillid / 10000), books);
            int remainingSp = debitBook < 0 ? 0 : books[debitBook];
            boolean isBeginnerSkill = false;

            if (skillid % 10000000 > 999 && skillid % 10000000 < 1003) {
                int total = 0;
                for (int i = 0; i < 3; i++) {
                    total += player.getSkillLevel(SkillFactory.getSkill(player.getJobType() * 10000000 + 1000 + i));
                }
                remainingSp = Math.min((player.getLevel() - 1), 6) - total;
                isBeginnerSkill = true;
            }
            Skill skill = SkillFactory.getSkill(skillid);
            if (skill == null) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            boolean cannon = Job.isCannoneer(skillid / 10000);
            if (cannon && !CannoneerTraining.canSpend(0, skillid, player::learnedSkillRank)) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            boolean pathfinder = Job.isPathfinder(skillid / 10000);
            if (pathfinder && !PathfinderTraining.canSpend(0, skillid, player::learnedSkillRank)) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            boolean mercedes = Job.isMercedes(skillid / 10000);
            if (skillid / 10000 == 2002 || mercedes && !MercedesTraining.canSpend(0, skillid, player::learnedSkillRank)) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            boolean night = NightWalkerTraining.governs(skillid);
            if (night && !NightWalkerTraining.canSpend(player.getJob().getId(), 0, skillid, player::learnedSkillRank)) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            boolean aran = AranTraining.governs(skillid);
            if (aran && !AranTraining.requirementsMet(player.getJob().getId(), skillid, player::learnedSkillRank)) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            int curLevel = aran || night || cannon || pathfinder || mercedes
                    ? player.learnedSkillRank(skillid) : player.getSkillLevel(skill);
            int maxLevel = JobSkillRules.learningLimit(skillid, skill.isFourthJob(),
                    skill.getMaxLevel(), player.getMasterLevel(skill));
            if (night || aran) {
                maxLevel = aran ? AranTraining.limit(skillid, skill.getMaxLevel())
                        : NightWalkerTraining.limit(skillid, skill.getMaxLevel());
                if (remainingSp <= 0 || curLevel >= maxLevel || aran && curLevel < 0) {
                    c.sendPacket(PacketCreator.enableActions());
                    return;
                }
            }
            if (remainingSp > 0 && curLevel < maxLevel) {
                if (!isBeginnerSkill) {
                    player.gainSp(-1, debitBook, false);
                } else {
                    player.sendPacket(PacketCreator.enableActions());
                }
                if (skill.getId() == Aran.FULL_SWING) {
                    player.changeSkillLevel(skill, (byte) (curLevel + 1), player.getMasterLevel(skill), player.getSkillExpiration(skill));
                    player.changeSkillLevel(SkillFactory.getSkill(Aran.HIDDEN_FULL_DOUBLE), player.getSkillLevel(skill), player.getMasterLevel(skill), player.getSkillExpiration(skill));
                    player.changeSkillLevel(SkillFactory.getSkill(Aran.HIDDEN_FULL_TRIPLE), player.getSkillLevel(skill), player.getMasterLevel(skill), player.getSkillExpiration(skill));
                } else if (skill.getId() == Aran.OVER_SWING) {
                    player.changeSkillLevel(skill, (byte) (curLevel + 1), player.getMasterLevel(skill), player.getSkillExpiration(skill));
                    player.changeSkillLevel(SkillFactory.getSkill(Aran.HIDDEN_OVER_DOUBLE), player.getSkillLevel(skill), player.getMasterLevel(skill), player.getSkillExpiration(skill));
                    player.changeSkillLevel(SkillFactory.getSkill(Aran.HIDDEN_OVER_TRIPLE), player.getSkillLevel(skill), player.getMasterLevel(skill), player.getSkillExpiration(skill));
                } else {
                    int mastery = skillid / 10000 == 432 ? maxLevel : player.getMasterLevel(skill);
                    if (AranTraining.fixedMastery(skillid) || NightWalkerTraining.fixedMastery(skillid)) mastery = Math.max(mastery, maxLevel);
                    player.changeSkillLevel(skill, (byte) (curLevel + 1), mastery, player.getSkillExpiration(skill));
                    if (cannon) player.refreshCannoneerPassives(0, skillid);
                }
            }
        } finally {
            c.unlockClient();
        }
    }
}
