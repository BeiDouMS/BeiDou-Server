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

import java.util.LinkedHashMap;
import org.gms.service.VCoreEvents;
import org.gms.server.VSkillAuras;
import org.gms.server.FrostStacks;
import org.gms.combat.element.ElementalSettledDamage;
import org.gms.client.BuffStat;
import org.gms.client.CannoneerSkillUse;
import org.gms.client.Character;
import org.gms.client.HexaSkillUse;
import org.gms.client.Job;
import org.gms.client.MercedesSkillUse;
import org.gms.client.PathfinderSkillUse;
import org.gms.client.MercedesTraining;
import org.gms.client.PathfinderTraining;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.VSkillUse;
import org.gms.client.autoban.AutobanFactory;
import org.gms.client.status.MonsterStatus;
import org.gms.combat.damage.DamageCalculator;
import org.gms.combat.element.ElementCode;
import org.gms.combat.element.ElementalConfig;
import org.gms.combat.element.ElementalDamageResolver;
import org.gms.combat.element.ElementalDamageResult;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.element.ElementalSnapshot;
import org.gms.combat.stat.CombatStatProfile;
import org.gms.service.VCoreService;
import org.gms.client.status.MonsterStatusEffect;
import org.gms.config.GameConfig;
import org.gms.config.DamageLinesConfig;
import org.gms.constants.game.GameConstants;
import org.gms.constants.id.ItemId;
import org.gms.constants.id.MapId;
import org.gms.constants.id.MobId;
import org.gms.constants.skills.*;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.PlayerBuffValueHolder;
import org.gms.scripting.AbstractPlayerInteraction;
import org.gms.server.BlessedHammer;
import org.gms.server.VSkillCast;
import org.gms.server.HeroOrigin;
import org.gms.server.StatEffect;
import org.gms.server.TimerManager;
import org.gms.server.life.Element;
import org.gms.server.life.ElementalEffectiveness;
import org.gms.server.weather.WeatherElementDamage;
import org.gms.server.weather.WeatherMapVisibility;
import org.gms.server.life.MobSkill;
import org.gms.server.life.MobSkillFactory;
import org.gms.server.life.MobSkillId;
import org.gms.server.life.MobSkillType;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.gms.server.life.MonsterDropEntry;
import org.gms.server.life.MonsterInformationProvider;
import org.gms.server.maps.MapItem;
import org.gms.server.maps.MapObject;
import org.gms.server.maps.MapObjectType;
import org.gms.server.maps.MapleMap;
import org.gms.server.mobvac.MobVacAntiCheatEngine;
import org.gms.server.mobvac.MobVacManager;
import org.gms.util.PacketCreator;
import org.gms.util.Randomizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.util.*;
import java.util.List;

import static java.util.concurrent.TimeUnit.MINUTES;
import static java.util.concurrent.TimeUnit.SECONDS;

public abstract class AbstractDealDamageHandler extends AbstractPacketHandler {

    private static final Logger log = LoggerFactory.getLogger(ItemPickupHandler.class);

    public static class AttackInfo {

        public int numAttacked, numDamage, numAttackedAndDamage, skill, skilllevel, stance, direction, rangedirection, charge, display;
        // 伤害行类型统一为 long；数值用符号编码暴击：
        //   > 0 普通伤害，< 0 暴击（绝对值即真实伤害），0 = miss / 免疫。
        // legacy 4 字节/行与 12 字节/行都归一到这个表示，applyAttack 不再做
        // Integer.MAX_VALUE 补偿（旧实现会让广播伤害少 1 点）。
        public Map<Integer, List<Long>> allDamage;
        // 同一次攻击即便先击破两爪，也不能再命中出手时封印中的本体。
        // 保留包里的目标数、段数及金币对象，旁观者只收到该目标的免疫行。
        private Set<Integer> sealedTargets;

        void freezeSealedTargets(MapleMap map) {
            if (map == null || (map.getId() != 105100300 && map.getId() != 105100400)) return;
            for (var entry : allDamage.entrySet()) {
                if (entry.getValue() == null) continue;
                Monster target = map.getMonsterByOid(entry.getKey());
                if (target == null || !target.isSealedBalrogBody()) continue;
                if (sealedTargets == null) sealedTargets = new HashSet<>();
                if (sealedTargets.add(entry.getKey())) {
                    entry.setValue(new ArrayList<>(Collections.nCopies(entry.getValue().size(), 0L)));
                }
            }
        }

        boolean sealedAtCast(int oid) {
            return sealedTargets != null && sealedTargets.contains(oid);
        }

        public boolean ranged, magic;
        public int speed = 4;
        public Point position = new Point();

        // 六转攻击的旁观包必须等到实际支付成功。碰撞伤害没有此包，不能充当主动施放。
        private Packet pendingHexaAttack;
        ProjectileCost hexaAmmo;

        boolean awaitingHexaPayment() {
            return pendingHexaAttack != null;
        }

        boolean validHexaCounts(Character chr, StatEffect effect) {
            int lines = Math.max(effect.getBulletCount(), effect.getAttackCount(chr));
            if (chr.getBuffEffect(BuffStat.SHADOWPARTNER) != null) lines *= 2;
            return numAttacked <= effect.getMobCount(chr) && numDamage <= lines;
        }

        boolean isHexaAttack() {
            return HexaSkillUse.isActive(skill) && !CannoneerSkillUse.handles(skill);
        }

        void broadcastAttack(Character chr, Packet packet) {
            if (isHexaAttack()) {
                pendingHexaAttack = packet;
            } else {
                chr.getMap().broadcastMessage(chr, packet, false, true);
            }
        }

        public StatEffect getAttackEffect(Character chr, Skill theSkill) {
            Skill mySkill = theSkill;
            if (mySkill == null) {
                mySkill = SkillFactory.getSkill(skill);
            }

            if (mySkill == null) {
                return null;
            }
            boolean activeHexa = HexaSkillUse.isActive(mySkill.getId());
            boolean cannon = CannoneerSkillUse.handles(mySkill.getId());
            boolean mercedes = Job.isMercedes(mySkill.getId() / 10000);
            int skillLevel = mercedes
                    ? MercedesSkillUse.attackLevel(chr, mySkill, ranged, magic, numAttacked, numDamage)
                    : mySkill.getId() == PathfinderTraining.CARDINAL_DELUGE
                    ? PathfinderSkillUse.cardinalLevel(chr, mySkill, ranged, magic, numAttacked, numDamage)
                    : cannon ? CannoneerSkillUse.level(chr, mySkill, true)
                    : activeHexa ? HexaSkillUse.level(chr, mySkill) : VSkillUse.level(chr, mySkill);
            if ((cannon || mercedes) && skillLevel <= 0) return null;
            // 已按解析时的等级编码攻击。授权发生变化时等待下一次施放，避免显示和扣费等级不符。
            if ((mercedes || activeHexa && !cannon) && skilllevel > 0 && skillLevel != skilllevel) return null;
            if (skillLevel == 0 && !activeHexa && !VSkillUse.isFifthJob(mySkill.getId())
                    && (Skill.isVSkill(mySkill.getId())
                    || GameConstants.isPqSkillMap(chr.getMapId()) && GameConstants.isPqSkill(mySkill.getId()))) {
                // 保留组队任务与非主动 HEXA 的兼容行为。
                skillLevel = 1;
            }

            if (skillLevel == 0) {
                return null;
            }
            if (display > 80) { //Hmm
                if (!mySkill.getAction()) {
                    AutobanFactory.FAST_ATTACK.autoban(chr, "WZ编辑；为技能添加动作：" + display);
                    return null;
                }
            }
            return mySkill.getEffect(skillLevel);
        }
    }

    /**
     * 封装一次距离校验最终采用的坐标样本。
     *
     * <p>攻击包到达时，服务端可能同时持有当前位置、瞬移前坐标、位移前坐标。
     * 主流程只需要关心最终选中了哪个点，以及它是否来自位移补偿上下文。</p>
     */
    private static final class DistanceCheckSample {
        private final Point checkPos;
        private final double distanceSq;
        private final boolean usedTeleportContext;
        private final boolean usedMovementContext;

        private DistanceCheckSample(Point checkPos, double distanceSq, boolean usedTeleportContext, boolean usedMovementContext) {
            this.checkPos = checkPos;
            this.distanceSq = distanceSq;
            this.usedTeleportContext = usedTeleportContext;
            this.usedMovementContext = usedMovementContext;
        }
    }

