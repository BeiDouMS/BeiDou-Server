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
package org.gms.net.server.channel.handlers;

import org.gms.service.VCoreEvents;
import org.gms.service.VCoreSpecial;
import org.gms.client.CannoneerSkillUse;
import org.gms.client.CannoneerSlumber;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.client.MercedesSkillUse;
import org.gms.client.MercedesTraining;
import org.gms.client.PathfinderTraining;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.HexaSkillUse;
import org.gms.client.VSkillUse;
import org.gms.config.GameConfig;
import org.gms.constants.skills.Brawler;
import org.gms.constants.skills.Corsair;
import org.gms.constants.skills.DarkKnight;
import org.gms.constants.skills.Hero;
import org.gms.constants.skills.Paladin;
import org.gms.constants.skills.Priest;
import org.gms.constants.skills.SuperGM;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.net.server.Server;
import org.gms.server.BlessedHammer;
import org.gms.server.VSkillCast;
import org.gms.server.StatEffect;
import org.gms.server.life.Monster;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;

import java.awt.*;

import static java.util.concurrent.TimeUnit.SECONDS;

public final class SpecialMoveHandler extends AbstractPacketHandler {

    @Override
    public final void handlePacket(InPacket p, Client c) {
        Character chr = c.getPlayer();
        p.readInt();
        chr.getAutoBanManager().setTimestamp(4, Server.getInstance().getCurrentTimestamp(), 28);
        int skillid = p.readInt();
        // 战神的学习前置与斗气延长均为被动。斗气爆发由服务端满连击触发，旧键位不能主动施放。
        if (skillid == 21100019 || skillid == 21101004 || skillid == 21110016
                || skillid == 21110031 || skillid == 21120064) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        if (skillid == 14001027 || skillid == 14121016) {
            if (p.available() == 1 && p.readByte() == 1 && chr.isAlive()) {
                VSkillCast.toggleBat(chr, skillid == 14001027 ? 1 : 2);
            }
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        // 二段跳只有等级字节，实际位移随后走 MOVE_PLAYER，不接收客户端指定落点。
        if (skillid == MercedesTraining.SPIRIT_JUMP) {
            Skill jump = SkillFactory.getSkill(skillid);
            int rank = MercedesSkillUse.jumpLevel(chr, jump);
            if (rank <= 0 || p.available() != 1 || p.readByte() != rank) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            applyCommonMove(p, c, chr, jump, rank, currentServerTime());
            return;
        }
        // 远程技能只由攻击包结算。未接入的双弩技能也不得走旧版非攻击路径。
        if (skillid == PathfinderTraining.CARDINAL_DELUGE || Job.isMercedes(skillid / 10000)) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        
        /*
        if ((!GameConstants.isPqSkillMap(chr.getMapId()) && GameConstants.isPqSkill(skillid)) || (!chr.isGM() && GameConstants.isGMSkills(skillid)) || (!GameConstants.isInJobTree(skillid, chr.getJob().getId()) && !chr.isGM())) {
        	AutobanFactory.PACKET_EDIT.alert(chr, chr.getName() + " tried to packet edit skills.");
        	FilePrinter.printError(FilePrinter.EXPLOITS + chr.getName() + ".txt", chr.getName() + " tried to use skill " + skillid + " without it being in their job.");
    		c.disconnect(true, false);
            return;
        }
        */

        if (skillid == org.gms.server.HeroOrigin.SLASH || skillid == org.gms.server.HeroOrigin.FINISH) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        Point pos = null;
        int __skillLevel = p.readByte();
        Skill skill = SkillFactory.getSkill(skillid);
        if (skill == null) {
            chr.dropMessage(5, "技能施放失败: 未知技能 " + skillid + "（服务端未加载）");
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        // 轮回碑石专用技能（1021 系）：装备授予、可绑键、无冷却；须在任何冷却处理之前拦截。
        if (org.gms.reincarnation.ReincarnationSupport.tryHandleSkill(c, chr, skillid)) {
            return;
        }
        if (!VSkillUse.isFifthJob(skillid) && VSkillCast.handles(skillid) && !CannoneerSkillUse.handles(skillid)) {
            VSkillCast.use(chr, skillid, currentServerTime());
            return;
        }
        if (VSkillUse.isFifthJob(skillid) || HexaSkillUse.isActive(skillid) || CannoneerSkillUse.handles(skillid)) {
            // 非攻击施放共用预检和成功后记冷却，服务器实际等级优先于客户端显示。
            castFifthMove(p, c, chr, skill, currentServerTime());
            return;
        }
        int skillLevel = chr.getSkillLevel(skill);
        if (skillid % 10000000 == 1010 || skillid % 10000000 == 1011) {
            if (chr.getDojoEnergy() < 10000) { // PE hacking or maybe just lagging
                return;
            }
            skillLevel = 1;
            chr.setDojoEnergy(0);
            c.sendPacket(PacketCreator.getEnergy("energy", chr.getDojoEnergy()));
            c.sendPacket(PacketCreator.serverNotice(5, I18nUtil.getMessage("Dojo.secretSkill.energyReset")));
        }
        if (skillLevel == 0 || skillLevel != __skillLevel) {
            return;
        }

        StatEffect effect = skill.getEffect(skillLevel);
        if (effect.getCooldown() > 0) {
            if (chr.skillIsCooling(skillid)) {
                return;
            } else if (skillid != Corsair.BATTLE_SHIP) {
                int cooldownTime = effect.getCooldown();
                if (StatEffect.isHerosWill(skillid) && GameConfig.getServerBoolean("use_fast_reuse_hero_will")) {
                    cooldownTime /= 60;
                }

                c.sendPacket(PacketCreator.skillCooldown(skillid, cooldownTime));
                chr.addCooldown(skillid, currentServerTime(), SECONDS.toMillis(cooldownTime));
            }
        }
        if (skillid == Hero.MONSTER_MAGNET || skillid == Paladin.MONSTER_MAGNET || skillid == DarkKnight.MONSTER_MAGNET) { // Monster Magnet
            int num = p.readInt();
            for (int i = 0; i < num; i++) {
                int mobOid = p.readInt();
                byte success = p.readByte();
                chr.getMap().broadcastMessage(chr, PacketCreator.catchMonster(mobOid, success), false);
                Monster monster = chr.getMap().getMonsterByOid(mobOid);
                if (monster != null) {
                    if (!monster.isBoss()) {
                        monster.aggroClearDamages();
                        monster.aggroMonsterDamage(chr, 1);

                        // thanks onechord for pointing out Magnet crashing the caster (issue would actually happen upon failing to catch mob)
                        // thanks Conrad for noticing Magnet crashing when trying to pull bosses and fixed mobs
                        monster.aggroSwitchController(chr, true);
                    }
                }
            }
            byte direction = p.readByte();   // thanks MedicOP for pointing some 3rd-party related issues with Magnet
            chr.getMap().broadcastMessage(chr, PacketCreator.showBuffEffect(chr.getId(), skillid, chr.getSkillLevel(skillid), 1, direction), false);
            c.sendPacket(PacketCreator.enableActions());
            return;
        } else if (skillid == Brawler.MP_RECOVERY) {// MP Recovery
            Skill s = SkillFactory.getSkill(skillid);
            StatEffect ef = s.getEffect(chr.getSkillLevel(s));

            int lose = chr.safeAddHP(-1 * (chr.getCurrentMaxHp() / ef.getX()));
            // 修复生命分流技能精度丢失，导致MP不加的问题
            int gain = (int) (-lose * (ef.getY() / 100D));
            chr.addMP(gain);
        } else if (skillid == SuperGM.HEAL_PLUS_DISPEL) {
            p.skip(11);
            chr.getMap().broadcastMessage(chr, PacketCreator.showBuffEffect(chr.getId(), skillid, chr.getSkillLevel(skillid)), false);
        } else if (skillid % 10000000 == 1004) {
            p.readShort();
        }

        if (p.available() == 5) {
            pos = new Point(p.readShort(), p.readShort());
        }
        if (chr.isAlive()) {
            if (skill.getId() != Priest.MYSTIC_DOOR) {
                if (skill.getId() % 10000000 != 1005) {
                    if (skill.getEffect(skillLevel).applyTo(chr, pos)) {
                        if (skillid == 14001005) VSkillCast.batMode(chr);
                        VCoreSpecial.skill(chr);
                    }
                } else {
                    skill.getEffect(skillLevel).applyEchoOfHero(chr);
                }
            } else {
                if (c.tryacquireClient()) {
                    try {
                        if (chr.canDoor()) {
                            chr.cancelMagicDoor();
                            if (skill.getEffect(skillLevel).applyTo(chr, pos)) VCoreSpecial.skill(chr);
                        } else {
                            chr.message("Please wait 5 seconds before casting Mystic Door again.");
                        }
                    } finally {
                        c.releaseClient();
                    }
                }

                c.sendPacket(PacketCreator.enableActions());
            }
        } else {
            c.sendPacket(PacketCreator.enableActions());
        }
    }

    static void castFifthMove(InPacket p, Client c, Character chr, Skill skill, long now) {
        int skillid = skill.getId();
        if (VSkillCast.handles(skillid)) {
            if (skillid == 400031006 && p.available() == 5) {
                Point aim = new Point(p.readShort(), p.readShort());
                if (p.readByte() == 0) VSkillCast.aim(chr, now, aim);
                else c.sendPacket(PacketCreator.enableActions());
                return;
            }
            int vertical = 0;
            if ((skillid == 400041095 || skillid == 400011004 || skillid == 400021004
                    || skillid == 400031003 || skillid == 400021042)
                    && p.available() == 5 && p.readShort() == 0) {
                short key = p.readShort();
                if (p.readByte() == 0 && (key == -1 || key == 1 && skillid != 400041095)) vertical = key;
            }
            VSkillCast.use(chr, skillid, now, vertical);
            return;
        }
        if (BlessedHammer.handles(skillid)) {
            BlessedHammer.use(chr, skillid, now);
            return;
        }
        int skillLevel = CannoneerSkillUse.handles(skillid) ? CannoneerSkillUse.level(chr, skill, false)
                : HexaSkillUse.isActive(skillid) ? HexaSkillUse.level(chr, skill) : VSkillUse.level(chr, skill);
        applyCommonMove(p, c, chr, skill, skillLevel, now);
    }

    private static void applyCommonMove(InPacket p, Client c, Character chr, Skill skill, int skillLevel, long now) {
        int skillid = skill.getId();
        // 恶魔爆炸和空间斩的消耗与攻击绑定，不能通过非攻击施放包触发。
        if (skillid == 400011038 || skillid == 400011027 || CannoneerSkillUse.ranged(skillid)
                || skillLevel <= 0 || chr.skillIsCooling(skillid)) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        StatEffect effect = skill.getEffect(skillLevel);
        if (effect == null || !effect.canPayVSkillCost(chr)) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        Point pos = p.available() == 5 ? new Point(p.readShort(), p.readShort()) : null;
        if (CannoneerSkillUse.summon(skillid)) {
            if (pos == null || !chr.isAlive() || chr.isChangingMaps() || effect.getDuration() <= 0
                    || org.gms.server.maps.FieldLimit.SUMMON.check(chr.getMap().getFieldLimit())) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            // 四种召唤均从本人位置出现，坐标只作封包格式检查，不授权任意落点。
            pos = new Point(chr.getPosition());
        }
        if (!effect.applyTo(chr, pos)) {
            return;
        }
        if (skillid == CannoneerSlumber.SKILL) {
            boolean enabled = chr.cannonSlumber().toggle();
            c.sendPacket(PacketCreator.serverNotice(5, CannoneerSlumber.notice(c.getLanguage(), enabled)));
        }
        if (skillid == 5311016 || skillid == 5321006 || skillid == 5321053) {
            org.gms.server.VSkillAuras.cannonSupport(chr, effect);
        }
        if (effect.getCooldown() > 0) {
            c.sendPacket(PacketCreator.skillCooldown(skillid, effect.getCooldown()));
            chr.addCooldown(skillid, now, SECONDS.toMillis(effect.getCooldown()));
        }
        // XY 本人已经播放。common 无旧版 statups，成功后给同图其他角色一次施放特效。
        chr.getMap().broadcastMessage(chr, PacketCreator.showEffect_SkillUse(chr.getId(), skillid,
                chr.getLevel(), skillLevel, (byte) (chr.isFacingLeft() ? 1 : 0)), false);
        VCoreEvents.skill(chr);
    }
}
