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

import org.gms.service.VCoreSpecial;
import org.gms.client.BuffStat;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.client.status.MonsterStatus;
import org.gms.client.status.MonsterStatusEffect;
import org.gms.config.GameConfig;
import org.gms.constants.id.MapId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.constants.skills.Aran;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.server.StatEffect;
import org.gms.server.VSkillCast;
import org.gms.server.life.LifeFactory.loseItem;
import org.gms.server.life.MobAttackInfo;
import org.gms.server.life.MobAttackInfoFactory;
import org.gms.server.life.MobSkill;
import org.gms.server.life.MobSkillFactory;
import org.gms.server.life.MobSkillType;
import org.gms.server.life.Monster;
import org.gms.server.weather.WeatherElementDamage;
import org.gms.server.weather.WeatherMapVisibility;
import org.gms.server.maps.MapObject;
import org.gms.server.maps.MapleMap;
import org.gms.util.PacketCreator;
import org.gms.util.Randomizer;

import java.awt.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

public final class TakeDamageHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(TakeDamageHandler.class);

    @Override
    public void handlePacket(InPacket p, Client c) {
        List<Character> banishPlayers = new ArrayList<>();

        Character chr = c.getPlayer();
        p.readInt();
        byte damagefrom = p.readByte();
        p.readByte(); //Element
        int damage = p.readInt();
        // Resolve immunity before item loss, MP burn, ailments, banishment and reflection.
        if (VCoreSpecial.invulnerable(chr)) return;
        int oid = 0, monsteridfrom = 0, pgmr = 0, direction = 0;
        int pos_x = 0, pos_y = 0, fake = 0;
        boolean is_pgmr = false, is_pg = true, is_deadly = false;
        int mpattack = 0;
        Monster attacker = null;
        final MapleMap map = chr.getMap();
        if (damagefrom != -3 && damagefrom != -4) {
            monsteridfrom = p.readInt();
            oid = p.readInt();

            try {
                MapObject mmo = map.getMapObject(oid);
                if (mmo instanceof Monster) {
                    attacker = (Monster) mmo;
                    if (attacker.getId() != monsteridfrom) {
                        attacker = null;
                    }
                }

                if (attacker != null) {
                    if (attacker.isBuffed(MonsterStatus.NEUTRALISE)) {
                        return;
                    }

                    List<loseItem> loseItems;
                    if (damage > 0) {
                        loseItems = attacker.getStats().loseItem();
                        if (loseItems != null) {
                            if (chr.getBuffEffect(BuffStat.AURA) == null) {
                                InventoryType type;
                                final int playerpos = chr.getPosition().x;
                                byte d = 1;
                                Point pos = new Point(0, chr.getPosition().y);
                                for (loseItem loseItem : loseItems) {
                                    type = ItemConstants.getInventoryType(loseItem.getId());

                                    int dropCount = 0;
                                    for (byte b = 0; b < loseItem.getX(); b++) {
                                        if (Randomizer.nextInt(100) < loseItem.getChance()) {
                                            dropCount += 1;
                                        }
                                    }

                                    if (dropCount > 0) {
                                        int qty;

                                        Inventory inv = chr.getInventory(type);
                                        inv.lockInventory();
                                        try {
                                            qty = Math.min(chr.countItem(loseItem.getId()), dropCount);
                                            InventoryManipulator.removeById(c, type, loseItem.getId(), qty, false, false);
                                        } finally {
                                            inv.unlockInventory();
                                        }

                                        if (loseItem.getId() == 4031868) {
                                            chr.updateAriantScore();
                                        }

                                        for (byte b = 0; b < qty; b++) {
                                            pos.x = playerpos + ((d % 2 == 0) ? (25 * (d + 1) / 2) : -(25 * (d / 2)));
                                            map.spawnItemDrop(chr, chr, new Item(loseItem.getId(), (short) 0, (short) 1), map.calcDropPos(pos, chr.getPosition()), true, true);
                                            d++;
                                        }
                                    }
                                }
                            }
                            map.removeMapObject(attacker);
                        }
                    }
                } else if (damagefrom != 0 || !map.removeSelfDestructive(oid)) {    // thanks inhyuk for noticing self-destruct damage not being handled properly
                    return;
                }
            } catch (ClassCastException e) {
                //this happens due to mob on last map damaging player just before changing maps
                log.warn("Attack is not a mob-type, rather is a {} entity", map.getMapObject(oid).getClass().getSimpleName(), e);
                return;
            }

            direction = p.readByte();

            if (p.available() >= 2) {
                int reflect = p.readByte();
                int guardingData = p.readByte();
                if (reflect > 0 || guardingData > 1) {
                    byte isPowerGuard = p.readByte();
                    int reflectMobOid = p.readInt();
                    byte hitAction = p.readByte();
                    short mobX = p.readShort();
                    short mobY = p.readShort();
                    short charX = p.readShort();
                    short charY = p.readShort();
                    if (guardingData > 1 && attacker != null && !attacker.isBoss()) {
                        Skill skillObj = null;
                        if (chr.getSkillLevel(SkillFactory.getSkill(1220006)) > 0) {
                            skillObj = SkillFactory.getSkill(1220006);
                        } else if (chr.getSkillLevel(SkillFactory.getSkill(1120005)) > 0) {
                            skillObj = SkillFactory.getSkill(1120005);
                        }
                        if (skillObj != null) {
                            StatEffect skillEffect = skillObj.getEffect(chr.getSkillLevel(skillObj));
                            if (skillEffect != null) {
                                attacker.applyStatus(chr, new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.STUN, 1), skillObj, null, false), false, skillEffect.getDuration(), false);
                            } else {
                                attacker.applyStatus(chr, new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.STUN, 1), skillObj, null, false), false, 2000, false);
                            }
                        }
                    }
                }
            }
        }
        if (damagefrom != -1 && damagefrom != -2 && attacker != null) {
            MobAttackInfo attackInfo = MobAttackInfoFactory.getMobAttackInfo(attacker, damagefrom);
            if (attackInfo != null) {
                if (attackInfo.isDeadlyAttack()) {
                    mpattack = Math.max(0, chr.getMp() - 1);
                    is_deadly = true;
                }
                mpattack += attackInfo.getMpBurn();

                Optional<MobSkillType> possibleType = MobSkillType.from(attackInfo.getDiseaseSkill());
                Optional<MobSkill> possibleMobSkill = possibleType.map(type -> MobSkillFactory.getMobSkillOrThrow(type, attackInfo.getDiseaseLevel()));
                if (possibleMobSkill.isPresent() && damage > 0) {
                    possibleMobSkill.get().applyEffect(chr, attacker, false, banishPlayers);
                }

                // 怪物出招时已由 Monster.usedAttack 扣除 conMP，受击回报只结算各玩家的效果。
                if (chr.getBuffedValue(BuffStat.MANA_REFLECTION) != null && damage > 0 && !attacker.isBoss()) {
                    int jobid = chr.getJob().getId();
                    if (jobid == 212 || jobid == 222 || jobid == 232) {
                        int id = jobid * 10000 + 1002;
                        Skill manaReflectSkill = SkillFactory.getSkill(id);
                        if (chr.isBuffFrom(BuffStat.MANA_REFLECTION, manaReflectSkill) && chr.getSkillLevel(manaReflectSkill) > 0 && manaReflectSkill.getEffect(chr.getSkillLevel(manaReflectSkill)).makeChanceResult()) {
                            int bouncedamage = (damage * manaReflectSkill.getEffect(chr.getSkillLevel(manaReflectSkill)).getX() / 100);
                            if (bouncedamage > attacker.getMaxHp() / 5) {
                                bouncedamage = (int) (attacker.getMaxHp() / 5);
                            }
                            map.damageMonster(chr, attacker, bouncedamage);
                            map.broadcastMessage(chr, PacketCreator.damageMonster(oid, bouncedamage, chr.getDamageSkin()), true);
                            chr.sendPacket(PacketCreator.showOwnBuffEffect(id, 5));
                            map.broadcastMessage(chr, PacketCreator.showBuffEffect(chr.getId(), id, 5), false);
                        }
                    }
                }
            }
        }

        final boolean bossDrain = is_deadly && attacker != null && attacker.isBoss() && damagefrom >= 0 && damagefrom < 8;
        if (damage == -1) {
            fake = 4020002 + (chr.getJob().getId() / 10 - 40) * 100000;
        }

        // 2026-11-23 / 2026-12-23 天气系统 3.0：怪物攻击伤害按"怪物自身元素 × 天气/昼夜受击倍率"缩放。
        // 只改这里的 damage 一处，后续防御减伤(:280)、扣血(:309)、广播包(:313)同源一致。
        if (damage > 0 && attacker != null && WeatherMapVisibility.hasVisibleSky(chr.getMapId())
                && (chr.getMap() == null || !chr.getMap().isTown())) {
            double elemMul = WeatherElementDamage.monsterOutMultiplier(
                    attacker, chr.getMapId(), true);
            double envMul = WeatherElementDamage.playerDamageTakenMultiplier(
                    chr.getMapId(), true);
            double m = Math.max(0.65, Math.min(1.50, elemMul * envMul));
            if (attacker.isBoss() && m != 1.0) {
                m = 1.0 + (m - 1.0) * 0.5;
            }
            if (m != 1.0) {
                long scaled = Math.round(damage * m);
                damage = (int) Math.max(1, Math.min(scaled, Integer.MAX_VALUE));
            }
        }

        if (damage > 0) {
            chr.getAutoBanManager().resetMisses();
        } else {
            chr.getAutoBanManager().addMiss();
        }

        //in dojo player cannot use pot, so deadly attacks should be turned off as well
        if (is_deadly && MapId.isDojo(chr.getMap().getId()) && !GameConfig.getServerBoolean("use_deadly_dojo")) {
            damage = 0;
            mpattack = 0;
        }

        // 282 持续技能在按住期间减伤，海龙正拳的收尾期间无敌。
        damage = VSkillCast.incoming(chr, damage);
        if (damage > 0 && !chr.isHidden()) {
            if (attacker != null) {
                if (damagefrom == -1) {
                    if (chr.getBuffedValue(BuffStat.POWERGUARD) != null) { // PG works on bosses, but only at half of the rate.
                        int bouncedamage = (int) (damage * (chr.getBuffedValue(BuffStat.POWERGUARD).doubleValue() / (attacker.isBoss() ? 200 : 100)));
                        bouncedamage = (int) Math.min(bouncedamage, attacker.getMaxHp() / 10);
                        damage -= bouncedamage;
                        map.damageMonster(chr, attacker, bouncedamage);
                        map.broadcastMessage(chr, PacketCreator.damageMonster(oid, bouncedamage, chr.getDamageSkin()), false, true);
                        attacker.aggroMonsterDamage(chr, bouncedamage);
                        chr.dptOnDamage(chr.getBuffSource(BuffStat.POWERGUARD), bouncedamage);
                    }
                    // 2026-11-29 天赋系统：精神之甲——受伤按伤害比例反弹给攻击者（每级 10%）。
                    // 纯反弹，不像 POWERGUARD 那样减自身伤害；封顶避免一击秒杀 boss。
                    try {
                        int armorLv = chr.getTalentLevels().getOrDefault(
                                org.gms.combat.provider.TalentConfig.T_SPIRIT_ARMOR, 0);
                        if (armorLv > 0 && damage > 0) {
                            int bounce = (int) Math.min(
                                    (int) (damage * 0.10 * armorLv),
                                    Math.max(1, attacker.getMaxHp() / 20));
                            if (bounce > 0) {
                                map.damageMonster(chr, attacker, bounce);
                                map.broadcastMessage(chr,
                                        PacketCreator.damageMonster(oid, bounce, chr.getDamageSkin()), false, true);
                                attacker.aggroMonsterDamage(chr, bounce);
                            }
                        }
                    } catch (Throwable ignored) {
                        // 天赋未就绪时跳过
                    }
                    StatEffect bPressure = chr.getBuffEffect(BuffStat.BODY_PRESSURE); // thanks Atoot for noticing an issue on Body Pressure neutralise
                    if (bPressure != null) {
                        Skill skill = SkillFactory.getSkill(Aran.BODY_PRESSURE);
                        if (!attacker.alreadyBuffedStats().contains(MonsterStatus.NEUTRALISE)) {
                            if (!attacker.isBoss() && bPressure.makeChanceResult()) {
                                attacker.applyStatus(chr, new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.NEUTRALISE, 1), skill, null, false), false, (bPressure.getDuration() / 10) * 2, false);
                            }
                        }
                    }
                }

                StatEffect cBarrier = chr.getBuffEffect(BuffStat.COMBO_BARRIER);  // thanks BHB for noticing Combo Barrier buff not working
                if (cBarrier != null) {
                    damage *= (cBarrier.getX() / 1000.0);
                }
            }
            if (damagefrom != -3 && damagefrom != -4) {
                int achilles = 0;
                Skill achilles1 = null;
                int jobid = chr.getJob().getId();
                if (jobid < 200 && jobid % 10 == 2) {
                    achilles1 = SkillFactory.getSkill(jobid * 10000 + (jobid == 112 ? 4 : 5));
                    achilles = chr.getSkillLevel(achilles1);
                }
                if (achilles != 0 && achilles1 != null) {
                    damage *= (achilles1.getEffect(achilles).getX() / 1000.0);
                }

                Skill highDef = SkillFactory.getSkill(Aran.HIGH_DEFENSE);
                int hdLevel = chr.getSkillLevel(highDef);
                if (highDef != null && hdLevel > 0) {
                    damage *= (highDef.getEffect(hdLevel).getX() / 1000.0);
                }
            }
            // 1B 真实生效（2026-11-28）：装备潜能 ignoreDAMr 聚合成通用伤害减免乘区，
            // 与技能减伤乘区叠加。CombatStatProfile.damageReduceMultiplier() 已 clamp [0,1]。
            // 口径声明：s9 基础 damage 来自客户端发包（:75 readInt），服务端在报数上打折，
            // 非原生全服务端结算模型——客户端伤害显示口径需另行对齐（真机点测验证）。
            if (damage > 0) {
                try {
                    double reduceMul = chr.getCombatStatProfile().damageReduceMultiplier();
                    if (reduceMul < 1.0) {
                        damage = Math.max(1, (int) Math.round(damage * reduceMul));
                    }
                } catch (Throwable ignored) {
                    // 启动早期 profile 未就绪时跳过，不影响原有结算路径
                }
            }
            // 2026-11-29 天赋系统：格挡率——概率格挡本次伤害（每级 10%，满级必格挡）。
            // 类似 miss 但独立判定：格挡成功则本次伤害归零。
            try {
                int blockLv = chr.getTalentLevels().getOrDefault(
                        org.gms.combat.provider.TalentConfig.T_BLOCK, 0);
                int blockRate = blockLv * 10;
                if (blockRate >= 100 || (blockRate > 0 && Randomizer.rand(0, 99) < blockRate)) {
                    damage = 0;
                }
            } catch (Throwable ignored) {
                // 天赋未就绪时跳过
            }
            // 2026-11-29 天赋系统：死丽而生——一定概率免疫死亡。
            // 本次伤害足以致死时，按天赋等级×10% 概率把伤害压制到 hp-1（保底1血）。
            try {
                int deathImmune = chr.getTalentLevels().getOrDefault(
                        org.gms.combat.provider.TalentConfig.T_DEATH_IMMUNE, 0);
                if (!bossDrain && deathImmune > 0 && damage >= chr.getHp() && chr.getHp() > 0) {
                    int resist = deathImmune * 10;  // 每级 +10%，满级100%
                    if (resist >= 100 || org.gms.util.Randomizer.rand(0, 99) < resist) {
                        damage = chr.getHp() - 1;
                    }
                }
            } catch (Throwable ignored) {
                // 天赋未就绪时跳过
            }
            Integer mesoguard = chr.getBuffedValue(BuffStat.MESOGUARD);
            // After immunity and block. A 1/1 hit sets pools directly, so no
            // percentage guard, meso debit, or additional MP burn can apply.
            if (bossDrain) {
                damage = chr.applyDeadlyBossHit(damage);
            } else if (chr.getBuffedValue(BuffStat.MAGIC_GUARD) != null && mpattack == 0) {
                int mploss = (int) (damage * (chr.getBuffedValue(BuffStat.MAGIC_GUARD).doubleValue() / 100.0));
                int hploss = damage - mploss;

                int curmp = chr.getMp();
                if (mploss > curmp) {
                    hploss += mploss - curmp;
                    mploss = curmp;
                }

                chr.addMPHP(-hploss, -mploss);
            } else if (mesoguard != null) {
                damage = Math.round(damage / 2);
                int mesoloss = (int) (damage * (mesoguard.doubleValue() / 100.0));
                if (chr.getMeso() < mesoloss) {
                    chr.gainMeso(-chr.getMeso(), false);
                    chr.cancelBuffStats(BuffStat.MESOGUARD);
                } else {
                    chr.gainMeso(-mesoloss, false);
                }
                chr.addMPHP(-damage, -mpattack);
            } else {
                if (chr.isRidingBattleship()) {
                    chr.decreaseBattleshipHp(damage);
                }
                chr.addMPHP(-damage, -mpattack);
            }
            // 2026-11-29 天赋系统：痛苦训练——将角色受到的伤害转化为经验值。
            // 按天赋等级给经验（每级折算 10% 伤害为经验），独立于掉落/经验券倍率。
            try {
                int painTraining = chr.getTalentLevels().getOrDefault(
                        org.gms.combat.provider.TalentConfig.T_PAIN_TRAINING, 0);
                if (painTraining > 0 && damage > 0) {
                    long expGain = Math.max(1L, (long) damage * painTraining / 10L);
                    chr.gainExp(expGain, false, false);
                }
            } catch (Throwable ignored) {
                // 天赋未就绪时跳过
            }
        }
        // 192 战斗统计：被击次数——仅真实伤害计入（fake/反射不计），一次受击记一次。
        // fake 为 int（0=真实伤害，非 0=假伤害），不可用逻辑非 !fake。
        if (fake == 0 && damage > 0) {
            chr.addBattleStatsHitTaken();
            if (chr.isAlive() && !chr.isHidden() && attacker != null) VCoreSpecial.hit(chr);
        }
        if (!chr.isHidden()) {
            map.broadcastMessage(chr, PacketCreator.damagePlayer(damagefrom, monsteridfrom, chr.getId(), damage, fake, direction, is_pgmr, pgmr, is_pg, oid, pos_x, pos_y), false);
        } else {
            map.broadcastGMMessage(chr, PacketCreator.damagePlayer(damagefrom, monsteridfrom, chr.getId(), damage, fake, direction, is_pgmr, pgmr, is_pg, oid, pos_x, pos_y), false);
        }
        if (MapId.isDojo(map.getId())) {
            chr.setDojoEnergy(chr.getDojoEnergy() + GameConfig.getServerInt("dojo_energy_dmg"));
            c.sendPacket(PacketCreator.getEnergy("energy", chr.getDojoEnergy()));
        }

        for (Character player : banishPlayers) {  // chill, if this list ever gets non-empty an attacker does exist, trust me :)
            player.changeMapBanish(attacker.getBanish().getMap(), attacker.getBanish().getPortal(), attacker.getBanish().getMsg());
        }
    }
}