    protected void applyAttack(AttackInfo attack, final Character player, int attackCount) {
        final MapleMap map = player.getMap();
        if (map.isOwnershipRestricted(player)) {
            return;
        }

        Skill theSkill = null;
        StatEffect attackEffect = null;
        final int job = player.getJob().getId();
        FrostStacks.Hit ice = FrostStacks.Hit.NONE;
        try {
            if (player.isBanned()) {
                return;
            }
            if (attack.skill != 0) {
                theSkill = SkillFactory.getSkill(attack.skill); // thanks Conrad for noticing some Aran skills not consuming MP
                attackEffect = attack.getAttackEffect(player, theSkill); //returns back the player's attack effect so we are gucci
                if (attackEffect == null) {
                    player.sendPacket(PacketCreator.enableActions());
                    return;
                }

                boolean hexa = attack.isHexaAttack();
                if (hexa && (!attack.awaitingHexaPayment() || player.skillIsCooling(attack.skill)
                        || !attack.validHexaCounts(player, attackEffect) || !attackEffect.canPayVSkillCost(player))) {
                    player.sendPacket(PacketCreator.enableActions());
                    return;
                }
                boolean enforceCost = hexa || MercedesTraining.ranged(attack.skill)
                        || attack.skill == PathfinderTraining.CARDINAL_DELUGE
                        || VSkillUse.isFifthJob(attack.skill) || CannoneerSkillUse.handles(attack.skill);
                if (!enforceCost && player.getMp() < attackEffect.getMpCon()) {
                    AutobanFactory.MPCON.addPoint(player.getAutoBanManager(), "技能: " + attack.skill + "; 玩家 MP: " + player.getMp() + "; MP 需要: " + attackEffect.getMpCon());
                }

                // [VSkill-6th] 目标数走 chr 重载（含职业特例/VCore扩展点）；非VSkill内部零回归返回原值。
                int mobCount = attackEffect.getMobCount(player);
                if (attack.skill != Cleric.HEAL) {
                    if (player.isAlive()) {
                        if (attack.skill == Aran.BODY_PRESSURE || attack.skill == Marauder.ENERGY_CHARGE || attack.skill == ThunderBreaker.ENERGY_CHARGE) {  // thanks IxianMace for noticing Energy Charge skills refreshing on touch
                            // prevent touch dmg skills refreshing
                        } else if (attack.skill == DawnWarrior.FINAL_ATTACK || attack.skill == WindArcher.FINAL_ATTACK) {
                            // prevent cygnus FA refreshing
                            mobCount = 15;
                        } else if (attack.skill == NightWalker.POISON_BOMB) {// Poison Bomb
                            attackEffect.applyTo(player, new Point(attack.position.x, attack.position.y));
                        } else {
                            boolean paid = hexa && attack.hexaAmmo != null
                                    ? attack.hexaAmmo.pay(player, attackEffect) : attackEffect.applyTo(player);
                            if (!paid && enforceCost) {
                                // 与预检之间还有其他耗蓝时，实际扣费失败也不能继续结算伤害。
                                return;
                            }

                            if (hexa) {
                                int cooldown = attackEffect.getCooldown();
                                if (cooldown > 0) {
                                    player.sendPacket(PacketCreator.skillCooldown(attack.skill, cooldown));
                                    player.addCooldown(attack.skill, currentServerTime(), SECONDS.toMillis(cooldown));
                                }
                                map.broadcastMessage(player, attack.pendingHexaAttack, false, true);
                                attack.pendingHexaAttack = null;
                            }

                            if (attack.skill == Page.FINAL_ATTACK_BW || attack.skill == Page.FINAL_ATTACK_SWORD || attack.skill == Fighter.FINAL_ATTACK_SWORD
                                    || attack.skill == Fighter.FINAL_ATTACK_AXE || attack.skill == Spearman.FINAL_ATTACK_SPEAR || attack.skill == Spearman.FINAL_ATTACK_POLEARM
                                    || attack.skill == Hunter.FINAL_ATTACK || attack.skill == Crossbowman.FINAL_ATTACK) {

                                mobCount = 15;//:(
                            } else if (attack.skill == Aran.HIDDEN_FULL_DOUBLE || attack.skill == Aran.HIDDEN_FULL_TRIPLE || attack.skill == Aran.HIDDEN_OVER_DOUBLE || attack.skill == Aran.HIDDEN_OVER_TRIPLE) {
                                mobCount = 12;
                            }
                        }
                    } else {
                        player.sendPacket(PacketCreator.enableActions());
                    }
                }

                if (attack.numAttacked > mobCount) {
                    AutobanFactory.MOB_COUNT.autoban(player, "技能: " + attack.skill + "; Count: " + attack.numAttacked + " Max: " + attackEffect.getMobCount(player));
                    return;
                }
            }
            if (!player.isAlive()) {
                return;
            }

            final boolean skipDistanceHack = shouldSkipDistanceHackCheck(attack.skill, attackEffect);
            final boolean isChainLightning = attack.skill == ILArchMage.CHAIN_LIGHTNING;
            boolean chainLightningCheckedFirst = false;
            Point teleportBeforePosForDistanceCheck = player.getTeleportBeforePositionForDistanceCheck();
            Point movementBeforePosForDistanceCheck = player.getMovementBeforePositionForDistanceCheck();

            //WTF IS THIS F3,1
            /*if (attackCount != attack.numDamage && attack.skill != ChiefBandit.MESO_EXPLOSION && attack.skill != NightWalker.VAMPIRE && attack.skill != WindArcher.WIND_SHOT && attack.skill != Aran.COMBO_SMASH && attack.skill != Aran.COMBO_FENRIR && attack.skill != Aran.COMBO_TEMPEST && attack.skill != NightLord.NINJA_AMBUSH && attack.skill != Shadower.NINJA_AMBUSH) {
                return;
            }*/

            long totDamage = 0L;
            long dptAttackDamage = 0L;
            boolean scripted = attack.skill == Paladin.HEAVENS_HAMMER || attack.skill == Aran.COMBO_TEMPEST;
            boolean fixed = attackEffect != null && attackEffect.getFixDamage() > 0;
            Element nativeElement = attack.skill == Cleric.HEAL ? Element.HOLY
                    : theSkill == null ? Element.NEUTRAL : theSkill.getElement();
            var frost = FrostStacks.attack(player, attack.skill, nativeElement, attack.magic);
            LinkedHashMap<Integer, Integer> positiveLines = new LinkedHashMap<>();
            List<PendingVHit> delayed = new ArrayList<>();
            Monster distanceHackWorstMonster = null;
            double distanceHackWorstDistance = Double.NEGATIVE_INFINITY;
            double distanceHackWorstThreshold = 0.0;
            boolean distanceHackWorstUseBbox = false;
            Point distanceHackWorstCheckPos = null;
            boolean distanceHackWorstUsedTeleportContext = false;
            boolean distanceHackWorstUsedMovementContext = false;

            if (attack.skill == ChiefBandit.MESO_EXPLOSION) {
                int delay = 0;
                for (Integer oned : attack.allDamage.keySet()) {
                    MapObject mapobject = map.getMapObject(oned);
                    if (mapobject != null && mapobject.getType() == MapObjectType.ITEM) {
                        final MapItem mapitem = (MapItem) mapobject;
                        if (mapitem.getMeso() == 0 || !mapitem.visibleTo(player)) {
                            return;
                        }

                        mapitem.lockItem();
                        try {
                            if (mapitem.isPickedUp()) {
                                return;
                            }
                            TimerManager.getInstance().schedule(() -> {
                                mapitem.lockItem();
                                try {
                                    if (mapitem.isPickedUp()) {
                                        return;
                                    }
                                    map.pickItemDrop(PacketCreator.removeItemFromMap(mapitem.getObjectId(), 4, 0), mapitem);
                                } finally {
                                    mapitem.unlockItem();
                                }
                            }, delay);
                            delay += 100;
                        } finally {
                            mapitem.unlockItem();
                        }
                    } else if (mapobject != null && mapobject.getType() != MapObjectType.MONSTER) {
                        return;
                    }
                }
            }
            attack.freezeSealedTargets(map);
            MobVacManager.touchActivity(player);
            for (Integer oned : attack.allDamage.keySet()) {
                if (attack.sealedAtCast(oned)) continue;
                final Monster monster = map.getMonsterByOid(oned);
                if (monster != null && monster.isSealedBalrogBody()) continue;
                if (monster != null) {
                    if (!MobVacAntiCheatEngine.inspectAttackDistance(player, map, monster, attack.skill)) {
                        continue;
                    }
                    double distanceToDetect = 200000.0;

                    if (attack.ranged) {
                        distanceToDetect += 400000;
                    }

                    if (attack.magic) {
                        distanceToDetect += 200000;
                    }

                    if (player.getJob().isA(Job.ARAN1)) {
                        distanceToDetect += 200000; // Arans have extra range over normal warriors.
                    }

                    if (attack.skill == Aran.COMBO_SMASH || attack.skill == Aran.BODY_PRESSURE) {
                        distanceToDetect += 40000;
                    } else if (attack.skill == Bishop.GENESIS || attack.skill == ILArchMage.BLIZZARD || attack.skill == FPArchMage.METEOR_SHOWER) {
                        distanceToDetect += 275000;
                    } else if (attack.skill == Hero.BRANDISH || attack.skill == DragonKnight.SPEAR_CRUSHER || attack.skill == DragonKnight.POLE_ARM_CRUSHER) {
                        distanceToDetect += 40000;
                    } else if (attack.skill == DragonKnight.DRAGON_ROAR || attack.skill == SuperGM.SUPER_DRAGON_ROAR) {
                        distanceToDetect += 250000;
                    } else if (attack.skill == Shadower.BOOMERANG_STEP || attack.skill == ILArchMage.CHAIN_LIGHTNING) {
                        distanceToDetect += 60000;
                    } else if (attack.skill == Buccaneer.DRAGON_STRIKE) {
                        // 龙之怒的客户端攻击范围较长，且近战包没有额外携带权威攻击原点，
                        // 需要给距离检测留出一档同步误差余量，避免擦边命中被误判。
                        distanceToDetect += 100000;
                    }

                    if (!skipDistanceHack) {
                        boolean checkDistance = true;
                        if (isChainLightning) {
                            // 链式技能后续目标来源于跳跃，不以玩家距离判断
                            if (chainLightningCheckedFirst) {
                                checkDistance = false;
                            } else {
                                chainLightningCheckedFirst = true;
                            }
                        }
                        if (checkDistance && !isWithinAttackBox(player, monster, attackEffect, attack, teleportBeforePosForDistanceCheck, movementBeforePosForDistanceCheck)) {
                            boolean useBbox = shouldUseBoundingBox(monster);
                            if (!hasReliableDistanceGeometry(attackEffect, useBbox)) {
                                continue;
                            }
                            DistanceCheckSample distanceSample = chooseBestDistanceCheckSample(
                                    player.getPosition(),
                                    monster,
                                    useBbox,
                                    teleportBeforePosForDistanceCheck,
                                    movementBeforePosForDistanceCheck
                            );
                            if (distanceSample.distanceSq > distanceToDetect && distanceSample.distanceSq > distanceHackWorstDistance) {
                                distanceHackWorstMonster = monster;
                                distanceHackWorstDistance = distanceSample.distanceSq;
                                distanceHackWorstThreshold = distanceToDetect;
                                distanceHackWorstUseBbox = useBbox;
                                distanceHackWorstCheckPos = new Point(distanceSample.checkPos);
                                distanceHackWorstUsedTeleportContext = distanceSample.usedTeleportContext;
                                distanceHackWorstUsedMovementContext = distanceSample.usedMovementContext;
                            }
                            // 空间斩的主框与位移补偿全部落空时只保留告警采样，不再对该目标结算。
                            if (attack.skill == 400011027) {
                                continue;
                            }
                        }
                    }

                    long totDamageToOneMonster = 0L;
                    int landedLines = 0;
                    List<Long> onedList = attack.allDamage.get(oned);

                    if (onedList == null) {
                        continue;
                    }

                    boolean immune = monster.isBuffed(attack.magic
                            ? MonsterStatus.MAGIC_IMMUNITY : MonsterStatus.WEAPON_IMMUNITY);
                    // MISS 仍为零。免疫下的 1 点不能再被天气、祈祷或独立追伤放大。
                    if (immune) {
                        onedList = new ArrayList<>(onedList);
                        onedList.replaceAll(line -> line == null || line == 0 ? line : Long.valueOf(1));
                        attack.allDamage.put(oned, onedList);
                    }
                    boolean dojo = attack.skill == 1009 || attack.skill == 10001009 || attack.skill == 20001009;
                    boolean ordinary = !immune && !fixed && !scripted && !dojo;

                    if (MobId.isDojoBoss(monster.getId())) {
                        if (attack.skill == 1009 || attack.skill == 10001009 || attack.skill == 20001009) {
                            long dmgLimit = (long) Math.ceil(0.3 * monster.getMaxHp());
                            List<Long> _onedList = new LinkedList<>();
                            for (Long i : onedList) {
                                long value = i == null ? 0L : Math.abs(i);
                                _onedList.add(Math.min(value, dmgLimit));
                            }

                            onedList = _onedList;
                        }
                    }

                    // 2026-11-23 天气×元素真实伤害缩放：
                    // 只改这里的"伤害明细"一处，后续聚合(totDamageToOneMonster→map.damageMonster
                    // 扣血)与攻击封包回显(attack.allDamage→第三方看到的伤害数字)同源，天然一致。
                    // 位置在免疫/dojo 夹断之后、聚合之前；FIX_DAMAGE 校验(:531)在其下游。
                    // 倍率取"技能元素×(怪物自身元素)"两轴，乘积夹在 [0.5,2.0]。
                    if (ordinary) {
                        final boolean visibleSky = WeatherMapVisibility.hasVisibleSky(player.getMapId());
                        final Element skillElement = attack.skill != 0 && theSkill != null
                                ? theSkill.getElement() : Element.NEUTRAL;
                        final double skillMul = WeatherElementDamage.scaleFactor(
                                skillElement, player.getMapId(), visibleSky, WeatherElementDamage.SCOPE_SKILL);
                        final double monsterMul = WeatherElementDamage.monsterInMultiplier(
                                monster, player.getMapId(), visibleSky);
                        // 天气系统 3.0：物理/全职业通用增减伤 + 远程顺逆风修正（无属性职业同样参与）
                        final boolean isRanged = this instanceof RangedAttackHandler;
                        final int facingDir = player.isFacingLeft() ? -1 : 1;
                        final double physMul = (skillElement == Element.NEUTRAL || skillElement == Element.PHYSICAL)
                                ? WeatherElementDamage.physicalAttackMultiplier(
                                        player.getMapId(), visibleSky, isRanged, facingDir)
                                : 1.0;
                        double combined = Math.max(0.5, Math.min(2.0, skillMul * monsterMul * physMul));
                        // 天气系统 3.5：安全区免疫负面削弱；Boss 伤害修正减半（对齐参考图生效规则）
                        if (player.getMap() != null && player.getMap().isTown() && combined < 1.0) {
                            combined = 1.0;
                        }
                        if (monster.isBoss() && combined != 1.0) {
                            combined = 1.0 + (combined - 1.0) * 0.5;
                        }
                        if (combined != 1.0) {
                            final java.util.List<Long> scaled = new java.util.ArrayList<>(onedList.size());
                            for (Long v : onedList) {
                                scaled.add(v == null ? null : WeatherElementDamage.scaleValue(v, combined));
                            }
                            onedList = scaled;
                            // 攻击包回显与扣血必须用同一份缩放后的明细。
                            attack.allDamage.put(oned, onedList);
                        }
                    }

                    // 只有能实际获得加成的行才查询一次光环。圣属性标记由此查询消费。
                    double assist = 0;
                    ice = ordinary ? frost.target(monster, map) : FrostStacks.Hit.NONE;
                    long cap = ordinary ? Math.max(0L, Math.min(DamageLinesConfig.getCap(), player.computeEffectiveDamageCap())) : 0;
                    List<Long> auraLines = null;
                    for (Long eachd : onedList) {
                        if (eachd == null) {
                            continue;
                        }

                        // 192 战斗统计：用原始 eachd 符号采点（dptOnDamage 收到的已 Math.abs，暴击信息会丢）。
                        // eachd<0=暴击、=0=MISS；仅战斗统计面板打开时计数，避免影响伤害榜/常规路径。
                        if (player.isBattleStatsActive()) {
                            if (eachd < 0L) {
                                player.addBattleStatsCritCount();
                            } else if (eachd == 0L) {
                                player.addBattleStatsMissCount();
                            }
                        }

                        // 负数只是暴击标志；真实伤害恒为非负绝对值。
                        long real = Math.abs(eachd);
                        if (ordinary && real > 1 && real < cap) {
                            if (assist == 0) assist = VSkillAuras.multiplier(player, monster, nativeElement, attack.magic, attack.skill);
                            double multiplier = assist * ice.finalMultiplier();
                            if (eachd < 0 && ice.extraCrit() > 0) {
                                // 普通攻击的负数段已含客户端暴击。用既有暴伤区间中点还原，只加冰层差值。
                                multiplier *= 1 + ice.extraCrit() / DamageCalculator.critMultiplier(player.getCombatStatProfile());
                            }
                            long gain = auraGain(real, multiplier, cap);
                            if (gain > 0) {
                                if (auraLines == null) auraLines = new ArrayList<>();
                                auraLines.add(gain);
                                real += gain;
                            }
                        }
                        if (real > 0 && !immune) landedLines++;
                        totDamageToOneMonster += real;
                    }
                    totDamage += totDamageToOneMonster;
                    monster.aggroMonsterDamage(player, totDamageToOneMonster);
                    if (player.getBuffedValue(BuffStat.PICKPOCKET) != null && (attack.skill == 0 || attack.skill == Rogue.DOUBLE_STAB || attack.skill == Bandit.SAVAGE_BLOW || attack.skill == ChiefBandit.ASSAULTER || attack.skill == ChiefBandit.BAND_OF_THIEVES || attack.skill == Shadower.ASSASSINATE || attack.skill == Shadower.TAUNT || attack.skill == Shadower.BOOMERANG_STEP)) {
                        Skill pickpocket = SkillFactory.getSkill(ChiefBandit.PICKPOCKET);
                        int picklv = (player.isGM()) ? pickpocket.getMaxLevel() : player.getSkillLevel(pickpocket);
                        if (picklv > 0) {
                            int delay = 0;
                            final int maxmeso = player.getBuffedValue(BuffStat.PICKPOCKET);
                            for (Long eachd : onedList) {
                                if (eachd == null) {
                                    continue;
                                }

                                if (pickpocket.getEffect(picklv).makeChanceResult()) {
                                    final long eachdf = Math.abs(eachd);

                                    TimerManager.getInstance().schedule(() -> map.spawnMesoDrop(Math.min((int) Math.max(((double) eachdf / (double) 20000) * (double) maxmeso, 1), maxmeso), new Point((int) (monster.getPosition().getX() + Randomizer.nextInt(100) - 50), (int) (monster.getPosition().getY())), monster, player, true, (byte) 2), delay);
                                    delay += 100;
                                }
                            }
                        }
                    } else if (attack.skill == Marauder.ENERGY_DRAIN || attack.skill == ThunderBreaker.ENERGY_DRAIN || attack.skill == NightWalker.VAMPIRE || attack.skill == Assassin.DRAIN) {
                        player.addHP((int) Math.min(monster.getMaxHp(), Math.min((int) ((double) totDamage * (double) SkillFactory.getSkill(attack.skill).getEffect(player.getSkillLevel(SkillFactory.getSkill(attack.skill))).getX() / 100.0), player.getCurrentMaxHp() / 2)));
                    } else if (attack.skill == Bandit.STEAL) {
                        Skill steal = SkillFactory.getSkill(Bandit.STEAL);
                        if (monster.getStolen().size() < 1) { // One steal per mob <3
                            if (steal.getEffect(player.getSkillLevel(steal)).makeChanceResult()) {
                                monster.addStolen(0);

                                MonsterInformationProvider mi = MonsterInformationProvider.getInstance();
                                MonsterDropEntry stolen = mi.chooseStealDrop(monster.getId());
                                if (stolen != null) {
                                    List<MonsterDropEntry> toSteal = new ArrayList<>();
                                    toSteal.add(stolen);

                                    map.dropItemsFromMonster(toSteal, player, monster);
                                    monster.addStolen(toSteal.get(0).itemId);
                                }
                            }
                        }
                    } else if (attack.skill == FPArchMage.FIRE_DEMON) {
                        long duration = SECONDS.toMillis(SkillFactory.getSkill(FPArchMage.FIRE_DEMON).getEffect(player.getSkillLevel(SkillFactory.getSkill(FPArchMage.FIRE_DEMON))).getDuration());
                        monster.setTempEffectiveness(Element.ICE, ElementalEffectiveness.WEAK, duration);
                    } else if (attack.skill == ILArchMage.ICE_DEMON) {
                        long duration = SECONDS.toMillis(SkillFactory.getSkill(ILArchMage.ICE_DEMON).getEffect(player.getSkillLevel(SkillFactory.getSkill(ILArchMage.ICE_DEMON))).getDuration());
                        monster.setTempEffectiveness(Element.FIRE, ElementalEffectiveness.WEAK, duration);
                    } else if (attack.skill == Outlaw.HOMING_BEACON || attack.skill == Corsair.BULLSEYE) {
                        StatEffect beacon = SkillFactory.getSkill(attack.skill).getEffect(player.getSkillLevel(attack.skill));
                        beacon.applyBeaconBuff(player, monster.getObjectId());
                    } else if (attack.skill == Outlaw.FLAME_THROWER) {
                        if (!monster.isBoss()) {
                            Skill type = SkillFactory.getSkill(Outlaw.FLAME_THROWER);
                            if (player.getSkillLevel(type) > 0) {
                                StatEffect DoT = type.getEffect(player.getSkillLevel(type));
                                MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.POISON, 1), type, null, false);
                                monster.applyStatus(player, monsterStatusEffect, true, DoT.getDuration(), false);
                            }
                        }
                    }

                    if (player.isAran()) {
                        if (player.getBuffedValue(BuffStat.WK_CHARGE) != null) {
                            Skill snowCharge = SkillFactory.getSkill(Aran.SNOW_CHARGE);
                            if (totDamageToOneMonster > 0) {
                                MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.SPEED, snowCharge.getEffect(player.getSkillLevel(snowCharge)).getX()), snowCharge, null, false);
                                long duration = SECONDS.toMillis(snowCharge.getEffect(player.getSkillLevel(snowCharge)).getY());
                                monster.applyStatus(player, monsterStatusEffect, false, duration);
                            }
                        }
                    }
                    if (player.getBuffedValue(BuffStat.HAMSTRING) != null) {
                        Skill hamstring = SkillFactory.getSkill(Bowmaster.HAMSTRING);
                        if (hamstring.getEffect(player.getSkillLevel(hamstring)).makeChanceResult()) {
                            MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.SPEED, hamstring.getEffect(player.getSkillLevel(hamstring)).getX()), hamstring, null, false);
                            long duration = SECONDS.toMillis(hamstring.getEffect(player.getSkillLevel(hamstring)).getY());
                            monster.applyStatus(player, monsterStatusEffect, false, duration);
                        }
                    }
                    if (player.getBuffedValue(BuffStat.SLOW) != null) {
                        Skill slow = SkillFactory.getSkill(Evan.SLOW);
                        if (slow.getEffect(player.getSkillLevel(slow)).makeChanceResult()) {
                            MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.SPEED, slow.getEffect(player.getSkillLevel(slow)).getX()), slow, null, false);
                            long duration = MINUTES.toMillis(slow.getEffect(player.getSkillLevel(slow)).getY());
                            monster.applyStatus(player, monsterStatusEffect, false, duration);
                        }
                    }
                    if (player.getBuffedValue(BuffStat.BLIND) != null) {
                        Skill blind = SkillFactory.getSkill(Marksman.BLIND);
                        if (blind.getEffect(player.getSkillLevel(blind)).makeChanceResult()) {
                            MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.ACC, blind.getEffect(player.getSkillLevel(blind)).getX()), blind, null, false);
                            long duration = SECONDS.toMillis(blind.getEffect(player.getSkillLevel(blind)).getY());
                            monster.applyStatus(player, monsterStatusEffect, false, duration);
                        }
                    }
                    if (job == 121 || job == 122) {
                        for (int charge = 1211005; charge < 1211007; charge++) {
                            Skill chargeSkill = SkillFactory.getSkill(charge);
                            if (player.isBuffFrom(BuffStat.WK_CHARGE, chargeSkill)) {
                                if (totDamageToOneMonster > 0) {
                                    if (charge == WhiteKnight.BW_ICE_CHARGE || charge == WhiteKnight.SWORD_ICE_CHARGE) {
                                        monster.setTempEffectiveness(Element.ICE, ElementalEffectiveness.WEAK, chargeSkill.getEffect(player.getSkillLevel(chargeSkill)).getY() * 1000);
                                        // 修复冰技能不冰怪的问题，关键是冰和火都没有对应的异常状态，对应的异常只有冻结。如果这里把ICE改了，那火怎么办？所以，还是先注释掉。
//                                        MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.FREEZE, chargeSkill.getEffect(player.getSkillLevel(chargeSkill)).getX()), chargeSkill, null, false);
//                                        long duration = SECONDS.toMillis(chargeSkill.getEffect(player.getSkillLevel(chargeSkill)).getY());
//                                        monster.applyStatus(player, monsterStatusEffect, false, duration);
                                        break;
                                    }
                                    if (charge == WhiteKnight.BW_FIRE_CHARGE || charge == WhiteKnight.SWORD_FIRE_CHARGE) {
                                        monster.setTempEffectiveness(Element.FIRE, ElementalEffectiveness.WEAK, chargeSkill.getEffect(player.getSkillLevel(chargeSkill)).getY() * 1000);
                                        break;
                                    }
                                }
                            }
                        }
                        if (job == 122) {
                            for (int charge = 1221003; charge < 1221004; charge++) {
                                Skill chargeSkill = SkillFactory.getSkill(charge);
                                if (player.isBuffFrom(BuffStat.WK_CHARGE, chargeSkill)) {
                                    if (totDamageToOneMonster > 0) {
                                        monster.setTempEffectiveness(Element.HOLY, ElementalEffectiveness.WEAK, chargeSkill.getEffect(player.getSkillLevel(chargeSkill)).getY() * 1000);
                                        break;
                                    }
                                }
                            }
                        }
                    } else if (player.getBuffedValue(BuffStat.COMBO_DRAIN) != null) {
                        Skill skill;
                        if (player.getBuffedValue(BuffStat.COMBO_DRAIN) != null) {
                            skill = SkillFactory.getSkill(21100005);
                            player.addHP(DamageLinesConfig.clampToInt((totDamage * skill.getEffect(player.getSkillLevel(skill)).getX()) / 100));
                        }
                    } else if (job == 412 || job == 422 || job == 1411) {
                        Skill type = SkillFactory.getSkill(player.getJob().getId() == 412 ? 4120005 : (player.getJob().getId() == 1411 ? 14110004 : 4220005));
                        if (player.getSkillLevel(type) > 0) {
                            StatEffect venomEffect = type.getEffect(player.getSkillLevel(type));
                            for (int i = 0; i < attackCount; i++) {
                                if (venomEffect.makeChanceResult()) {
                                    if (monster.getVenomMulti() < 3) {
                                        monster.setVenomMulti((monster.getVenomMulti() + 1));
                                        MonsterStatusEffect monsterStatusEffect = new MonsterStatusEffect(Collections.singletonMap(MonsterStatus.POISON, 1), type, null, false);
                                        monster.applyStatus(player, monsterStatusEffect, false, venomEffect.getDuration(), true);
                                    }
                                }
                            }
                        }
                    } else if (job >= 311 && job <= 322) {
                        if (!monster.isBoss()) {
                            Skill mortalBlow;
                            if (job == 311 || job == 312) {
                                mortalBlow = SkillFactory.getSkill(Ranger.MORTAL_BLOW);
                            } else {
                                mortalBlow = SkillFactory.getSkill(Sniper.MORTAL_BLOW);
                            }

                            int skillLevel = player.getSkillLevel(mortalBlow);
                            if (skillLevel > 0) {
                                StatEffect mortal = mortalBlow.getEffect(skillLevel);
                                long maximum = monster.getMaxHp();
                                long threshold = maximum / 100 * mortal.getX() + maximum % 100 * mortal.getX() / 100;
                                if (monster.getHp() <= threshold) {
                                    if (Randomizer.rand(1, 100) <= mortal.getY()) {
                                        dptAttackDamage += settle(player, map, monster, monster.getHp());
                                    }
                                }
                            }
                        }
                    }
                    if (attack.skill != 0) {
                        if (attackEffect.getFixDamage() != -1) {
                            if (totDamageToOneMonster != attackEffect.getFixDamage() && totDamageToOneMonster != 0) {
                                AutobanFactory.FIX_DAMAGE.autoban(player, totDamageToOneMonster + " damage");
                            }

                            int threeSnailsId = player.getJobType() * 10000000 + 1000;
                            if (attack.skill == threeSnailsId) {
                                if (GameConfig.getServerBoolean("use_ultra_three_snails")) {
                                    int skillLv = player.getSkillLevel(threeSnailsId);

                                    if (skillLv > 0) {
                                        AbstractPlayerInteraction api = player.getAbstractPlayerInteraction();

                                        int shellId = switch (skillLv) {
                                            case 1 -> ItemId.SNAIL_SHELL;
                                            case 2 -> ItemId.BLUE_SNAIL_SHELL;
                                            default -> ItemId.RED_SNAIL_SHELL;
                                        };

                                        if (api.haveItem(shellId, 1)) {
                                            api.gainItem(shellId, (short) -1, false);
                                            totDamageToOneMonster *= player.getLevel();
                                        } else {
                                            player.dropMessage(5, "你的蜗牛壳已经用完了，无法使用蜗牛投掷术。");  //蜗牛壳消耗完了
                                            totDamageToOneMonster = 0;
                                        }
                                    } else {
                                        totDamageToOneMonster = 0;
                                    }
                                }
                            }
                        }
                    }
                    if (totDamageToOneMonster > 0 && attackEffect != null) {
                        Map<MonsterStatus, Integer> attackEffectStati = attackEffect.getMonsterStati();
                        if (!attackEffectStati.isEmpty()) {
                            if (attackEffect.makeChanceResult()) {
                                monster.applyStatus(player, new MonsterStatusEffect(attackEffectStati, theSkill, null, false), attackEffect.isPoison(), attackEffect.getDuration());
                            }
                        }
                    }
                    if (scripted) {
                        // 这两招只在动画落地时结算一次。普通怪的保留 1 HP 语义按落地时的 HP 重算。
                        if (monster.isAlive() && totDamageToOneMonster > 0) {
                            long bossDamage = 0;
                            if (monster.isBoss()) {
                                int base = player.calculateMaxBaseDamage(player.getTotalWatk());
                                long raw = Math.round(base * (attackEffect.getDamage() / 100.0) * (0.8 + Math.random() * 0.2));
                                bossDamage = Math.min(DamageLinesConfig.clampDamage(raw), player.computeEffectiveDamageCap());
                            }
                            delayed.add(new PendingVHit(monster, bossDamage));
                        }
                        continue;
                    }

                    if (attack.skill == Aran.BODY_PRESSURE) {
                        map.broadcastMessage(PacketCreator.damageMonster(oned, totDamageToOneMonster, player.getDamageSkin()));
                    }
                    long dealt = settle(player, map, monster, totDamageToOneMonster);
                    if (dealt > 0 && landedLines > 0) ice.landed();
                    else ice.close();
                    if (dealt <= 0) continue;
                    dptAttackDamage += dealt;
                    if (player.isBattleStatsActive()) player.addBattleStatsAggroDamage(dealt);
                    if (immune) {
                        // 武魔反伤同时携带免疫，保留一次反伤，但不触发额外段或核心。
                        reflectOnce(player, map, monster, attack.magic);
                        continue;
                    }
                    if (landedLines == 0) continue;
                    player.cannonSlumber().onHit(player, monster);
                    positiveLines.put(oned, landedLines);
                    // 主伤已含光环。仅补发可视差值，不另扣血、不改原攻击包或核心的命中段数。
                    if (auraLines != null && attack.skill != Aran.BODY_PRESSURE) {
                        for (long gain : auraLines) {
                            map.broadcastMessage(PacketCreator.damageMonster(oned, gain, player.getDamageSkin()), monster.getPosition());
                        }
                    }
                    // 保留固定额外伤害的击杀飘字。每目标一次，已移除目标不再扣血。
                    long extraDmg = Math.min(DamageLinesConfig.clampDamage(player.getCombatStatProfile().extraDamage),
                            Math.max(0L, player.computeEffectiveDamageCap()));
                    long fixedDealt = 0;
                    if (extraDmg > 0) {
                        map.broadcastMessage(PacketCreator.damageMonster(oned, extraDmg, player.getDamageSkin()), monster.getPosition());
                        fixedDealt = settle(player, map, monster, extraDmg);
                    }
                    long elemental = applyElementalBonusDamage(player, monster, map, attack.skill, nativeElement, dealt);
                    dptAttackDamage += fixedDealt + elemental;
                    // 2026-11-29 天赋系统：裂变——攻击主目标时把一段伤害分裂到附近单位。
                    // 复用 damageMonsterWithSkill 的 broadcast+damageMonster 范式，但不写回 attack.allDamage、
                    // 不改 attack.numAttacked（天然规避 DAMAGE_HACK/MOB_COUNT/FIX_DAMAGE autoban）。
                    // 参数：半径150px(平方22500)、目标数6含主(额外5)、比例每级10%封顶50%。
                    try {
                        int riftLv = player.getTalentLevels().getOrDefault(
                                org.gms.combat.provider.TalentConfig.T_RIFT, 0);
                        if (riftLv > 0 && totDamageToOneMonster > 0) {
                            int ratio = org.gms.combat.provider.TalentConfig.riftRatio(riftLv);
                            long splitDamage = Math.max(1L, totDamageToOneMonster * ratio / 100L);
                            List<MapObject> nearby = map.getMapObjectsInRange(
                                    monster.getPosition(),
                                    org.gms.combat.provider.TalentConfig.RIFT_RADIUS
                                            * org.gms.combat.provider.TalentConfig.RIFT_RADIUS,
                                    Arrays.asList(MapObjectType.MONSTER));
                            int split = 0;
                            for (MapObject mo : nearby) {
                                if (split >= org.gms.combat.provider.TalentConfig.RIFT_TARGETS - 1) break; // 含主目标，额外5
                                if (!(mo instanceof Monster near) || near.getObjectId() == monster.getObjectId()
                                        || !near.isAlive()) continue;
                                map.broadcastMessage(PacketCreator.damageMonster(
                                        near.getObjectId(), (int) Math.min(splitDamage, Integer.MAX_VALUE),
                                        player.getDamageSkin()), near.getPosition());
                                dptAttackDamage += settle(player, map, near, splitDamage);
                                split++;
                            }
                        }
                    } catch (Throwable ignored) {
                        // 天赋未就绪/遍历异常时跳过分裂，不影响主目标结算
                    }
                    reflectOnce(player, map, monster, attack.magic);
                }
            }
            if (teleportBeforePosForDistanceCheck != null) {
                player.consumeTeleportDistanceCheckContext();
            }
            if (movementBeforePosForDistanceCheck != null) {
                player.consumeMovementDistanceCheckContext();
            }
            if (distanceHackWorstMonster != null) {
                String bboxInfo = buildBboxInfo(
                        player,
                        distanceHackWorstMonster,
                        distanceHackWorstUseBbox,
                        distanceHackWorstCheckPos,
                        teleportBeforePosForDistanceCheck,
                        movementBeforePosForDistanceCheck,
                        distanceHackWorstUsedTeleportContext,
                        distanceHackWorstUsedMovementContext
                );
                AutobanFactory.DISTANCE_HACK.addPoint(
                        player.getAutoBanManager(),
                        "Player: " + player.getName()
                                + " maxDistanceSqToMob: " + distanceHackWorstDistance
                                + " thresholdSq: " + distanceHackWorstThreshold
                                + " SID: " + attack.skill
                                + " MID: " + distanceHackWorstMonster.getId()
                                + " " + bboxInfo
                );
                log.warn(
                        "Player: {} maxDistanceSqToMob: {} thresholdSq: {} SID: {} MID: {} {}",
                        player.getName(),
                        distanceHackWorstDistance,
                        distanceHackWorstThreshold,
                        attack.skill,
                        distanceHackWorstMonster.getId(),
                        bboxInfo
                );
            }
            if (!delayed.isEmpty()) applyDelayedHits(player, map, attack.skill, delayed);
            if (dptAttackDamage > 0) player.dptOnDamage(attack.skill, dptAttackDamage);
            notifyHits(player, map, attack.skill, positiveLines);
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            ice.close();
        }
    }

    /**
     * 元素属性伤害系统：主伤害元素倍率与独立追伤段结算。
     *
     * <p>主伤害由客户端按技能原生元素（或继承左轮）结算，服务端在反作弊上限中补回元素克制倍率；
     * 追伤段由服务端权威计算并广播 0x374F（攻击者与同图玩家均可见）+ 真扣血。
     */
    static long applyElementalBonusDamage(Character player, Monster monster, MapleMap map,
                                                  int skillId, Element nativeSkillElement, long baseMainDmg) {
        ElementalEnchantService service = ElementalEnchantService.getInstance();
        if (service == null || baseMainDmg <= 0 || monster == null || map == null || !monster.isAlive()
                || map.getMonsterByOid(monster.getObjectId()) != monster) {
            return 0;
        }
        ElementalConfig cfg = ElementalConfig.load();
        if (!cfg.isEnabled()) {
            return 0;
        }
        ElementalSnapshot snap = service.getSnapshot(player);
        // 牧师治愈术 2301002：WZ elemAttr 可能为 P，按系统裁决视为 HOLY
        ElementCode skillElem = skillId == Cleric.HEAL
                ? ElementCode.HOLY
                : ElementCode.fromElement(nativeSkillElement);
        ElementCode chargeElem = ElementalEnchantService.wkChargeElement(player);
        ElementalDamageResult result = ElementalSettledDamage.resolve(
                snap, skillElem, chargeElem, baseMainDmg,
                code -> monster.getElementalEffectiveness(code.toElement()), cfg);
        if (result.getBonusDamage() <= 0) {
            return 0;
        }
        long charCap = Math.max(0L, player.computeEffectiveDamageCap());
        long bonusDmg = Math.min(DamageLinesConfig.clampDamage(result.getBonusDamage()), charCap);
        if (bonusDmg <= 0) {
            return 0;
        }
        return map.hitMonsterWithFeedback(player, monster, bonusDmg, applied ->
                map.broadcastMessage(PacketCreator.elementBonusDamage(player.getId(), monster.getObjectId(),
                        result.getActiveElemCode(), result.getBonusTag(), applied,
                        (byte) (result.isSameOrigin() ? 1 : 0), player.getDamageSkin()))).damage();
    }

    /** 反作弊上限补回元素克制倍率，避免合法高元素暴击误判 DAMAGE_HACK。 */
    private static double elementalAntiCheatMultiplier(Character chr, int skillId,
                                                       Element nativeSkillElement, Monster monster) {
        ElementalEnchantService service = ElementalEnchantService.getInstance();
        if (service == null || monster == null || !ElementalConfig.load().isEnabled()) {
            return 1.0;
        }
        ElementalSnapshot snap = service.getSnapshot(chr);
        if (snap.getActiveElem() == 0 && ElementalEnchantService.wkChargeElement(chr) == ElementCode.NEUTRAL) {
            return 1.0;
        }
        ElementCode skillElem = skillId == Cleric.HEAL
                ? ElementCode.HOLY
                : ElementCode.fromElement(nativeSkillElement);
        ElementCode chargeElem = ElementalEnchantService.wkChargeElement(chr);
        ElementalDamageResult result = ElementalDamageResolver.resolve(
                snap, skillElem, chargeElem, 1L,
                code -> monster.getElementalEffectiveness(code.toElement()), ElementalConfig.load());
        return Math.max(1.0, result.getMainMult());
    }

    /** 逐段取整再封顶。只返回光环净增量，不能压低原主段或放大免疫保底。 */
    static long auraGain(long line, double multiplier, long cap) {
        if (line <= 1 || multiplier <= 1 || !Double.isFinite(multiplier) || line >= cap) return 0;
        return Math.max(0, Math.min(cap, Math.round(line * multiplier)) - line);
    }

    /** 与五转共用地图实扣回执。零伤仍交给原金字塔判定 MISS，不产生后续效果。 */
    static long settle(Character owner, MapleMap map, Monster mob, long request) {
        if (request < 0 || !mob.isAlive() || map.getMonsterByOid(mob.getObjectId()) != mob) return 0;
        return map.hitMonster(owner, mob, request).damage();
    }

    static int reflectOnce(Character owner, MapleMap map, Monster mob, boolean magic) {
        MonsterStatus status = magic ? MonsterStatus.MAGIC_REFLECT : MonsterStatus.WEAPON_REFLECT;
        if (!owner.isAlive() || owner.getMap() != map || !mob.isBuffed(status)) return 0;
        // 反射与免疫通常共存。优先采用当前生效的技能等级，避免逐一遍历同类技能重复反伤。
        MonsterStatusEffect active = mob.getStati(status);
        MobSkill counter = active == null ? null : active.getMobSkill();
        MobSkillType single = magic ? MobSkillType.MAGIC_COUNTER : MobSkillType.PHYSICAL_COUNTER;
        if (counter == null) {
            for (MobSkillId id : mob.getSkills()) {
                if (id.type() != MobSkillType.PHYSICAL_AND_MAGIC_COUNTER && id.type() != single) continue;
                counter = MobSkillFactory.getMobSkillOrThrow(id.type(), id.level());
                break;
            }
        }
        if (counter == null) return 0;
        int damage = magic && counter.getType() == MobSkillType.PHYSICAL_AND_MAGIC_COUNTER
                ? counter.getY() : counter.getX();
        if (damage <= 0) return 0;
        owner.addHP(-damage);
        map.broadcastMessage(owner, PacketCreator.damagePlayer(0, mob.getId(), owner.getId(), damage,
                0, 0, false, 0, true, mob.getObjectId(), 0, 0), true);
        return damage;
    }

    static void notifyHits(Character owner, MapleMap map, int skill, Map<Integer, Integer> actual) {
        if (actual.isEmpty() || !owner.isAlive() || owner.getMap() != map || map.getCharacterById(owner.getId()) != owner) return;
        VSkillCast.ownerAttacked(owner, skill, actual);
        VCoreEvents.attack(owner, actual);
        if (skill > 0) VCoreEvents.skill(owner);
    }

    record PendingVHit(Monster mob, long bossDamage) {}

    private static void applyDelayedHits(Character owner, MapleMap map, int skill, List<PendingVHit> hits) {
        int delay = skill == Paladin.HEAVENS_HAMMER ? 1777 : SkillFactory.getSkill(skill).getAnimationTime();
        Runnable land = () -> landDelayed(owner, map, skill, hits);
        if (delay > 0) TimerManager.getInstance().schedule(land, delay);
        else land.run();
    }

    /** 神圣之锤和终极冰暴的原生扣血覆盖普通伤害。只在实际落地后统计和通知一次。 */
    static void landDelayed(Character owner, MapleMap map, int skill, List<PendingVHit> hits) {
        Set<Integer> visited = new HashSet<>();
        Map<Integer, Integer> actual = new LinkedHashMap<>();
        long total = 0;
        for (var hit : hits) {
            if (!owner.isAlive() || owner.getMap() != map || map.getCharacterById(owner.getId()) != owner
                    || owner.isChangingMaps() || map.isOwnershipRestricted(owner)) break;
            Monster target = hit.mob();
            int oid = target.getObjectId();
            if (map.getMonsterByOid(oid) != target || !target.isAlive()
                    || target.isSealedBalrogBody() || !visited.add(oid)) continue;
            if (target.isBuffed(MonsterStatus.WEAPON_IMMUNITY)) {
                reflectOnce(owner, map, target, false);
                continue;
            }
            long damage = target.isBoss() ? hit.bossDamage() : target.getHp() - (skill == Paladin.HEAVENS_HAMMER ? 1 : 0);
            if (damage <= 0) continue;
            map.broadcastMessage(PacketCreator.damageMonster(oid, damage, owner.getDamageSkin()), target.getPosition());
            boolean leaveOne = !target.isBoss() && skill == Paladin.HEAVENS_HAMMER;
            long dealt = leaveOne ? map.hitMonster(owner, target, damage, true).damage() : settle(owner, map, target, damage);
            if (dealt <= 0) continue;
            total += Math.min(Long.MAX_VALUE - total, dealt);
            if (owner.isBattleStatsActive()) owner.addBattleStatsAggroDamage(dealt);
            actual.put(oid, 1);
            reflectOnce(owner, map, target, false);
        }
        if (total > 0) owner.dptOnDamage(skill, total);
        notifyHits(owner, map, skill, actual);
    }


    /**
     * 读一条伤害行并归一成「符号编码暴击的 long」：
     * 正值=普通，负值=暴击（绝对值为真实伤害）。
     *
     * <p>legacy 4 字节/行：int 负数沿用旧服务端 -Integer.MAX_VALUE + d - 1 编码，
     * 这里用低 31 位还原成精确真实值（旧 applyAttack 的 +MAX_VALUE 会少 1 点）。
     * 12 字节/行：int32 vanillaLine（含 0x80000000 暴击位与 INT_MAX 哨兵）
     * + int64 真实值；真实值恒非负，异常包回退到 vanilla 的低 31 位。
     */
    private static Long readDamageLine(InPacket p) {
        int vanilla = p.readInt();
        boolean critical = vanilla < 0;
        long real;

        if (DamageLinesConfig.isLongLines()) {
            long raw = p.readLong();
            real = DamageLinesConfig.clampDamage(raw);

            if (real <= 0) {
                real = DamageLinesConfig.clampDamage(vanilla & 0x7FFFFFFFL);
            }
        } else {
            real = critical ? (vanilla & 0x7FFFFFFFL) : (long) Math.max(0, vanilla);
        }

        return critical ? -real : real;
    }

    protected AttackInfo parseDamage(InPacket p, Character chr, boolean ranged, boolean magic) {
        //2C 00 00 01 91 A1 12 00 A5 57 62 FC E2 75 99 10 00 47 80 01 04 01 C6 CC 02 DD FF 5F 00


        AttackInfo ret = new AttackInfo();
        p.readByte();
        ret.numAttackedAndDamage = p.readByte();
        ret.numAttacked = (ret.numAttackedAndDamage >>> 4) & 0xF;
        ret.numDamage = ret.numAttackedAndDamage & 0xF;
        ret.allDamage = new HashMap<>();
        ret.skill = p.readInt();
        ret.ranged = ranged;
        ret.magic = magic;

        if (ret.skill == HeroOrigin.FINISH || ret.skill == HeroOrigin.SLASH && (ranged || magic || chr.getJob() != Job.HERO)) {
            chr.sendPacket(PacketCreator.enableActions());
            return null;
        }
        if (BlessedHammer.handles(ret.skill) || VSkillCast.handles(ret.skill)) {
            // 服务器逐轮结算的攻击不能叠加客户端直发的普通攻击包。
            chr.sendPacket(PacketCreator.enableActions());
            return null;
        }
        if (Job.isMercedes(ret.skill / 10000)) {
            ret.skilllevel = MercedesSkillUse.attackLevel(chr, SkillFactory.getSkill(ret.skill),
                    ranged, magic, ret.numAttacked, ret.numDamage);
            if (ret.skilllevel == 0 || chr.skillIsCooling(ret.skill)) {
                chr.sendPacket(PacketCreator.enableActions());
                return null;
            }
        } else if (ret.skill == PathfinderTraining.CARDINAL_DELUGE) {
            ret.skilllevel = PathfinderSkillUse.cardinalLevel(chr, SkillFactory.getSkill(ret.skill),
                    ranged, magic, ret.numAttacked, ret.numDamage);
            if (ret.skilllevel == 0 || chr.skillIsCooling(ret.skill)) {
                chr.sendPacket(PacketCreator.enableActions());
                return null;
            }
        } else if (CannoneerSkillUse.handles(ret.skill)) {
            Skill cannonSkill = SkillFactory.getSkill(ret.skill);
            ret.skilllevel = CannoneerSkillUse.attackLevel(chr, cannonSkill, magic);
            if (!ranged || ret.skilllevel == 0
                    || ret.numDamage > cannonSkill.getEffect(ret.skilllevel).getAttackCount(chr)
                    || ret.numAttacked > cannonSkill.getEffect(ret.skilllevel).getMobCount(chr)) {
                chr.sendPacket(PacketCreator.enableActions());
                return null;
            }
        } else if (VSkillUse.isFifthJob(ret.skill)) {
            Skill fifthSkill = SkillFactory.getSkill(ret.skill);
            ret.skilllevel = VSkillUse.level(chr, fifthSkill);
            if (ret.skilllevel <= 0 || chr.skillIsCooling(ret.skill)
                    || !fifthSkill.getEffect(ret.skilllevel).canPayVSkillCost(chr)) {
                chr.sendPacket(PacketCreator.enableActions());
                return null;
            }
        } else if (HexaSkillUse.isActive(ret.skill)) {
            Skill hexaSkill = SkillFactory.getSkill(ret.skill);
            ret.skilllevel = HexaSkillUse.level(chr, hexaSkill);
            StatEffect effect = ret.skilllevel == 0 ? null : hexaSkill.getEffect(ret.skilllevel);
            if (effect == null || chr.skillIsCooling(ret.skill) || !ret.validHexaCounts(chr, effect)
                    || !effect.canPayVSkillCost(chr)) {
                chr.sendPacket(PacketCreator.enableActions());
                return null;
            }
        } else if (ret.skill > 0) {
            ret.skilllevel = chr.getSkillLevel(ret.skill);
            if (ret.skilllevel == 0 && (Skill.isVSkill(ret.skill)
                    || GameConstants.isPqSkillMap(chr.getMapId()) && GameConstants.isPqSkill(ret.skill))) {
                ret.skilllevel = 1;
            }
        }

        detectionAttackInterval(chr, ret);

        if (ret.skill == Evan.ICE_BREATH || ret.skill == Evan.FIRE_BREATH || ret.skill == FPArchMage.BIG_BANG || ret.skill == ILArchMage.BIG_BANG || ret.skill == Bishop.BIG_BANG || ret.skill == Gunslinger.GRENADE || ret.skill == Brawler.CORKSCREW_BLOW || ret.skill == ThunderBreaker.CORKSCREW_BLOW || ret.skill == NightWalker.POISON_BOMB) {
            ret.charge = p.readInt();
        } else {
            ret.charge = 0;
        }

        p.skip(8);
        ret.display = p.readByte();
        ret.direction = p.readByte();
        ret.stance = p.readByte();
        if (ret.skill == ChiefBandit.MESO_EXPLOSION) {
            if (ret.numAttackedAndDamage == 0) {
                p.skip(10);
                int bullets = p.readByte();
                for (int j = 0; j < bullets; j++) {
                    int mesoid = p.readInt();
                    p.skip(1);
                    ret.allDamage.put(mesoid, null);
                }
                return ret;
            } else {
                p.skip(6);
            }
            for (int i = 0; i < ret.numAttacked + 1; i++) {
                int oid = p.readInt();
                if (i < ret.numAttacked) {
                    p.skip(12);
                    int bullets = p.readByte();
                    List<Long> allDamageNumbers = new ArrayList<>();
                    for (int j = 0; j < bullets; j++) {
                        allDamageNumbers.add(readDamageLine(p));
                    }
                    ret.allDamage.put(oid, allDamageNumbers);
                    p.skip(4);
                } else {
                    int bullets = p.readByte();
                    for (int j = 0; j < bullets; j++) {
                        int mesoid = p.readInt();
                        p.skip(1);
                        ret.allDamage.put(mesoid, null);
                    }
                }
            }
            ret.freezeSealedTargets(chr.getMap());
            return ret;
        }
        if (ranged) {
            p.readByte();
            ret.speed = p.readByte();
            p.readByte();
            ret.rangedirection = p.readByte();
            p.skip(7);
            if (ret.skill == Bowmaster.HURRICANE || ret.skill == Marksman.PIERCING_ARROW || ret.skill == Corsair.RAPID_FIRE || ret.skill == WindArcher.HURRICANE) {
                p.skip(4);
            }
        } else {
            p.readByte();
            ret.speed = p.readByte();
            p.skip(4);
        }

        // Find the base damage to base futher calculations on.
        // Several skills have their own formula in this section.
        long calcDmgMax;

        if (magic && ret.skill != 0) {   // thanks onechord for noticing a few false positives stemming from maxdmg as 0
            calcDmgMax = (long) (Math.ceil((chr.getTotalMagic() * Math.ceil(chr.getTotalMagic() / 1000.0) + chr.getTotalMagic()) / 30.0) + Math.ceil(chr.getTotalInt() / 200.0));
        } else if (ret.skill == Rogue.LUCKY_SEVEN || ret.skill == NightWalker.LUCKY_SEVEN || ret.skill == NightLord.TRIPLE_THROW) {
            calcDmgMax = (long) ((chr.getTotalLuk() * 5) * Math.ceil(chr.getTotalWatk() / 100.0));
        } else if (ret.skill == DragonKnight.DRAGON_ROAR) {
            calcDmgMax = (long) ((chr.getTotalStr() * 4 + chr.getTotalDex()) * Math.ceil(chr.getTotalWatk() / 100.0));
        } else if (ret.skill == NightLord.VENOMOUS_STAR || ret.skill == Shadower.VENOMOUS_STAB) {
            calcDmgMax = (long) (Math.ceil((18.5 * (chr.getTotalStr() + chr.getTotalLuk()) + chr.getTotalDex() * 2) / 100.0) * chr.calculateMaxBaseDamage(chr.getTotalWatk()));
        } else {
            calcDmgMax = chr.calculateMaxBaseDamage(chr.getTotalWatk());
        }

        StatEffect effect = null;
        if (ret.skill != 0) {
            Skill skill = SkillFactory.getSkill(ret.skill);
            // [TMS282 2026-12-06] 防越界：VSkill/Hexa 空壳 img 的 effects 可能为空，
            // 或脚本赋级(30)超过实际 effects 数量 → getEffect(level-1) IndexOutOfBounds 被外层 catch 吞掉无伤害。
            // clamp 到 [1, maxLevel]；maxLevel<=0(全空壳)时 effect 保持 null，由后续逻辑降级。
            int effectLevel = ret.skilllevel;
            if (skill != null && skill.getMaxLevel() > 0) {
                effectLevel = Math.max(1, Math.min(effectLevel, skill.getMaxLevel()));
            }
            effect = (skill != null && skill.getMaxLevel() > 0) ? skill.getEffect(effectLevel) : null;

            if (magic) {
                // Since the skill is magic based, use the magic formula
                if (chr.getJob() == Job.IL_ARCHMAGE || chr.getJob() == Job.IL_MAGE) {
                    int skillLvl = chr.getSkillLevel(ILMage.ELEMENT_AMPLIFICATION);
                    if (skillLvl > 0) {
                        calcDmgMax = calcDmgMax * SkillFactory.getSkill(ILMage.ELEMENT_AMPLIFICATION).getEffect(skillLvl).getY() / 100;
                    }
                } else if (chr.getJob() == Job.FP_ARCHMAGE || chr.getJob() == Job.FP_MAGE) {
                    int skillLvl = chr.getSkillLevel(FPMage.ELEMENT_AMPLIFICATION);
                    if (skillLvl > 0) {
                        calcDmgMax = calcDmgMax * SkillFactory.getSkill(FPMage.ELEMENT_AMPLIFICATION).getEffect(skillLvl).getY() / 100;
                    }
                } else if (chr.getJob() == Job.BLAZEWIZARD3 || chr.getJob() == Job.BLAZEWIZARD4) {
                    int skillLvl = chr.getSkillLevel(BlazeWizard.ELEMENT_AMPLIFICATION);
                    if (skillLvl > 0) {
                        calcDmgMax = calcDmgMax * SkillFactory.getSkill(BlazeWizard.ELEMENT_AMPLIFICATION).getEffect(skillLvl).getY() / 100;
                    }
                } else if (chr.getJob() == Job.EVAN7 || chr.getJob() == Job.EVAN8 || chr.getJob() == Job.EVAN9 || chr.getJob() == Job.EVAN10) {
                    int skillLvl = chr.getSkillLevel(Evan.MAGIC_AMPLIFICATION);
                    if (skillLvl > 0) {
                        calcDmgMax = calcDmgMax * SkillFactory.getSkill(Evan.MAGIC_AMPLIFICATION).getEffect(skillLvl).getY() / 100;
                    }
                }

                // 282 五转魔法以 common.damage 的百分比计，套用 083 的 mad 会把上限乘为 0。
                if (VSkillUse.isFifthJob(ret.skill) || ret.isHexaAttack()) {
                    calcDmgMax = calcDmgMax * effect.getDamage() / 100;
                } else {
                    calcDmgMax *= effect.getMatk();
                }
                if (ret.skill == Cleric.HEAL) {
                    // This formula is still a bit wonky, but it is fairly accurate.
                    calcDmgMax = (int) Math.round((chr.getTotalInt() * 4.8 + chr.getTotalLuk() * 4) * chr.getTotalMagic() / 1000);
                    calcDmgMax = calcDmgMax * effect.getHp() / 100;

                    ret.speed = 7;
                }
            } else if (ret.skill == Hermit.SHADOW_MESO) {
                // Shadow Meso also has its own formula
                calcDmgMax = effect.getMoneyCon() * 10;
                calcDmgMax = (int) Math.floor(calcDmgMax * 1.5);
            } else {
                // Normal damage formula for skills
                calcDmgMax = CannoneerSkillUse.ranged(ret.skill)
                        ? (long) Math.ceil(calcDmgMax * CannoneerSkillUse.damageRate(chr, ret.skill, effect.getDamage()) / 100.0)
                        : calcDmgMax * effect.getDamage() / 100;
            }
        }

        Integer comboBuff = chr.getBuffedValue(BuffStat.COMBO);
        if (comboBuff != null && comboBuff > 0) {
            int oid = chr.isCygnus() ? DawnWarrior.COMBO : Crusader.COMBO;
            int advcomboid = chr.isCygnus() ? DawnWarrior.ADVANCED_COMBO : Hero.ADVANCED_COMBO;

            if (comboBuff > 6) {
                // Advanced Combo
                StatEffect ceffect = SkillFactory.getSkill(advcomboid).getEffect(chr.getSkillLevel(advcomboid));
                calcDmgMax = (long) Math.floor(calcDmgMax * (ceffect.getDamage() + 50) / 100 + 0.20 + (comboBuff - 5) * 0.04);
            } else {
                // Normal Combo
                int skillLv = chr.getSkillLevel(oid);
                if (skillLv <= 0 || chr.isGM()) {
                    skillLv = SkillFactory.getSkill(oid).getMaxLevel();
                }

                if (skillLv > 0) {
                    StatEffect ceffect = SkillFactory.getSkill(oid).getEffect(skillLv);
                    calcDmgMax = (long) Math.floor(calcDmgMax * (ceffect.getDamage() + 50) / 100 + Math.floor((comboBuff - 1) * (skillLv / 6)) / 100);
                }
            }

            if (GameConstants.isFinisherSkill(ret.skill)) {
                // Finisher skills do more damage based on how many orbs the player has.
                int orbs = comboBuff - 1;
                if (orbs == 2) {
                    calcDmgMax *= 1.2;
                } else if (orbs == 3) {
                    calcDmgMax *= 1.54;
                } else if (orbs == 4) {
                    calcDmgMax *= 2;
                } else if (orbs >= 5) {
                    calcDmgMax *= 2.5;
                }
            }
        }

        if (chr.getEnergyBar() == 15000) {
            int energycharge = chr.isCygnus() ? ThunderBreaker.ENERGY_CHARGE : Marauder.ENERGY_CHARGE;
            StatEffect ceffect = SkillFactory.getSkill(energycharge).getEffect(chr.getSkillLevel(energycharge));
            calcDmgMax *= (100 + ceffect.getDamage()) / 100;
        }

        int bonusDmgBuff = 100;
        for (PlayerBuffValueHolder pbvh : chr.getAllBuffs()) {
            int bonusDmg = pbvh.effect.getDamage() - 100;
            bonusDmgBuff += bonusDmg;
        }

        if (bonusDmgBuff != 100) {
            float dmgBuff = bonusDmgBuff / 100.0f;
            calcDmgMax = (long) Math.ceil(calcDmgMax * dmgBuff);
        }

        if (chr.getMapId() >= MapId.ARAN_TUTORIAL_START && chr.getMapId() <= MapId.ARAN_TUTORIAL_MAX) {
            calcDmgMax += 80000; // Aran Tutorial.
        }

        boolean canCrit = Job.isCannoneer(chr.getJob().getId()) || chr.getJob().isA((Job.BOWMAN)) || chr.getJob().isA(Job.THIEF) || chr.getJob().isA(Job.NIGHTWALKER1) || chr.getJob().isA(Job.WINDARCHER1) || chr.getJob() == Job.ARAN3 || chr.getJob() == Job.ARAN4 || chr.getJob() == Job.MARAUDER || chr.getJob() == Job.BUCCANEER;

        StatEffect sharpEyesEffect = chr.getBuffEffect(BuffStat.SHARP_EYES);
        if (sharpEyesEffect != null) {
            // Any class that has sharp eyes can crit. Also, since it stacks with normal crit go ahead
            // and calc it in.
            canCrit = true;
            // 精确火眼按照当前等级计算伤害，而不是直接粗暴的取满级1.4，如果技改了wz，也能完全适配
            calcDmgMax = (long) Math.ceil(sharpEyesEffect.getY() / 100.0 * calcDmgMax);
        }

        boolean shadowPartner = chr.getBuffEffect(BuffStat.SHADOWPARTNER) != null;

        if (ret.skill != 0) {
            // 2026-12-04 P0 同类NPE修复：getAttackEffect 在 skillLevel=0（:102-104）或
            // display>80 且无 action（:105-110）时返回 null，直接 .getFixDamage() 崩，
            // 整条伤害结算中断（"发包但怪不死"）。与 :593 monsterStatus NPE 同模式。
            // 加 null 守卫：取不到 effect 时跳过固定伤害覆盖，走正常 calcDmgMax。
            var atkEff = ret.getAttackEffect(chr, SkillFactory.getSkill(ret.skill));
            if (atkEff != null) {
                int fixed = atkEff.getFixDamage();
                if (fixed > 0) {
                    calcDmgMax = fixed;
                }
            }
        }
        for (int i = 0; i < ret.numAttacked; i++) {
            int oid = p.readInt();
            p.skip(14);
            List<Long> allDamageNumbers = new ArrayList<>();
            Monster monster = chr.getMap().getMonsterByOid(oid);

            if (chr.getBuffEffect(BuffStat.WK_CHARGE) != null) {
                // Charge, so now we need to check elemental effectiveness
                int sourceID = chr.getBuffSource(BuffStat.WK_CHARGE);
                int level = chr.getBuffedValue(BuffStat.WK_CHARGE);
                if (monster != null) {
                    if (sourceID == WhiteKnight.BW_FIRE_CHARGE || sourceID == WhiteKnight.SWORD_FIRE_CHARGE) {
                        if (monster.getStats().getEffectiveness(Element.FIRE) == ElementalEffectiveness.WEAK) {
                            calcDmgMax *= 1.05 + level * 0.015;
                        }
                    } else if (sourceID == WhiteKnight.BW_ICE_CHARGE || sourceID == WhiteKnight.SWORD_ICE_CHARGE) {
                        if (monster.getStats().getEffectiveness(Element.ICE) == ElementalEffectiveness.WEAK) {
                            calcDmgMax *= 1.05 + level * 0.015;
                        }
                    } else if (sourceID == WhiteKnight.BW_LIT_CHARGE || sourceID == WhiteKnight.SWORD_LIT_CHARGE) {
                        if (monster.getStats().getEffectiveness(Element.LIGHTING) == ElementalEffectiveness.WEAK) {
                            calcDmgMax *= 1.05 + level * 0.015;
                        }
                    } else if (sourceID == Paladin.BW_HOLY_CHARGE || sourceID == Paladin.SWORD_HOLY_CHARGE) {
                        if (monster.getStats().getEffectiveness(Element.HOLY) == ElementalEffectiveness.WEAK) {
                            calcDmgMax *= 1.2 + level * 0.015;
                        }
                    }
                } else {
                    // Since we already know the skill has an elemental attribute, but we dont know if the monster is weak or not, lets
                    // take the safe approach and just assume they are weak.
                    calcDmgMax *= 1.5;
                }
            }

            if (ret.skill != 0) {
                Skill skill = SkillFactory.getSkill(ret.skill);
                if (skill.getElement() != Element.NEUTRAL && chr.getBuffedValue(BuffStat.ELEMENTAL_RESET) == null) {
                    // The skill has an element effect, so we need to factor that in.
                    if (monster != null) {
                        ElementalEffectiveness eff = monster.getElementalEffectiveness(skill.getElement());
                        if (eff == ElementalEffectiveness.WEAK) {
                            calcDmgMax *= 1.5;
                        } else if (eff == ElementalEffectiveness.STRONG) {
                            //calcDmgMax *= 0.5;
                        }
                    } else {
                        // Since we already know the skill has an elemental attribute, but we dont know if the monster is weak or not, lets
                        // take the safe approach and just assume they are weak.
                        calcDmgMax *= 1.5;
                    }
                }
                if (ret.skill == FPWizard.POISON_BREATH || ret.skill == FPMage.POISON_MIST || ret.skill == FPArchMage.FIRE_DEMON || ret.skill == ILArchMage.ICE_DEMON) {
                    if (monster != null) {
                        // Turns out poison is completely server side, so I don't know why I added this. >.<
                        //calcDmgMax = monster.getHp() / (70 - chr.getSkillLevel(skill));
                    }
                } else if (ret.skill == Hermit.SHADOW_WEB) {
                    if (monster != null) {
                        calcDmgMax = monster.getHp() / (50 - chr.getSkillLevel(skill));
                    }
                } else if (ret.skill == Hermit.SHADOW_MESO) {
                    if (monster != null) {
                        monster.debuffMob(Hermit.SHADOW_MESO);
                    }
                } else if (ret.skill == Aran.BODY_PRESSURE) {
                    if (monster != null) {
                        long bodyPressureDmg = (long) Math.ceil((double) monster.getMaxHp() * SkillFactory.getSkill(Aran.BODY_PRESSURE).getEffect(ret.skilllevel).getDamage() / 100.0);
                        if (bodyPressureDmg > calcDmgMax) {
                            calcDmgMax = bodyPressureDmg;
                        }
                    }
                }
            }

            // 战斗属性 Profile：在 calcDmgMax 上限里补回客户端未算的乘区（attack%/damage%/fd%/无视防御），
            // 否则开 fdR/bossR 的合法玩家会被 1.5x/5x 阈值误判为外挂。热点只读缓存，不在此扫装备。
            final CombatStatProfile combatProfile = chr.getCombatStatProfile();
            final boolean magicAttack = ret.magic;
            final double profileAttackMul = combatProfile.attackPercentMultiplier(magicAttack);
            final double profileDamageMul = combatProfile.damagePercentMultiplier(monster == null ? null : monster.getStats());
            final double profileFinalMul = combatProfile.finalDamageMultiplier;
            final double profileCritMul = canCrit ? DamageCalculator.maxCritMultiplier(combatProfile) : 1.0;
            // 2026-12-23 V 矩阵强化核心：终伤已由 VCoreStatProvider 计入 profileFinalMul，
            // 此处只补 profile 未折算为伤害倍率的无视防御（≥40 级 +20%），避免终伤重复放大上限。
            final double vcoreBoostMul = 1.0
                    + VCoreService.getBoostIgnorePdr(chr.getId(), ret.skill) / 100.0;

            for (int j = 0; j < ret.numDamage; j++) {
                Long parsedLine = readDamageLine(p);
                long damage = parsedLine == null ? 0L : Math.abs(parsedLine);
                boolean critical = parsedLine != null && parsedLine < 0;
                final boolean longLines = DamageLinesConfig.isLongLines();
                long hitDmgMax = calcDmgMax;
                if (ret.skill == Buccaneer.BARRAGE || ret.skill == ThunderBreaker.BARRAGE) {
                    if (j > 3) {
                        hitDmgMax *= Math.pow(2, (j - 3));
                    }
                }
                if (shadowPartner) {
                    // For shadow partner, the second half of the hits only do 50% damage. So calc that
                    // in for the crit effects.
                    if (j >= ret.numDamage / 2) {
                        hitDmgMax *= 0.5;
                    }
                }

                if (!longLines && ret.skill == Marksman.SNIPE) {
                    // legacy 下 SNIPE 仍保持服务端固定 195000~199999 的技能语义；
                    // 12 字节模式下按用户决议不再把它当封顶值，采信客户端真实伤害。
                    damage = 195000 + Randomizer.nextInt(5000);
                    hitDmgMax = 200000;
                    critical = true;
                } else if (ret.skill == Beginner.BAMBOO_RAIN || ret.skill == Noblesse.BAMBOO_RAIN || ret.skill == Evan.BAMBOO_THRUST || ret.skill == Legend.BAMBOO_THRUST) {
                    hitDmgMax = 82569000; // 30% of Max HP of strongest Dojo boss
                }

                // 把客户端未算的战斗属性乘区补进上限：attack% × damage% × final% × 官方暴击倍率。
                // 只放宽上限（防误封），不缩小，避免 Profile 语义差异导致合法伤害被判外挂。
                Skill elemCheckSkill = ret.skill > 0 ? SkillFactory.getSkill(ret.skill) : null;
                double elementalMul = elementalAntiCheatMultiplier(
                        chr, ret.skill, elemCheckSkill == null ? null : elemCheckSkill.getElement(), monster);
                double buffered = hitDmgMax * profileAttackMul * profileDamageMul * profileFinalMul
                        * vcoreBoostMul * elementalMul;
                long maxWithCrit = (long) Math.ceil(buffered * profileCritMul);

                // 防篡改：两种伤害行模式都做幅度校验，maxWithCrit 已含 Profile 乘区（防误封）。
                // 灰度策略：alert 全开（可观测），addPoint 仅在 legacy（longLines 模式先只告警收集误报率）。
                // 这样既满足"服务端校验"，又不会因高版本/12字节模式的数值差异直接误封。
                String abuseInfo = "DMG: " + damage + " MaxDMG: " + maxWithCrit + " SID: " + ret.skill
                        + " MobID: " + (monster != null ? monster.getId() : "null")
                        + " Map: " + chr.getMap().getMapName() + " (" + chr.getMapId() + ")"
                        + " [" + (longLines ? "long" : "legacy") + "] " + DamageCalculator.profileSummary(combatProfile);

                // Warn if the damage is over 1.5x what we calculated above.
                if (damage > maxWithCrit * 1.5) {
                    AutobanFactory.DAMAGE_HACK.alert(chr, abuseInfo);
                }
                // 5x 硬阈值：legacy 直接记 AB 分；longLines 仅告警（灰度）。
                if (damage > maxWithCrit * 5) {
                    if (!longLines) {
                        AutobanFactory.DAMAGE_HACK.addPoint(chr.getAutoBanManager(), abuseInfo);
                    } else {
                        AutobanFactory.DAMAGE_HACK.alert(chr, "5x " + abuseInfo);
                    }
                }

                if (!longLines && canCrit && damage > hitDmgMax) {
                    // legacy 暴击由服务端按阈值反推，广播时用负数编码。
                    critical = true;
                }

                if (effect != null) {
                    // [VSkill-6th] 段数走 chr 重载（职业特例/VCore扩展点）；非VSkill零回归。
                    int maxattack = Math.max(effect.getBulletCount(), effect.getAttackCount(chr));
                    if (shadowPartner) {
                        maxattack = maxattack * 2;
                    }
                    if (ret.numDamage > maxattack) {
                        AutobanFactory.DAMAGE_HACK.addPoint(chr.getAutoBanManager(), "Too many lines: " + ret.numDamage + " Max lines: " + maxattack + " SID: " + ret.skill + " MobID: " + (monster != null ? monster.getId() : "null") + " Map: " + chr.getMap().getMapName() + " (" + chr.getMapId() + ")");
                    }
                }

                allDamageNumbers.add(critical ? -damage : damage);
            }
            if (ret.skill != Corsair.RAPID_FIRE || ret.skill != Aran.HIDDEN_FULL_DOUBLE || ret.skill != Aran.HIDDEN_FULL_TRIPLE || ret.skill != Aran.HIDDEN_OVER_DOUBLE || ret.skill != Aran.HIDDEN_OVER_TRIPLE) {
                p.skip(4);
            }
            ret.allDamage.put(oid, allDamageNumbers);
        }
        if (ret.skill == NightWalker.POISON_BOMB) { // Poison Bomb
            p.skip(4);
            ret.position.setLocation(p.readShort(), p.readShort());
        }
        if (MercedesTraining.ranged(ret.skill) && (ret.allDamage.size() != ret.numAttacked
                || !MercedesSkillUse.validTargets(ret.skill, chr, ret.direction == 1, ret.allDamage.keySet()))) {
            chr.sendPacket(PacketCreator.enableActions());
            return null;
        }
        ret.freezeSealedTargets(chr.getMap());
        return ret;
    }

    /**
     * 优先用技能自身的范围框判断本次攻击是否合法命中怪物。
     * 命中技能框时，跳过后续基于中心点距离的 DISTANCE_HACK 检测。
     */
    static boolean isWithinAttackBox(Character player, Monster monster, StatEffect attackEffect, AttackInfo attack, Point alternatePlayerPos, Point secondaryAlternatePlayerPos) {
        Rectangle monsterBounds = getMonsterBounds(monster);
        Point monsterPos = monster.getPosition();
        boolean directionFacingLeft = isFacingLeftByDirection(attack.direction);
        Point currentPlayerPos = player.getPosition();
        if (intersectsAnyAttackBox(monsterBounds, monsterPos, attackEffect, directionFacingLeft, currentPlayerPos, alternatePlayerPos, secondaryAlternatePlayerPos)) {
            return true;
        }

        boolean stanceFacingLeft = isFacingLeftByStance(attack.stance);
        if (stanceFacingLeft != directionFacingLeft
                && intersectsAnyAttackBox(monsterBounds, monsterPos, attackEffect, stanceFacingLeft, currentPlayerPos, alternatePlayerPos, secondaryAlternatePlayerPos)) {
            return true;
        }

        boolean currentFacingLeft = player.isFacingLeft();
        if (currentFacingLeft != directionFacingLeft
                && currentFacingLeft != stanceFacingLeft
                && intersectsAnyAttackBox(monsterBounds, monsterPos, attackEffect, currentFacingLeft, currentPlayerPos, alternatePlayerPos, secondaryAlternatePlayerPos)) {
            return true;
        }
        return false;
    }

    /**
     * 使用指定朝向计算技能框，并判断是否命中怪物范围框。
     */
    private static boolean isWithinAttackBox(Point playerPos, Rectangle monsterBounds, Point monsterPos, StatEffect attackEffect, boolean facingLeft) {
        if (attackEffect == null || !attackEffect.hasBoundingBox()) {
            return false;
        }

        Rectangle attackBounds = attackEffect.calculateBoundingBox(playerPos, facingLeft);
        return attackBounds.intersects(monsterBounds) || attackBounds.contains(monsterPos);
    }

    private static boolean intersectsAnyAttackBox(Rectangle monsterBounds, Point monsterPos, StatEffect attackEffect, boolean facingLeft, Point... playerPositions) {
        Point primaryPos = playerPositions.length > 0 ? playerPositions[0] : null;
        for (Point playerPos : playerPositions) {
            if (playerPos == null) {
                continue;
            }
            if (primaryPos != null && playerPos != primaryPos && playerPos.equals(primaryPos)) {
                continue;
            }
            if (isWithinAttackBox(playerPos, monsterBounds, monsterPos, attackEffect, facingLeft)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 根据攻击包中的 direction 还原本次攻击时角色的朝向。
     * V83 攻击包中 direction 与 stance 分离，direction 更接近本次攻击的实时左右方向。
     */
    private static boolean isFacingLeftByDirection(int direction) {
        return direction == 0;
    }

    /**
     * 根据攻击包中的 stance 还原本次攻击时角色的朝向。
     */
    private static boolean isFacingLeftByStance(int stance) {
        return Math.abs(stance) % 2 == 1;
    }

    /**
     * 获取怪物在地图中的实际矩形范围。
     * 有 bbox 时使用怪物 bbox；否则退化为怪物中心点的 1x1 矩形。
     */
    private static Rectangle getMonsterBounds(Monster monster) {
        MonsterStats stats = monster.getStats();
        if (stats == null || !stats.hasBbox()) {
            Point mobPos = monster.getPosition();
            return new Rectangle(mobPos.x, mobPos.y, 1, 1);
        }

        int[] bbox = getWorldBbox(monster, stats);
        int minX = Math.min(bbox[0], bbox[1]);
        int maxX = Math.max(bbox[0], bbox[1]);
        int minY = Math.min(bbox[2], bbox[3]);
        int maxY = Math.max(bbox[2], bbox[3]);
        return new Rectangle(minX, minY, Math.max(1, maxX - minX), Math.max(1, maxY - minY));
    }

    /**
     * 全屏/大范围技能跳过距离检测
     */
    private static boolean isFullScreenDistanceExempt(int skillId) {
        return skillId == Bishop.GENESIS
                || skillId == ILArchMage.BLIZZARD
                || skillId == FPArchMage.METEOR_SHOWER
                || skillId == BlazeWizard.METEOR_SHOWER;
    }

    /**
     * 按客户端 WZ 语义决定是否跳过通用 DISTANCE_HACK 判定。
     * 仅对明确不是“空间攻击框”语义的技能做豁免，避免误伤正常近战技能。
     */
    private static boolean shouldSkipDistanceHackCheck(int skillId, StatEffect attackEffect) {
        return isFullScreenDistanceExempt(skillId)
                || isNonSpatialAttackSkill(skillId, attackEffect)
                || isPiercingProjectileWithoutAttackBox(skillId, attackEffect);
    }

    /**
     * Energy Charge 在 Skill.wz 中没有 level/lt、level/rb，属于蓄能/状态触发语义，
     * 不应按普通近战攻击框进入距离外挂判定。
     */
    private static boolean isNonSpatialAttackSkill(int skillId, StatEffect attackEffect) {
        if (attackEffect != null && attackEffect.hasBoundingBox()) {
            return false;
        }

        return skillId == Marauder.ENERGY_CHARGE
                || skillId == ThunderBreaker.ENERGY_CHARGE;
    }

    /**
     * Avenger has no level/lt or level/rb in Skill.wz; the client sends hits from its piercing projectile path.
     * The generic distance check can skip valid hits when both the skill attack box and monster bbox are unavailable.
     */
    private static boolean isPiercingProjectileWithoutAttackBox(int skillId, StatEffect attackEffect) {
        if (attackEffect != null && attackEffect.hasBoundingBox()) {
            return false;
        }

        return skillId == Hermit.AVENGER
                || skillId == NightWalker.AVENGER;
    }

    /**
     * 判断当前攻击是否具备可靠的几何判定基础。
     *
     * <p>技能攻击框和怪物 bbox 至少要有一个可信来源，
     * 否则距离判定会退化成粗糙的中心点比较，容易产生误判。</p>
     */
    private static boolean hasReliableDistanceGeometry(StatEffect attackEffect, boolean useBbox) {
        return hasSkillAttackBox(attackEffect) || useBbox;
    }

    private static boolean hasSkillAttackBox(StatEffect attackEffect) {
        return attackEffect != null && attackEffect.hasBoundingBox();
    }

    /**
     * 从当前位置、瞬移前坐标、位移前坐标中选择最接近怪物的样本。
     *
     * <p>统一在这里做位移补偿，避免攻击主流程散落多套距离算法。</p>
     */
    private static DistanceCheckSample chooseBestDistanceCheckSample(Point currentPlayerPos, Monster monster, boolean useBbox, Point teleportBeforePos, Point movementBeforePos) {
        DistanceCheckSample bestSample = new DistanceCheckSample(
                currentPlayerPos,
                calculateDistanceSq(currentPlayerPos, monster, useBbox),
                false,
                false
        );
        bestSample = chooseCloserDistanceSample(bestSample, teleportBeforePos, monster, useBbox, currentPlayerPos, true, false);
        return chooseCloserDistanceSample(bestSample, movementBeforePos, monster, useBbox, currentPlayerPos, false, true);
    }

    private static DistanceCheckSample chooseCloserDistanceSample(DistanceCheckSample currentBest, Point candidatePos, Monster monster, boolean useBbox, Point currentPlayerPos, boolean usedTeleportContext, boolean usedMovementContext) {
        if (candidatePos == null || candidatePos.equals(currentPlayerPos)) {
            return currentBest;
        }

        double candidateDistanceSq = calculateDistanceSq(candidatePos, monster, useBbox);
        if (candidateDistanceSq >= currentBest.distanceSq) {
            return currentBest;
        }

        return new DistanceCheckSample(candidatePos, candidateDistanceSq, usedTeleportContext, usedMovementContext);
    }

    /**
     * 怪物已具备有效 bbox 时，才使用矩形最短距离参与检测。
     */
    private static boolean shouldUseBoundingBox(Monster monster) {
        MonsterStats stats = monster.getStats();
        return stats != null && stats.hasBbox();
    }

    /**
     * 计算玩家到怪物的距离平方。
     * useBbox=true 时按碰撞框最短距离计算。
     */
    private static double calculateDistanceSq(Point playerPos, Monster monster, boolean useBbox) {
        if (!useBbox) {
            return playerPos.distanceSq(monster.getPosition());
        }

        MonsterStats stats = monster.getStats();
        if (stats == null || !stats.hasBbox()) {
            return playerPos.distanceSq(monster.getPosition());
        }
        int[] bbox = getWorldBbox(monster, stats);
        int minX = bbox[0];
        int maxX = bbox[1];
        int minY = bbox[2];
        int maxY = bbox[3];

        // 计算点到矩形的最短距离
        int dx = 0;
        if (playerPos.x < minX) {
            dx = minX - playerPos.x;
        } else if (playerPos.x > maxX) {
            dx = playerPos.x - maxX;
        }

        int dy = 0;
        if (playerPos.y < minY) {
            dy = minY - playerPos.y;
        } else if (playerPos.y > maxY) {
            dy = playerPos.y - maxY;
        }

        return (double) dx * dx + (double) dy * dy;
    }

    /**
     * 生成异常日志的碰撞框信息（便于快速定位问题）
     */
    private static String buildBboxInfo(Character player, Monster monster, boolean useBbox, Point checkPos, Point teleportBeforePos, Point movementBeforePos, boolean usedTeleportContext, boolean usedMovementContext) {
        MonsterStats stats = monster.getStats();
        Point playerPos = player.getPosition();
        Point mobPos = monster.getPosition();
        boolean facingLeft = monster.isFacingLeft();
        Point effectiveCheckPos = checkPos != null ? checkPos : playerPos;
        if (stats == null || !stats.hasBbox()) {
            return "BBOX{use=" + useBbox
                    + ", valid=false, playerPos=" + playerPos
                    + ", checkPos=" + effectiveCheckPos
                    + ", teleportBeforePos=" + teleportBeforePos
                    + ", movementBeforePos=" + movementBeforePos
                    + ", usedTeleportContext=" + usedTeleportContext
                    + ", usedMovementContext=" + usedMovementContext
                    + ", mobPos=" + mobPos
                    + ", facingLeft=" + facingLeft
                    + "}";
        }

        int[] bbox = getWorldBbox(monster, stats);
        int minX = bbox[0];
        int maxX = bbox[1];
        int minY = bbox[2];
        int maxY = bbox[3];
        int width = Math.max(0, maxX - minX);
        int height = Math.max(0, maxY - minY);
        boolean noFlip = stats.getFixedStance() != 0;

        return "BBOX{use=" + useBbox
                + ", rel=(" + stats.getBboxMinX() + "," + stats.getBboxMinY() + ")-(" + stats.getBboxMaxX() + "," + stats.getBboxMaxY() + ")"
                + ", world=(" + minX + "," + minY + ")-(" + maxX + "," + maxY + ")"
                + ", size=" + width + "x" + height
                + ", playerPos=" + playerPos
                + ", checkPos=" + effectiveCheckPos
                + ", teleportBeforePos=" + teleportBeforePos
                + ", movementBeforePos=" + movementBeforePos
                + ", usedTeleportContext=" + usedTeleportContext
                + ", usedMovementContext=" + usedMovementContext
                + ", mobPos=" + mobPos
                + ", facingLeft=" + facingLeft
                + ", noFlip=" + noFlip
                + "}";
    }

    /**
     * 获取怪物碰撞框的世界坐标（考虑 noFlip）
     * @param monster 怪物
     * @param stats 怪物属性
     * @return [minX, maxX, minY, maxY]
     */
    private static int[] getWorldBbox(Monster monster, MonsterStats stats) {
        Point mobPos = monster.getPosition();
        int minX = stats.getBboxMinX();
        int maxX = stats.getBboxMaxX();
        int minY = stats.getBboxMinY();
        int maxY = stats.getBboxMaxY();

        // noFlip 怪物不允许镜像，避免把碰撞框翻到反方向
        boolean noFlip = stats.getFixedStance() != 0;
        if (!noFlip && !monster.isFacingLeft()) {
            int mirroredMinX = -maxX;
            int mirroredMaxX = -minX;
            minX = mirroredMinX;
            maxX = mirroredMaxX;
        }

        return new int[]{
                mobPos.x + minX,
                mobPos.x + maxX,
                mobPos.y + minY,
                mobPos.y + maxY
        };
    }

    /**
     * 检测攻击间隔是否异常。
     *
     * 三层过滤：
     *   ① SKIP_SET / PASSIVE_SET → 直接跳过
     *   ② < MIN_INTERVAL 网络抖动 → 透明跳过
     *   ③ Per-skill 滑动窗口 avg + CV → 稳定高速计分，暴发仅警告
     *   ④ 全局间隔 → 跨技能轮换计分
     */
    private static void detectionAttackInterval(Character chr, AttackInfo ret) {
        int skill = ret.skill;
        if (SKIP_SKILL_ID_SET.contains(skill)) return;
        if (PASSIVE_SKILL_ID_SET.contains(skill)) return;

        long now = System.currentTimeMillis();

        long interval = chr.getAttackInterval(skill, now);
        if (interval == Long.MAX_VALUE || interval < Character.MIN_INTERVAL) return;

        String reason = "玩家" + chr.getName() + "地图ID：" + chr.getMapId()
                + "攻击间隔: " + interval + "技能ID：" + skill;

        switch (chr.checkSkillWindow(skill, interval)) {
            case STABLE_HACK:
                AutobanFactory.ATTACK_INTERVAL.addPoint(chr.getAutoBanManager(), reason);
                return;
            case BURST:
                AutobanFactory.ATTACK_INTERVAL.alert(chr, reason);
                break;
            case PASS:
                return;
        }

        long globalInterval = chr.getGlobalInterval(now);
        if (globalInterval < Character.NORMAL_AVG) {
            AutobanFactory.ATTACK_INTERVAL.addPoint(chr.getAutoBanManager(), reason);
        } else {
            chr.updateGlobalTime(now);
        }
    }

    /** 持续施法技能：按住时连续多包，全跳过 */
    private static final Set<Integer> SKIP_SKILL_ID_SET = Set.of(
            Bowmaster.HURRICANE,           // 弩弓 暴风箭雨
            WindArcher.HURRICANE,          // 风灵 暴风箭雨
            Corsair.RAPID_FIRE,            // 火枪 金属风暴
            Evan.FIRE_BREATH,              // 龙 火焰喷射
            Evan.ICE_BREATH,               // 龙 寒冰喷射
            Hero.BRANDISH,                 // 英雄 轻舞飞扬（客户端已改为按住连发）
            DawnWarrior.BRANDISH           // 魂骑士 轻舞飞扬（同上）
    );

    /** 被动触伤技能：频率不由玩家输入控制，全跳过 */
    private static final Set<Integer> PASSIVE_SKILL_ID_SET = Set.of(
            Aran.BODY_PRESSURE,            // 战神 身体压杀
            Marauder.ENERGY_CHARGE,        // 船长 能量汇集
            ThunderBreaker.ENERGY_CHARGE,  // 雷鸣 能量汇集
            Fighter.FINAL_ATTACK_SWORD,    // 剑客 终极剑
            Fighter.FINAL_ATTACK_AXE,      // 剑客 终极斧
            Page.FINAL_ATTACK_SWORD,       // 勇士 终极剑
            Page.FINAL_ATTACK_BW,          // 勇士 终极棍
            Spearman.FINAL_ATTACK_SPEAR,   // 枪战士 终极枪
            Spearman.FINAL_ATTACK_POLEARM, // 枪战士 终极矛
            Hunter.FINAL_ATTACK,           // 猎人 终极弓
            Crossbowman.FINAL_ATTACK,      // 弩弓手 终极弩
            DawnWarrior.FINAL_ATTACK,      // 魂骑士 终极剑
            WindArcher.FINAL_ATTACK        // 风灵使者 终极弓
    );


    private static int rand(int l, int u) {
        return (int) ((Math.random() * (u - l + 1)) + l);
    }
}
