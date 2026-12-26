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

import org.gms.client.CannoneerSkillUse;
import org.gms.client.Client;
import org.gms.client.HexaSkillUse;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.VSkillUse;
import org.gms.server.StatEffect;
import org.gms.constants.skills.Bishop;
import org.gms.constants.skills.Bowmaster;
import org.gms.constants.skills.Brawler;
import org.gms.constants.skills.ChiefBandit;
import org.gms.constants.skills.Corsair;
import org.gms.constants.skills.DarkKnight;
import org.gms.constants.skills.Evan;
import org.gms.constants.skills.FPArchMage;
import org.gms.constants.skills.FPMage;
import org.gms.constants.skills.Gunslinger;
import org.gms.constants.skills.Hero;
import org.gms.constants.skills.ILArchMage;
import org.gms.constants.skills.Marksman;
import org.gms.constants.skills.NightWalker;
import org.gms.constants.skills.Paladin;
import org.gms.constants.skills.ThunderBreaker;
import org.gms.constants.skills.WindArcher;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.util.PacketCreator;

public final class SkillEffectHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(SkillEffectHandler.class);

    @Override
    public void handlePacket(InPacket p, Client c) {
        int skillId = p.readInt();
        int level = p.readByte();
        byte flags = p.readByte();
        int speed = p.readByte();
        byte aids = p.readByte();//Mmmk
        switch (skillId) {
            case FPMage.EXPLOSION:
            case FPArchMage.BIG_BANG:
            case ILArchMage.BIG_BANG:
            case Bishop.BIG_BANG:
            case Bowmaster.HURRICANE:
            case Marksman.PIERCING_ARROW:
            case ChiefBandit.CHAKRA:
            case Brawler.CORKSCREW_BLOW:
            case Gunslinger.GRENADE:
            case Corsair.RAPID_FIRE:
            case WindArcher.HURRICANE:
            case NightWalker.POISON_BOMB:
            case ThunderBreaker.CORKSCREW_BLOW:
            case Paladin.MONSTER_MAGNET:
            case DarkKnight.MONSTER_MAGNET:
            case Hero.MONSTER_MAGNET:
            case Evan.FIRE_BREATH:
            case Evan.ICE_BREATH:
                c.getPlayer().getMap().broadcastMessage(c.getPlayer(), PacketCreator.skillEffect(c.getPlayer(), skillId, level, flags, speed, aids), false);
                return;
            default:
                if (Skill.isVSkill(skillId)) {
                    // 仅起手通知。XY 由攻击包或支付成功的 SPECIAL_MOVE 统一播出五转特效。
                    if (!VSkillUse.isFifthJob(skillId)) {
                        handleVSkillEffect(c, skillId, level, flags, speed, aids);
                    }
                    return;
                }
                log.warn("Chr {} entered SkillEffectHandler without being handled using {}", c.getPlayer(), skillId);
                return;
        }
    }

    private void handleVSkillEffect(Client c, int skillId, int level, byte flags, int speed, byte aids) {
        var player = c.getPlayer();
        Skill skill = SkillFactory.getSkill(skillId);
        if (HexaSkillUse.isActive(skillId)) {
            // 起手广播和实际效果必须使用同一份服务端有效等级。
            level = CannoneerSkillUse.handles(skillId) ? CannoneerSkillUse.level(player, skill, true)
                    : HexaSkillUse.level(player, skill);
            if (level == 0) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
        }
        log.info("[VSkill] 释放路由 skillId={} level={} chr={} 6转={}",
                skillId, level, player.getName(),
                org.gms.constants.HexaMatrixConstants.isSixthJobSkill(skillId));

        // 1) 通用技能效果广播（老技能同款包，零回归）
        player.getMap().broadcastMessage(player, PacketCreator.skillEffect(player, skillId, level, flags, speed, aids), false);
        // 2) showEffect_SkillUse（197 EffectOpcode.showSkillEffect=1）
        player.getMap().broadcastMessage(player,
                PacketCreator.showEffect_SkillUse(player.getId(), skillId, player.getLevel(), level, aids), false);

        // 起手只负责表现。主动六转和火炮手的费用与效果由攻击或特殊技能请求结算。
        if (HexaSkillUse.isActive(skillId) || CannoneerSkillUse.handles(skillId)) return;
        // 保留现有 HEXA 释放逻辑。
        if (skill == null) {
            log.warn("[VSkill] skillId={} 无 Skill 对象（WZ 未加载/空壳），跳过效果应用", skillId);
            return;
        }
        int effectLevel = level > 0 ? level : player.getSkillLevel(skillId);
        if (effectLevel <= 0 || effectLevel > skill.getMaxLevel()) {
            log.warn("[VSkill] skillId={} 等级异常 level={} maxLevel={}，跳过效果应用", skillId, effectLevel, skill.getMaxLevel());
            return;
        }
        StatEffect effect = skill.getEffect(effectLevel);
        if (effect != null) {
            effect.applyTo(player); // buff/被动通用应用；damage 类技能 applyTo 为 no-op 或常规处理
        }
    }
}
