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
package org.gms.server;

import org.gms.client.BuffStat;
import org.gms.client.CannoneerSkillUse;
import org.gms.client.MercedesTraining;
import org.gms.client.Character;
import org.gms.client.Disease;
import org.gms.client.Job;
import org.gms.client.Mount;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.HexaSkillUse;
import org.gms.client.VSkillUse;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.client.status.MonsterStatus;
import org.gms.client.status.MonsterStatusEffect;
import org.gms.config.GameConfig;
import org.gms.constants.id.ItemId;
import org.gms.constants.id.MapId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.constants.skills.Aran;
import org.gms.constants.skills.Assassin;
import org.gms.constants.skills.Bandit;
import org.gms.constants.skills.Beginner;
import org.gms.constants.skills.Bishop;
import org.gms.constants.skills.BlazeWizard;
import org.gms.constants.skills.Bowmaster;
import org.gms.constants.skills.Brawler;
import org.gms.constants.skills.Buccaneer;
import org.gms.constants.skills.ChiefBandit;
import org.gms.constants.skills.Cleric;
import org.gms.constants.skills.Corsair;
import org.gms.constants.skills.Crossbowman;
import org.gms.constants.skills.Crusader;
import org.gms.constants.skills.DarkKnight;
import org.gms.constants.skills.DawnWarrior;
import org.gms.constants.skills.DragonKnight;
import org.gms.constants.skills.Evan;
import org.gms.constants.skills.FPArchMage;
import org.gms.constants.skills.FPMage;
import org.gms.constants.skills.FPWizard;
import org.gms.constants.skills.Fighter;
import org.gms.constants.skills.GM;
import org.gms.constants.skills.Gunslinger;
import org.gms.constants.skills.Hermit;
import org.gms.constants.skills.Hero;
import org.gms.constants.skills.Hunter;
import org.gms.constants.skills.ILArchMage;
import org.gms.constants.skills.ILMage;
import org.gms.constants.skills.ILWizard;
import org.gms.constants.skills.Legend;
import org.gms.constants.skills.Magician;
import org.gms.constants.skills.Marauder;
import org.gms.constants.skills.Marksman;
import org.gms.constants.skills.NightLord;
import org.gms.constants.skills.NightWalker;
import org.gms.constants.skills.Noblesse;
import org.gms.constants.skills.Outlaw;
import org.gms.constants.skills.Page;
import org.gms.constants.skills.Paladin;
import org.gms.constants.skills.Pirate;
import org.gms.constants.skills.Priest;
import org.gms.constants.skills.Ranger;
import org.gms.constants.skills.Rogue;
import org.gms.constants.skills.Shadower;
import org.gms.constants.skills.Sniper;
import org.gms.constants.skills.Spearman;
import org.gms.constants.skills.SuperGM;
import org.gms.constants.skills.ThunderBreaker;
import org.gms.constants.skills.WhiteKnight;
import org.gms.constants.skills.WindArcher;
import org.gms.net.packet.Packet;
import org.gms.net.server.Server;
import org.gms.net.server.world.Party;
import org.gms.net.server.world.PartyCharacter;
import org.gms.provider.Data;
import org.gms.provider.DataTool;
import org.gms.server.life.MobSkill;
import org.gms.server.life.MobSkillFactory;
import org.gms.server.life.MobSkillType;
import org.gms.server.life.Monster;
import org.gms.server.maps.Door;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.MapObject;
import org.gms.server.maps.MapObjectType;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.Mist;
import org.gms.server.maps.Portal;
import org.gms.server.maps.Summon;
import org.gms.server.maps.SummonMovementType;
import org.gms.server.partyquest.CarnivalFactory;
import org.gms.server.partyquest.CarnivalFactory.MCSkill;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;
import org.gms.util.ExtendUtil;
import org.gms.constants.string.ExtendType;

import java.awt.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * @author Matze
 * @author Frz
 * @author Ronan
 */
public class StatEffect implements Cloneable {
    private short watk, matk, wdef, mdef, acc, avoid, speed, jump;
    private short hp, mp;
    private double hpR, mpR;
    private short mhpRRate, mmpRRate, mobSkill, mobSkillLevel;
    private byte mhpR, mmpR;
    private short mpCon, hpCon;
    private int mpRCon, hpRCon, attackDelay;
    private int duration, target, barrier, mob;
    private boolean overTime, repeatEffect;
    private int sourceid,expbuff;
    // Indices of the skill-specific part of the buff list, excluding general gear stats.
    private int attackBuffStart = -1;
    private int derivedBegin = -1;
    private int derivedEnd;
    private int moveTo;
    private int cp, nuffSkill;
    // 初始化为空表：VSkill loadVSkillEffectFromCommon(:248) 等路径用 new StatEffect()
    // 不走 loadFromData(:305) 的 cureDebuffs 赋值，未初始化会在 applyTo(:1166) NPE。
    private List<Disease> cureDebuffs = Collections.emptyList();
    private boolean skill;
    private List<Pair<BuffStat, Integer>> statups;
    private Map<MonsterStatus, Integer> monsterStatus;
    private int x, y, mobCount, moneyCon, cooldown, morphId = 0, ghost, fatigue, berserk, booster;
    private double prop;
    private int itemCon, itemConNo;
    private int damage, attackCount, fixdamage;
    private Point lt, rb;
    private short bulletCount, bulletConsume;
    private byte mapProtection;
    private CardItemupStats cardStats;
    // 2026-12-01：公会技能(9100段)模板字段，对齐 197 MapleStatEffect.getPeriod/getReqGuildLevel/getLevel。
    private int period, reqGuildLevel, level;
    private int partyStat, partyHp, partyMp;
    /**
     * [技改方案字段真实性 2026-12-08] WZ 原始节点里真实存在的字段名集合。
     * StatEffect 对 WZ 未定义的字段填 Java/WZ 缺省值（damage=100/attackCount=1/time=-1/cooltime=0），
     * 这些缺省值不是技能真实属性。技改快照只应写出 rawFields 里的字段，其余交给 UI 隐藏。
     * 由 loadFromData / loadVSkillEffectFromCommon 在末尾扫描 source 直接子节点统一收集。
     */
    private java.util.Set<String> rawFields = java.util.Collections.emptySet();

    /** WZ 原始节点真实存在的字段名（只读）；技改快照/UI 据此判断字段有无。 */
    public java.util.Set<String> getRawFields() {
        return rawFields;
    }

    private static class CardItemupStats {
        protected int itemCode, prob;
        protected boolean party;
        private final List<Pair<Integer, Integer>> areas;

        private CardItemupStats(int code, int prob, List<Pair<Integer, Integer>> areas, boolean inParty) {
            this.itemCode = code;
            this.prob = prob;
            this.areas = areas;
            this.party = inParty;
        }

        private boolean isInArea(int mapid) {
            if (this.areas == null) {
                return true;
            }

            for (Pair<Integer, Integer> a : this.areas) {
                if (mapid >= a.left && mapid <= a.right) {
                    return true;
                }
            }

            return false;
        }
    }

    private boolean isEffectActive(int mapid, boolean partyHunting) {
        if (cardStats == null) {
            return true;
        }

        if (!cardStats.isInArea(mapid)) {
            return false;
        }

        return !cardStats.party || partyHunting;
    }

    public boolean isActive(Character applyto) {
        return isEffectActive(applyto.getMapId(), applyto.getPartyMembersOnSameMap().size() > 1);
    }

    public int getCardRate(int mapid, int itemid) {
        if (cardStats != null) {
            if (cardStats.itemCode == Integer.MAX_VALUE) {
                return cardStats.prob;
            } else if (cardStats.itemCode < 1000) {
                if (itemid / 10000 == cardStats.itemCode) {
                    return cardStats.prob;
                }
            } else {
                if (itemid == cardStats.itemCode) {
                    return cardStats.prob;
                }
            }
        }

        return 0;
    }

    public static StatEffect loadSkillEffectFromData(Data source, int skillid, boolean overtime) {
        return loadFromData(source, skillid, true, overtime);
    }

    public static StatEffect loadItemEffectFromData(Data source, int itemid) {
        return loadFromData(source, itemid, false, false);
    }

    private static void addBuffStatPairToListIfNotZero(List<Pair<BuffStat, Integer>> list, BuffStat buffstat, Integer val) {
        if (val != 0) {
            list.add(new Pair<>(buffstat, val));
        }
    }

    private static byte mapProtection(int sourceid) {
        if (sourceid == ItemId.RED_BEAN_PORRIDGE || sourceid == ItemId.SOFT_WHITE_BUN) {
            return 1;   //elnath cold
        } else if (sourceid == ItemId.AIR_BUBBLE) {
            return 2;   //aqua road underwater
        } else {
            return 0;
        }
    }

    /**
     * 2026-11-30 V技能(4xxxxxxx)专用：从 common 公式节点按 level 求值构造 StatEffect。
     * 197 MapleStatEffectFactory.parseEval(公式,level) 同款机制；仅覆盖简化版战斗所需字段，
     * 其余字段走默认值。字段与 loadFromData 同源，保证 damage/attackCount/mpCon 生效。
     */
    public static StatEffect loadVSkillEffectFromCommon(Data common, int sourceid, int level, boolean isBuff) {
        StatEffect ret = new StatEffect();
        // 公式字段：x 替换为 level 后交给 CaltechEval 求值；非公式字段走普通读取。
        ret.duration = DataTool.parseEval("time", common, level, -1);
        ret.mpCon = (short) DataTool.parseEval("mpCon", common, level, 0);
        // 现代职业的基础技能同样由 common 按实学等级展开。
        boolean formulaCombat = VSkillUse.isFifthJob(sourceid) || HexaSkillUse.isActive(sourceid)
                || CannoneerSkillUse.handles(sourceid)
                || Job.isPathfinder(sourceid / 10000) || Job.isMercedes(sourceid / 10000);
        ret.hpCon = (short) (formulaCombat ? DataTool.parseEval("hpCon", common, level, 0)
                : DataTool.getInt("hpCon", common, 0));
        int iprop = formulaCombat ? DataTool.parseEval("prop", common, level, 100)
                : DataTool.getInt("prop", common, 100);
        ret.prop = iprop / 100.0;
        ret.mobCount = formulaCombat ? DataTool.parseEval("mobCount", common, level, 1)
                : DataTool.getInt("mobCount", common, 1);
        ret.cooldown = formulaCombat ? DataTool.parseEval("cooltime", common, level, 0)
                : DataTool.getInt("cooltime", common, 0);
        ret.x = DataTool.parseEval("x", common, level, 0);
        ret.y = formulaCombat ? DataTool.parseEval("y", common, level, 0)
                : DataTool.getInt("y", common, 0);
        ret.damage = DataTool.parseEval("damage", common, level, 100);
        ret.fixdamage = DataTool.parseEval("fixdamage", common, level, -1);
        ret.attackCount = DataTool.parseEval("attackCount", common, level, 1);
        // 282 String 逐项映射。两招的 common 没有 damage，不能套用 100% 单段默认值。
        if (sourceid == 400051024 || sourceid == 400051074) {
            boolean missile = sourceid == 400051024;
            ret.damage = DataTool.parseEval(missile ? "q" : "u", common, level, 0);
            ret.attackCount = DataTool.parseEval(missile ? "q2" : "v", common, level, 0);
            ret.mobCount = DataTool.parseEval(missile ? "u" : "z", common, level, 0);
        }
        ret.bulletCount = (short) DataTool.parseEval("bulletCount", common, level, 1);
        if (formulaCombat) {
            if (common != null && common.getChildByPath("bulletCount") == null) {
                ret.bulletCount = (short) DataTool.parseEval("BulletCount", common, level, 1);
            }
            if ((sourceid == 5321012 || MercedesTraining.ranged(sourceid)) && common != null && common.getChildByPath("attackCount") == null) {
                // 加农炮连击和双弩首技按发射数计段，两者均不消耗背包弹药。
                ret.attackCount = ret.bulletCount;
            }
            ret.bulletConsume = (short) Math.clamp(DataTool.parseEval("bulletConsume", common, level, 0), 0, 255);
            // 五转攻击盒沿用 083 的朝向与怪物包围盒判定。不合并 lt2 等后续阶段的范围。
            Data left = common == null ? null : common.getChildByPath("lt");
            Data right = common == null ? null : common.getChildByPath("rb");
            if (left != null && right != null && left.getData() instanceof Point a
                    && right.getData() instanceof Point b && a.x < b.x && a.y < b.y) {
                ret.lt = new Point(a);
                ret.rb = new Point(b);
            }
            ret.attackDelay = DataTool.parseEval("attackDelay", common, level, 0);
            ret.hpRCon = DataTool.parseEval("hpRCon", common, level, 0);
            ret.mpRCon = DataTool.parseEval("mpRCon", common, level, 0);
            // Tms282SkillService.cooldownSeconds：优先秒值，缺失时毫秒向上取整。
            if (ret.cooldown <= 0) {
                int ms = DataTool.parseEval("cooltimeMS", common, level, 0);
                ret.cooldown = ms > 0 ? Math.ceilDiv(ms, 1000) : 0;
            }
        }
        // 2026-12-01 P0 真机根因修复：VSkill 专用加载器漏设 moveTo（Java int 默认 0），
        // 施放时 applyTo 把 0 当传送目标 → changeMap(0)=蘑菇村+地图资源缺失黑屏。
        // 对齐 loadFromData:530 的 -1 哨兵（moveTo==-1 才不 warp）。
        ret.moveTo = DataTool.getInt("moveTo", common, -1);
        // 2026-12-03 P0 真机根因修复：VSkill 专用加载器漏设 monsterStatus（字段默认 null），
        // 施放时 AbstractDealDamageHandler.java:592-593 调 getMonsterStati().isEmpty() → NPE，
        // 表现为"5/6转伤害包发了但怪不死/触发普攻"。对齐 loadFromData:535/:913 的空 EnumMap 语义。
        ret.monsterStatus = new EnumMap<>(MonsterStatus.class);
        if (sourceid == 5011002) {
            int slow = DataTool.parseEval("z", common, level, 0);
            if (slow < 0) ret.monsterStatus.put(MonsterStatus.SPEED, slow);
        }
        // 同类防御：statups 同为引用型无默认值，VSkill 作为 buff applyTo 时 getStatups()
        // 若为 null 会重演 NPE——对齐 cureDebuffs 的默认空集合语义置空列表。
        ret.statups = new ArrayList<>();
        // 2026-12-01：公会技能模板字段（197 MapleStatEffectFactory.parseEval 同款）。
        ret.period = DataTool.parseEval("period", common, level, -1);
        ret.reqGuildLevel = DataTool.parseEval("reqGuildLevel", common, level, 0);
        ret.level = level;
        ret.sourceid = sourceid;
        ret.skill = true;
        ret.overTime = false;
        boolean monkeyBuff = sourceid == 5301003 || sourceid == 5320008;
        if ((isBuff || monkeyBuff) && ret.duration > 0 && CannoneerSkillUse.isBook(sourceid)) {
            // 旧版可表示的临时属性仍使用同一组 BuffStat。被动或无持续时间的字段不注册为临时效果。
            ret.watk = (short) DataTool.parseEval("pad", common, level, 0);
            ret.wdef = (short) DataTool.parseEval("pdd", common, level, 0);
            ret.matk = (short) DataTool.parseEval("mad", common, level, 0);
            ret.mdef = (short) DataTool.parseEval("mdd", common, level, 0);
            ret.acc = (short) DataTool.parseEval("acc", common, level, 0);
            ret.avoid = (short) DataTool.parseEval("eva", common, level, 0);
            ret.speed = (short) DataTool.parseEval("speed", common, level, 0);
            ret.jump = (short) DataTool.parseEval("jump", common, level, 0);
            if (monkeyBuff) {
                ret.partyStat = DataTool.parseEval("indieAllStat", common, level, 0);
                ret.partyHp = DataTool.parseEval("indieMhp", common, level, 0);
                ret.partyMp = DataTool.parseEval("indieMmp", common, level, 0);
                ret.acc = (short) DataTool.parseEval("indieAcc", common, level, ret.acc);
                ret.avoid = (short) DataTool.parseEval("indieEva", common, level, ret.avoid);
                ret.speed = (short) DataTool.parseEval("indieSpeed", common, level, ret.speed);
                ret.jump = (short) DataTool.parseEval("indieJump", common, level, ret.jump);
            }
            ret.attackBuffStart = ret.statups.size();
            addBuffStatPairToListIfNotZero(ret.statups, BuffStat.WATK, (int) ret.watk);
            addBuffStatPairToListIfNotZero(ret.statups, BuffStat.WDEF, (int) ret.wdef);
            addBuffStatPairToListIfNotZero(ret.statups, BuffStat.MATK, (int) ret.matk);
            addBuffStatPairToListIfNotZero(ret.statups, BuffStat.MDEF, (int) ret.mdef);
            addBuffStatPairToListIfNotZero(ret.statups, BuffStat.ACC, (int) ret.acc);
            addBuffStatPairToListIfNotZero(ret.statups, BuffStat.AVOID, (int) ret.avoid);
            addBuffStatPairToListIfNotZero(ret.statups, BuffStat.SPEED, (int) ret.speed);
            addBuffStatPairToListIfNotZero(ret.statups, BuffStat.JUMP, (int) ret.jump);
            ret.overTime = !ret.statups.isEmpty();
        }
        if (CannoneerSkillUse.summon(sourceid) && ret.duration > 0) {
            // 召唤物使用原版两种独立槽。lt/rb 是攻击范围，不可传播给同图队友。
            ret.overTime = false;
            BuffStat slot = ret.getSummonMovementType() == SummonMovementType.STATIONARY
                    ? BuffStat.PUPPET : BuffStat.SUMMON;
            ret.statups.add(new Pair<>(slot, 1));
        }
        // 防爆的 time=2500 已是毫秒。其他 common/time 沿用原秒值。
        if (sourceid != 5311016) ret.duration *= 1000;
        // [技改字段真实性] V 技能从 common 节点收集真实字段（公式字段在 common 下）
        collectRawFields(ret, common);
        return ret;
    }

    private static StatEffect loadFromData(Data source, int sourceid, boolean skill, boolean overTime) {
        StatEffect ret = new StatEffect();
        ret.duration = DataTool.getIntConvert("time", source, -1);
        ret.hp = (short) DataTool.getInt("hp", source, 0);
        ret.hpR = DataTool.getInt("hpR", source, 0) / 100.0;
        ret.mp = (short) DataTool.getInt("mp", source, 0);
        ret.mpR = DataTool.getInt("mpR", source, 0) / 100.0;
        ret.mpCon = (short) DataTool.getInt("mpCon", source, 0);
        ret.hpCon = (short) DataTool.getInt("hpCon", source, 0);
        int iprop = DataTool.getInt("prop", source, 100);
        ret.prop = iprop / 100.0;

        ret.cp = DataTool.getInt("cp", source, 0);
        List<Disease> cure = new ArrayList<>(5);
        if (DataTool.getInt("poison", source, 0) > 0) {
            cure.add(Disease.POISON);
        }
        if (DataTool.getInt("seal", source, 0) > 0) {
            cure.add(Disease.SEAL);
        }
        if (DataTool.getInt("darkness", source, 0) > 0) {
            cure.add(Disease.DARKNESS);
        }
        if (DataTool.getInt("weakness", source, 0) > 0) {
            cure.add(Disease.WEAKEN);
            cure.add(Disease.SLOW);
        }
        if (DataTool.getInt("curse", source, 0) > 0) {
            cure.add(Disease.CURSE);
        }
        ret.cureDebuffs = cure;
        ret.nuffSkill = DataTool.getInt("nuffSkill", source, 0);

        ret.mobCount = DataTool.getInt("mobCount", source, 1);
        ret.cooldown = DataTool.getInt("cooltime", source, 0);
        ret.morphId = DataTool.getInt("morph", source, 0);
        ret.ghost = DataTool.getInt("ghost", source, 0);
        ret.fatigue = DataTool.getInt("incFatigue", source, 0);
        ret.repeatEffect = DataTool.getInt("repeatEffect", source, 0) > 0;

        Data mdd = source.getChildByPath("0");
        if (mdd != null && mdd.getChildren().size() > 0) {
            ret.mobSkill = (short) DataTool.getInt("mobSkill", mdd, 0);
            ret.mobSkillLevel = (short) DataTool.getInt("level", mdd, 0);
            ret.target = DataTool.getInt("target", mdd, 0);
        } else {
            ret.mobSkill = 0;
            ret.mobSkillLevel = 0;
            ret.target = 0;
        }

        Data mdds = source.getChildByPath("mob");
        if (mdds != null) {
            if (mdds.getChildren() != null && mdds.getChildren().size() > 0) {
                ret.mob = DataTool.getInt("mob", mdds, 0);
            }
        }
        ret.sourceid = sourceid;
        ret.skill = skill;
        if (!ret.skill && ret.duration > -1) {
            ret.overTime = true;
        } else {
            ret.duration *= 1000; // items have their times stored in ms, of course
            ret.overTime = overTime;
        }

        ArrayList<Pair<BuffStat, Integer>> statups = new ArrayList<>();
        ret.watk = (short) DataTool.getInt("pad", source, 0);
        ret.wdef = (short) DataTool.getInt("pdd", source, 0);
        ret.matk = (short) DataTool.getInt("mad", source, 0);
        ret.mdef = (short) DataTool.getInt("mdd", source, 0);
        ret.acc = (short) DataTool.getIntConvert("acc", source, 0);
        ret.avoid = (short) DataTool.getInt("eva", source, 0);
        ret.expbuff = DataTool.getInt("expBuff", source, 0);
        ret.speed = (short) DataTool.getInt("speed", source, 0);
        ret.jump = (short) DataTool.getInt("jump", source, 0);

        ret.barrier = DataTool.getInt("barrier", source, 0);
        addBuffStatPairToListIfNotZero(statups, BuffStat.AURA, ret.barrier);

        ret.mapProtection = mapProtection(sourceid);
        addBuffStatPairToListIfNotZero(statups, BuffStat.MAP_PROTECTION, (int) ret.mapProtection);

        if (ret.overTime && ret.getSummonMovementType() == null) {
            if (!skill) {
                if (ItemId.isPyramidBuff(sourceid)) {
                    ret.berserk = DataTool.getInt("berserk", source, 0);
                    ret.booster = DataTool.getInt("booster", source, 0);

                    addBuffStatPairToListIfNotZero(statups, BuffStat.BERSERK, ret.berserk);
                    addBuffStatPairToListIfNotZero(statups, BuffStat.BOOSTER, ret.booster);

                } else if (ItemId.isDojoBuff(sourceid) || isHpMpRecovery(sourceid)) {
                    ret.mhpR = (byte) DataTool.getInt("mhpR", source, 0);
                    ret.mhpRRate = (short) (DataTool.getInt("mhpRRate", source, 0) * 100);
                    ret.mmpR = (byte) DataTool.getInt("mmpR", source, 0);
                    ret.mmpRRate = (short) (DataTool.getInt("mmpRRate", source, 0) * 100);

                    addBuffStatPairToListIfNotZero(statups, BuffStat.HPREC, (int) ret.mhpR);
                    addBuffStatPairToListIfNotZero(statups, BuffStat.MPREC, (int) ret.mmpR);

                } else if (ItemId.isRateCoupon(sourceid)) {
                    switch (DataTool.getInt("expR", source, 0)) {
                        case 1:
                            addBuffStatPairToListIfNotZero(statups, BuffStat.COUPON_EXP1, 1);
                            break;

                        case 2:
                            addBuffStatPairToListIfNotZero(statups, BuffStat.COUPON_EXP2, 1);
                            break;

                        case 3:
                            addBuffStatPairToListIfNotZero(statups, BuffStat.COUPON_EXP3, 1);
                            break;

                        case 4:
                            addBuffStatPairToListIfNotZero(statups, BuffStat.COUPON_EXP4, 1);
                            break;
                    }

                    switch (DataTool.getInt("drpR", source, 0)) {
                        case 1:
                            addBuffStatPairToListIfNotZero(statups, BuffStat.COUPON_DRP1, 1);
                            break;

                        case 2:
                            addBuffStatPairToListIfNotZero(statups, BuffStat.COUPON_DRP2, 1);
                            break;

                        case 3:
                            addBuffStatPairToListIfNotZero(statups, BuffStat.COUPON_DRP3, 1);
                            break;
                    }
                } else if (ItemId.isMonsterCard(sourceid)) {
                    int prob = 0, itemupCode = Integer.MAX_VALUE;
                    List<Pair<Integer, Integer>> areas = null;
                    boolean inParty = false;

                    Data con = source.getChildByPath("con");
                    if (con != null) {
                        areas = new ArrayList<>(3);

                        for (Data conData : con.getChildren()) {
                            int type = DataTool.getInt("type", conData, -1);

                            if (type == 0) {
                                int startMap = DataTool.getInt("sMap", conData, 0);
                                int endMap = DataTool.getInt("eMap", conData, 0);

                                areas.add(new Pair<>(startMap, endMap));
                            } else if (type == 2) {
                                inParty = true;
                            }
                        }

                        if (areas.isEmpty()) {
                            areas = null;
                        }
                    }

                    if (DataTool.getInt("mesoupbyitem", source, 0) != 0) {
                        addBuffStatPairToListIfNotZero(statups, BuffStat.MESO_UP_BY_ITEM, 4);
                        prob = DataTool.getInt("prob", source, 1);
                    }

                    int itemupType = DataTool.getInt("itemupbyitem", source, 0);
                    if (itemupType != 0) {
                        addBuffStatPairToListIfNotZero(statups, BuffStat.ITEM_UP_BY_ITEM, 4);
                        prob = DataTool.getInt("prob", source, 1);

                        switch (itemupType) {
                            case 2:
                                itemupCode = DataTool.getInt("itemCode", source, 1);
                                break;

                            case 3:
                                itemupCode = DataTool.getInt("itemRange", source, 1);    // 3 digits
                                break;
                        }
                    }

                    if (DataTool.getInt("respectPimmune", source, 0) != 0) {
                        addBuffStatPairToListIfNotZero(statups, BuffStat.RESPECT_PIMMUNE, 4);
                    }

                    if (DataTool.getInt("respectMimmune", source, 0) != 0) {
                        addBuffStatPairToListIfNotZero(statups, BuffStat.RESPECT_MIMMUNE, 4);
                    }

                    if (DataTool.getString("defenseAtt", source, null) != null) {
                        addBuffStatPairToListIfNotZero(statups, BuffStat.DEFENSE_ATT, 4);
                    }

                    if (DataTool.getString("defenseState", source, null) != null) {
                        addBuffStatPairToListIfNotZero(statups, BuffStat.DEFENSE_STATE, 4);
                    }

                    int thaw = DataTool.getInt("thaw", source, 0);
                    if (thaw != 0) {
                        addBuffStatPairToListIfNotZero(statups, BuffStat.MAP_PROTECTION, thaw > 0 ? 1 : 2);
                    }

                    ret.cardStats = new CardItemupStats(itemupCode, prob, areas, inParty);
                } else if (ItemId.isExpIncrease(sourceid)) {
                    addBuffStatPairToListIfNotZero(statups, BuffStat.EXP_INCREASE, DataTool.getInt("expinc", source, 0));
                }
            } else {
                if (isMapChair(sourceid)) {
                    addBuffStatPairToListIfNotZero(statups, BuffStat.MAP_CHAIR, 1);
                } else if ((sourceid == Beginner.NIMBLE_FEET || sourceid == Noblesse.NIMBLE_FEET || sourceid == Evan.NIMBLE_FEET || sourceid == Legend.AGILE_BODY) && GameConfig.getServerBoolean("use_ultra_nimble_feet")) {
                    ret.jump = (short) (ret.speed * 4);
                    ret.speed *= 15;
                }
            }

            ret.attackBuffStart = statups.size();
            addBuffStatPairToListIfNotZero(statups, BuffStat.WATK, (int) ret.watk);
            addBuffStatPairToListIfNotZero(statups, BuffStat.WDEF, (int) ret.wdef);
            addBuffStatPairToListIfNotZero(statups, BuffStat.MATK, (int) ret.matk);
            addBuffStatPairToListIfNotZero(statups, BuffStat.MDEF, (int) ret.mdef);
            addBuffStatPairToListIfNotZero(statups, BuffStat.ACC, (int) ret.acc);
            addBuffStatPairToListIfNotZero(statups, BuffStat.AVOID, (int) ret.avoid);
            addBuffStatPairToListIfNotZero(statups, BuffStat.SPEED, (int) ret.speed);
            addBuffStatPairToListIfNotZero(statups, BuffStat.JUMP, (int) ret.jump);
            addBuffStatPairToListIfNotZero(statups, BuffStat.EXP_BUFF, Integer.valueOf(ret.expbuff));
        }

        Data ltd = source.getChildByPath("lt");
        if (ltd != null) {
            ret.lt = (Point) ltd.getData();
            ret.rb = (Point) source.getChildByPath("rb").getData();

            if (GameConfig.getServerBoolean("use_max_range_echo_of_hero") && (sourceid == Beginner.ECHO_OF_HERO || sourceid == Noblesse.ECHO_OF_HERO || sourceid == Legend.ECHO_OF_HERO || sourceid == Evan.ECHO_OF_HERO)) {
                ret.lt = new Point(Integer.MIN_VALUE, Integer.MIN_VALUE);
                ret.rb = new Point(Integer.MAX_VALUE, Integer.MAX_VALUE);
            }
        }

        int x = DataTool.getInt("x", source, 0);

        if ((sourceid == Beginner.RECOVERY || sourceid == Noblesse.RECOVERY || sourceid == Evan.RECOVERY || sourceid == Legend.RECOVERY) && GameConfig.getServerBoolean("use_ultra_recovery") == true) {
            x *= 10;
        }
        ret.x = x;
        ret.y = DataTool.getInt("y", source, 0);

        ret.damage = DataTool.getIntConvert("damage", source, 100);
        ret.fixdamage = DataTool.getIntConvert("fixdamage", source, -1);
        ret.attackCount = DataTool.getIntConvert("attackCount", source, 1);
        ret.bulletCount = (short) DataTool.getIntConvert("bulletCount", source, 1);
        ret.bulletConsume = (short) DataTool.getIntConvert("bulletConsume", source, 0);
        ret.moneyCon = DataTool.getIntConvert("moneyCon", source, 0);
        ret.itemCon = DataTool.getInt("itemCon", source, 0);
        ret.itemConNo = DataTool.getInt("itemConNo", source, 0);
        ret.moveTo = DataTool.getInt("moveTo", source, -1);
        Map<MonsterStatus, Integer> monsterStatus = new EnumMap<>(MonsterStatus.class);
        if (skill) {
            ret.derivedBegin = statups.size();
            deriveSkillStats(ret, statups, monsterStatus, true);
            ret.derivedEnd = statups.size();
        }
        if (ret.isMorph()) {
            statups.add(new Pair<>(BuffStat.MORPH, ret.getMorph()));
        }
        if (ret.ghost > 0 && !skill) {
            statups.add(new Pair<>(BuffStat.GHOST_MORPH, ret.ghost));
        }
        ret.monsterStatus = monsterStatus;
        statups.trimToSize();
        ret.statups = statups;
        // [技改字段真实性] 统一收集 WZ level 节点里真实存在的字段名，供技改快照只写真值。
        collectRawFields(ret, source);
        return ret;
    }

    // Both factory creation and scheme preparation must build the same packed buffs,
    // monster debuffs and recovery ratios. Existing casts keep their original lists.
    private static void deriveSkillStats(StatEffect ret, List<Pair<BuffStat, Integer>> statups,
                                         Map<MonsterStatus, Integer> monsterStatus, boolean initialLoad) {
        int sourceid = ret.sourceid;
        int x = ret.x;
        int iprop = (int) Math.round(ret.prop * 100.0);
        if (ret.skill) {
            switch (sourceid) {
                // BEGINNER
                case Beginner.RECOVERY:
                case Noblesse.RECOVERY:
                case Legend.RECOVERY:
                case Evan.RECOVERY:
                    statups.add(new Pair<>(BuffStat.RECOVERY, x));
                    break;
                case Beginner.ECHO_OF_HERO:
                case Noblesse.ECHO_OF_HERO:
                case Legend.ECHO_OF_HERO:
                case Evan.ECHO_OF_HERO:
                    statups.add(new Pair<>(BuffStat.ECHO_OF_HERO, ret.x));
                    break;
                case Beginner.MONSTER_RIDER:
                case Noblesse.MONSTER_RIDER:
                case Legend.MONSTER_RIDER:
                case Corsair.BATTLE_SHIP:
                case Beginner.SPACESHIP:
                case Noblesse.SPACESHIP:
                case Beginner.YETI_MOUNT1:
                case Beginner.YETI_MOUNT2:
                case Noblesse.YETI_MOUNT1:
                case Noblesse.YETI_MOUNT2:
                case Legend.YETI_MOUNT1:
                case Legend.YETI_MOUNT2:
                case Beginner.WITCH_BROOMSTICK:
                case Noblesse.WITCH_BROOMSTICK:
                case Legend.WITCH_BROOMSTICK:
                case Beginner.BALROG_MOUNT:
                case Noblesse.BALROG_MOUNT:
                case Legend.BALROG_MOUNT:
                    statups.add(new Pair<>(BuffStat.MONSTER_RIDING, sourceid));
                    break;
                case Beginner.INVINCIBLE_BARRIER:
                case Noblesse.INVINCIBLE_BARRIER:
                case Legend.INVICIBLE_BARRIER:
                case Evan.INVINCIBLE_BARRIER:
                    statups.add(new Pair<>(BuffStat.DIVINE_BODY, 1));
                    break;
                case Fighter.POWER_GUARD:
                case Page.POWER_GUARD:
                    statups.add(new Pair<>(BuffStat.POWERGUARD, x));
                    break;
                case Spearman.HYPER_BODY:
                case GM.HYPER_BODY:
                case SuperGM.HYPER_BODY:
                    statups.add(new Pair<>(BuffStat.HYPERBODYHP, x));
                    statups.add(new Pair<>(BuffStat.HYPERBODYMP, ret.y));
                    break;
                case Crusader.COMBO:
                case DawnWarrior.COMBO:
                    statups.add(new Pair<>(BuffStat.COMBO, 1));
                    break;
                case WhiteKnight.BW_FIRE_CHARGE:
                case WhiteKnight.BW_ICE_CHARGE:
                case WhiteKnight.BW_LIT_CHARGE:
                case WhiteKnight.SWORD_FIRE_CHARGE:
                case WhiteKnight.SWORD_ICE_CHARGE:
                case WhiteKnight.SWORD_LIT_CHARGE:
                case Paladin.BW_HOLY_CHARGE:
                case Paladin.SWORD_HOLY_CHARGE:
                case DawnWarrior.SOUL_CHARGE:
                case ThunderBreaker.LIGHTNING_CHARGE:
                    statups.add(new Pair<>(BuffStat.WK_CHARGE, x));
                    break;
                case DragonKnight.DRAGON_BLOOD:
                    statups.add(new Pair<>(BuffStat.DRAGONBLOOD, ret.x));
                    break;
                case Hero.STANCE:
                case Paladin.STANCE:
                case DarkKnight.STANCE:
                case Aran.FREEZE_STANDING:
                    statups.add(new Pair<>(BuffStat.STANCE, iprop));
                    break;
                case DawnWarrior.FINAL_ATTACK:
                case WindArcher.FINAL_ATTACK:
                    statups.add(new Pair<>(BuffStat.FINALATTACK, x));
                    break;
                // MAGICIAN
                case Magician.MAGIC_GUARD:
                case BlazeWizard.MAGIC_GUARD:
                case Evan.MAGIC_GUARD:
                    statups.add(new Pair<>(BuffStat.MAGIC_GUARD, x));
                    break;
                case Cleric.INVINCIBLE:
                    statups.add(new Pair<>(BuffStat.INVINCIBLE, x));
                    break;
                case Priest.HOLY_SYMBOL:
                case SuperGM.HOLY_SYMBOL:
                    statups.add(new Pair<>(BuffStat.HOLY_SYMBOL, x));
                    break;
                case FPArchMage.INFINITY:
                case ILArchMage.INFINITY:
                case Bishop.INFINITY:
                    statups.add(new Pair<>(BuffStat.INFINITY, x));
                    break;
                case FPArchMage.MANA_REFLECTION:
                case ILArchMage.MANA_REFLECTION:
                case Bishop.MANA_REFLECTION:
                    statups.add(new Pair<>(BuffStat.MANA_REFLECTION, 1));
                    break;
                case Bishop.HOLY_SHIELD:
                    statups.add(new Pair<>(BuffStat.HOLY_SHIELD, x));
                    break;
                case BlazeWizard.ELEMENTAL_RESET:
                case Evan.ELEMENTAL_RESET:
                    statups.add(new Pair<>(BuffStat.ELEMENTAL_RESET, x));
                    break;
                case Evan.MAGIC_SHIELD:
                    statups.add(new Pair<>(BuffStat.MAGIC_SHIELD, x));
                    break;
                case Evan.MAGIC_RESISTANCE:
                    statups.add(new Pair<>(BuffStat.MAGIC_RESISTANCE, x));
                    break;
                case Evan.SLOW:
                    statups.add(new Pair<>(BuffStat.SLOW, x));
                    // BOWMAN
                case Priest.MYSTIC_DOOR:
                case Hunter.SOUL_ARROW:
                case Crossbowman.SOUL_ARROW:
                case WindArcher.SOUL_ARROW:
                    statups.add(new Pair<>(BuffStat.SOULARROW, x));
                    break;
                case Ranger.PUPPET:
                case Sniper.PUPPET:
                case WindArcher.PUPPET:
                case Outlaw.OCTOPUS:
                case Corsair.WRATH_OF_THE_OCTOPI:
                    statups.add(new Pair<>(BuffStat.PUPPET, 1));
                    break;
                case Bowmaster.CONCENTRATE:
                    statups.add(new Pair<>(BuffStat.CONCENTRATE, x));
                    break;
                case Bowmaster.HAMSTRING:
                    statups.add(new Pair<>(BuffStat.HAMSTRING, x));
                    monsterStatus.put(MonsterStatus.SPEED, x);
                    break;
                case Marksman.BLIND:
                    statups.add(new Pair<>(BuffStat.BLIND, x));
                    monsterStatus.put(MonsterStatus.ACC, x);
                    break;
                case Bowmaster.SHARP_EYES:
                case Marksman.SHARP_EYES:
                    statups.add(new Pair<>(BuffStat.SHARP_EYES, ret.x << 8 | ret.y));
                    break;
                case WindArcher.WIND_WALK:
                    statups.add(new Pair<>(BuffStat.WIND_WALK, x));
                    //break;    thanks Vcoc for noticing WW not showing for other players when changing maps
                case Rogue.DARK_SIGHT:
                case NightWalker.DARK_SIGHT:
                    statups.add(new Pair<>(BuffStat.DARKSIGHT, x));
                    break;
                case Hermit.MESO_UP:
                    statups.add(new Pair<>(BuffStat.MESOUP, x));
                    break;
                case Hermit.SHADOW_PARTNER:
                case NightWalker.SHADOW_PARTNER:
                    statups.add(new Pair<>(BuffStat.SHADOWPARTNER, x));
                    break;
                case ChiefBandit.MESO_GUARD:
                    statups.add(new Pair<>(BuffStat.MESOGUARD, x));
                    break;
                case ChiefBandit.PICKPOCKET:
                    statups.add(new Pair<>(BuffStat.PICKPOCKET, x));
                    break;
                case NightLord.SHADOW_STARS:
                    statups.add(new Pair<>(BuffStat.SHADOW_CLAW, 0));
                    break;
                // PIRATE
                case Pirate.DASH:
                case ThunderBreaker.DASH:
                case Beginner.SPACE_DASH:
                case Noblesse.SPACE_DASH:
                    statups.add(new Pair<>(BuffStat.DASH2, ret.x));
                    statups.add(new Pair<>(BuffStat.DASH, ret.y));
                    break;
                case Buccaneer.SPEED_INFUSION:
                case ThunderBreaker.SPEED_INFUSION:
                    statups.add(new Pair<>(BuffStat.SPEED_INFUSION, x));
                    break;
                case Outlaw.HOMING_BEACON:
                case Corsair.BULLSEYE:
                    statups.add(new Pair<>(BuffStat.HOMING_BEACON, x));
                    break;
                case ThunderBreaker.SPARK:
                    statups.add(new Pair<>(BuffStat.SPARK, x));
                    break;
                // MULTIPLE
                case Aran.POLEARM_BOOSTER:
                case Fighter.AXE_BOOSTER:
                case Fighter.SWORD_BOOSTER:
                case Page.BW_BOOSTER:
                case Page.SWORD_BOOSTER:
                case Spearman.POLEARM_BOOSTER:
                case Spearman.SPEAR_BOOSTER:
                case Hunter.BOW_BOOSTER:
                case Crossbowman.CROSSBOW_BOOSTER:
                case Assassin.CLAW_BOOSTER:
                case Bandit.DAGGER_BOOSTER:
                case FPMage.SPELL_BOOSTER:
                case ILMage.SPELL_BOOSTER:
                case Brawler.KNUCKLER_BOOSTER:
                case Gunslinger.GUN_BOOSTER:
                case DawnWarrior.SWORD_BOOSTER:
                case BlazeWizard.SPELL_BOOSTER:
                case WindArcher.BOW_BOOSTER:
                case NightWalker.CLAW_BOOSTER:
                case ThunderBreaker.KNUCKLER_BOOSTER:
                case Evan.MAGIC_BOOSTER:
                case Beginner.POWER_EXPLOSION:
                case Noblesse.POWER_EXPLOSION:
                case Legend.POWER_EXPLOSION:
                    statups.add(new Pair<>(BuffStat.BOOSTER, x));
                    break;
                case Hero.MAPLE_WARRIOR:
                case Paladin.MAPLE_WARRIOR:
                case DarkKnight.MAPLE_WARRIOR:
                case FPArchMage.MAPLE_WARRIOR:
                case ILArchMage.MAPLE_WARRIOR:
                case Bishop.MAPLE_WARRIOR:
                case Bowmaster.MAPLE_WARRIOR:
                case Marksman.MAPLE_WARRIOR:
                case NightLord.MAPLE_WARRIOR:
                case Shadower.MAPLE_WARRIOR:
                case Corsair.MAPLE_WARRIOR:
                case Buccaneer.MAPLE_WARRIOR:
                case Aran.MAPLE_WARRIOR:
                case Evan.MAPLE_WARRIOR:
                    statups.add(new Pair<>(BuffStat.MAPLE_WARRIOR, ret.x));
                    break;
                // SUMMON
                case Ranger.SILVER_HAWK:
                case Sniper.GOLDEN_EAGLE:
                    statups.add(new Pair<>(BuffStat.SUMMON, 1));
                    monsterStatus.put(MonsterStatus.STUN, 1);
                    break;
                case FPArchMage.ELQUINES:
                case Marksman.FROST_PREY:
                    statups.add(new Pair<>(BuffStat.SUMMON, 1));
                    monsterStatus.put(MonsterStatus.FREEZE, 1);
                    break;
                case Priest.SUMMON_DRAGON:
                case Bowmaster.PHOENIX:
                case ILArchMage.IFRIT:
                case Bishop.BAHAMUT:
                case DarkKnight.BEHOLDER:
                case Outlaw.GAVIOTA:
                case DawnWarrior.SOUL:
                case BlazeWizard.FLAME:
                case WindArcher.STORM:
                case NightWalker.DARKNESS:
                case ThunderBreaker.LIGHTNING:
                case BlazeWizard.IFRIT:
                    statups.add(new Pair<>(BuffStat.SUMMON, 1));
                    break;
                // ----------------------------- MONSTER STATUS ---------------------------------- //
                case Crusader.ARMOR_CRASH:
                case DragonKnight.POWER_CRASH:
                case WhiteKnight.MAGIC_CRASH:
                    monsterStatus.put(MonsterStatus.SEAL_SKILL, 1);
                    break;
                case Rogue.DISORDER:
                    monsterStatus.put(MonsterStatus.WATK, ret.x);
                    monsterStatus.put(MonsterStatus.WDEF, ret.y);
                    break;
                case Corsair.HYPNOTIZE:
                    monsterStatus.put(MonsterStatus.INERTMOB, 1);
                    break;
                case NightLord.NINJA_AMBUSH:
                case Shadower.NINJA_AMBUSH:
                    monsterStatus.put(MonsterStatus.NINJA_AMBUSH, ret.damage);
                    break;
                case Page.THREATEN:
                    monsterStatus.put(MonsterStatus.WATK, ret.x);
                    monsterStatus.put(MonsterStatus.WDEF, ret.y);
                    break;
                case DragonKnight.DRAGON_ROAR:
                    ret.hpR = -x / 100.0;
                    monsterStatus.put(MonsterStatus.STUN, 1);
                    break;
                case Crusader.AXE_COMA:
                case Crusader.SWORD_COMA:
                case Crusader.SHOUT:
                case WhiteKnight.CHARGE_BLOW:
                case Hunter.ARROW_BOMB:
                case ChiefBandit.ASSAULTER:
                case Shadower.BOOMERANG_STEP:
                case Brawler.BACK_SPIN_BLOW:
                case Brawler.DOUBLE_UPPERCUT:
                case Buccaneer.DEMOLITION:
                case Buccaneer.SNATCH:
                case Buccaneer.BARRAGE:
                case Gunslinger.BLANK_SHOT:
                case DawnWarrior.COMA:
                case ThunderBreaker.BARRAGE:
                case Aran.ROLLING_SPIN:
                case Evan.FIRE_BREATH:
                case Evan.BLAZE:
                    monsterStatus.put(MonsterStatus.STUN, 1);
                    break;
                case NightLord.TAUNT:
                case Shadower.TAUNT:
                    monsterStatus.put(MonsterStatus.SHOWDOWN, ret.x);
                    monsterStatus.put(MonsterStatus.MDEF, ret.x);
                    monsterStatus.put(MonsterStatus.WDEF, ret.x);
                    break;
                case ILWizard.COLD_BEAM:
                case ILMage.ICE_STRIKE:
                case ILArchMage.BLIZZARD:
                case ILMage.ELEMENT_COMPOSITION:
                case Sniper.BLIZZARD:
                case Outlaw.ICE_SPLITTER:
                case FPArchMage.PARALYZE:
                case Aran.COMBO_TEMPEST:
                case Evan.ICE_BREATH:
                    monsterStatus.put(MonsterStatus.FREEZE, 1);
                    if (initialLoad) ret.duration *= 2; // Published time is already the final duration.
                    break;
                case FPWizard.SLOW:
                case ILWizard.SLOW:
                case BlazeWizard.SLOW:
                    monsterStatus.put(MonsterStatus.SPEED, ret.x);
                    break;
                case FPWizard.POISON_BREATH:
                case FPMage.ELEMENT_COMPOSITION:
                    monsterStatus.put(MonsterStatus.POISON, 1);
                    break;
                case Priest.DOOM:
                    monsterStatus.put(MonsterStatus.DOOM, 1);
                    break;
                case ILMage.SEAL:
                case FPMage.SEAL:
                case BlazeWizard.SEAL:
                    monsterStatus.put(MonsterStatus.SEAL, 1);
                    break;
                case Hermit.SHADOW_WEB: // shadow web
                case NightWalker.SHADOW_WEB:
                    monsterStatus.put(MonsterStatus.SHADOW_WEB, 1);
                    break;
                case FPArchMage.FIRE_DEMON:
                case ILArchMage.ICE_DEMON:
                    monsterStatus.put(MonsterStatus.POISON, 1);
                    monsterStatus.put(MonsterStatus.FREEZE, 1);
                    break;
                case Evan.PHANTOM_IMPRINT:
                    monsterStatus.put(MonsterStatus.PHANTOM_IMPRINT, x);
                    //ARAN
                case Aran.COMBO_ABILITY:
                    statups.add(new Pair<>(BuffStat.ARAN_COMBO, 100));
                    break;
                case Aran.COMBO_BARRIER:
                    statups.add(new Pair<>(BuffStat.COMBO_BARRIER, ret.x));
                    break;
                case Aran.COMBO_DRAIN:
                    statups.add(new Pair<>(BuffStat.COMBO_DRAIN, ret.x));
                    break;
                case Aran.SMART_KNOCKBACK:
                    statups.add(new Pair<>(BuffStat.SMART_KNOCKBACK, ret.x));
                    break;
                case Aran.BODY_PRESSURE:
                    statups.add(new Pair<>(BuffStat.BODY_PRESSURE, ret.x));
                    break;
                case Aran.SNOW_CHARGE:
                    statups.add(new Pair<>(BuffStat.WK_CHARGE, ret.duration));
                    break;
                default:
                    break;
            }
        }
    }

    /** 收集 Data 直接子节点名到 StatEffect.rawFields（WZ 真实存在的字段；缺省值字段不收录）。 */
    private static void collectRawFields(StatEffect ret, Data source) {
        if (source == null) return;
        java.util.Set<String> fields = new java.util.LinkedHashSet<>();
        for (Data child : source.getChildren()) {
            if (child != null && child.getName() != null) fields.add(child.getName());
        }
        ret.rawFields = java.util.Collections.unmodifiableSet(fields);
    }

    /**
     * @param applyto
     * @param obj
     * @param attack  damage done by the skill
     */
    public void applyPassive(Character applyto, MapObject obj, int attack) {
        if (makeChanceResult()) {
            if (sourceid == FPWizard.MP_EATER || sourceid == ILWizard.MP_EATER || sourceid == Cleric.MP_EATER) { // MP eater
                if (obj == null || obj.getType() != MapObjectType.MONSTER) return;

                Monster mob = (Monster) obj; // x is absorb percentage
                if (!mob.isBoss()) {
                    int absorbMp = Math.min((int) (mob.getMaxMp() * (getX() / 100.0)), mob.getMp());
                    if (absorbMp > 0) {
                        mob.setMp(mob.getMp() - absorbMp);
                        applyto.addMP(absorbMp);
                        applyto.sendPacket(PacketCreator.showOwnBuffEffect(sourceid, 1));
                        applyto.getMap().broadcastMessage(applyto, PacketCreator.showBuffEffect(applyto.getId(), sourceid, 1), false);
                    }
                }
            }
        }
    }

    public boolean applyEchoOfHero(Character applyfrom) {
        Map<Integer, Character> mapPlayers = applyfrom.getMap().getMapPlayers();
        mapPlayers.remove(applyfrom.getId());

        boolean hwResult = applyTo(applyfrom);
        for (Character chr : mapPlayers.values()) {    // Echo of Hero not buffing players in the map detected thanks to Masterrulax
            applyTo(applyfrom, chr, false, null, false, 1);
        }

        return hwResult;
    }

    public boolean applyTo(Character chr) {
        return applyTo(chr, chr, true, null, false, 1);
    }

    public boolean applyTo(Character chr, boolean useMaxRange) {
        return applyTo(chr, chr, true, null, useMaxRange, 1);
    }

    public boolean applyTo(Character chr, Point pos) {
        return applyTo(chr, chr, true, pos, false, 1);
    }

    /** 仅六转远程主动攻击使用，不把扣弹回调传播给队友或其他效果。 */
    public boolean applyWithProjectile(Character chr, BooleanSupplier payProjectile) {
        if (payProjectile == null || !HexaSkillUse.isActive(sourceid)
                || itemConNo != 0 || moveTo != -1 || isShadowClaw()) {
            chr.sendPacket(PacketCreator.enableActions());
            return false;
        }
        return applyTo(chr, chr, true, null, false, 1, payProjectile);
    }

    // primary: the player caster of the buff
    private boolean applyTo(Character applyfrom, Character applyto, boolean primary, Point pos, boolean useMaxRange, int affectedPlayers) {
        return applyTo(applyfrom, applyto, primary, pos, useMaxRange, affectedPlayers, null);
    }

    private boolean applyTo(Character applyfrom, Character applyto, boolean primary, Point pos,
                            boolean useMaxRange, int affectedPlayers, BooleanSupplier payProjectile) {
        if (skill && (sourceid == GM.HIDE || sourceid == SuperGM.HIDE)) {
            applyto.toggleHide(false);
            return true;
        }

        if (primary && isHeal()) {
            affectedPlayers = applyBuff(applyfrom, useMaxRange);
        }

        // 五转 hpRCon 覆盖固定成本。同一次结算只取一次当前值，不能改写全服共用的技能模板。
        int hpCost = primary && hpRCon > 0 ? vSkillHpCost(applyfrom) : hpCon;
        int hpchange = primary && hpRCon > 0 ? -hpCost : calcHPChange(applyfrom, primary, affectedPlayers);
        int mpchange = calcMPChange(applyfrom, primary);
        if (primary) {
            if (itemConNo != 0) {
                if (!applyto.getAbstractPlayerInteraction().hasItem(itemCon, itemConNo)) {
                    applyto.sendPacket(PacketCreator.enableActions());
                    return false;
                }
                InventoryManipulator.removeById(applyto.getClient(), ItemConstants.getInventoryType(itemCon), itemCon, itemConNo, false, true);
            }
        } else {
            if (isResurrection()) {
                hpchange = applyto.getCurrentMaxHp();
                applyto.broadcastStance(applyto.isFacingLeft() ? 5 : 4);
            }
        }

        if (isDispel() && makeChanceResult()) {
            applyto.dispelDebuffs();
        } else if (isCureAllAbnormalStatus()) {
            applyto.purgeDebuffs();
        } else if (isComboReset()) {
            applyto.setCombo((short) 0);
        }
        /*if (applyfrom.getMp() < getMpCon()) {
         AutobanFactory.MPCON.addPoint(applyfrom.getAutobanManager(), "mpCon hack for skill:" + sourceid + "; Player MP: " + applyto.getMp() + " MP Needed: " + getMpCon());
         } */

        int beforeHeal = applyto.getHp();
        boolean paid = payProjectile == null ? applyto.applyHpMpChange(hpCost, hpchange, mpchange)
                : applyto.applyHpMpChange(hpCost, hpchange, mpchange, payProjectile);
        if (!paid) {
            applyto.sendPacket(PacketCreator.enableActions());
            return false;
        }
        if (applyfrom != applyto && hpchange > 0 && applyto.getHp() > beforeHeal
                && applyfrom.getMap() == applyto.getMap()) {
            var instance = applyto.getEventInstance();
            if (instance != null && instance == applyfrom.getEventInstance()) {
                instance.getArtisanRun().support(applyfrom.getId(), applyfrom.getMapId());
            }
        }

        if (moveTo != -1) {
            if (moveTo != applyto.getMapId()) {
                MapleMap target;
                Portal pt;

                if (moveTo == MapId.NONE) {
                    if (sourceid != ItemId.ANTI_BANISH_SCROLL) {
                        target = applyto.getMap().getReturnMap();
                        pt = target.getRandomPlayerSpawnpoint();
                    } else {
                        if (!applyto.canRecoverLastBanish()) {
                            return false;
                        }

                        Pair<Integer, Integer> lastBanishInfo = applyto.getLastBanishData();
                        target = applyto.getWarpMap(lastBanishInfo.getLeft());
                        pt = target.getPortal(lastBanishInfo.getRight());
                    }
                } else {
                    target = applyto.getClient().getWorldServer().getChannel(applyto.getClient().getChannel()).getMapFactory().getMap(moveTo);
                    int targetid = target.getId() / 10000000;
                    if (targetid != 60 && applyto.getMapId() / 10000000 != 61 && targetid != applyto.getMapId() / 10000000 && targetid != 21 && targetid != 20 && targetid != 12 && (applyto.getMapId() / 10000000 != 10 && applyto.getMapId() / 10000000 != 12)) {
                        return false;
                    }

                    pt = target.getRandomPlayerSpawnpoint();
                }

                applyto.changeMap(target, pt);
            } else {
                return false;
            }
        }
        if (isShadowClaw()) {
            short projectileConsume = this.getBulletConsume();  // noticed by shavit

            Inventory use = applyto.getInventory(InventoryType.USE);
            use.lockInventory();
            try {
                Item projectile = null;
                for (int i = 1; i <= use.getSlotLimit(); i++) { // impose order...
                    Item item = use.getItem((short) i);
                    if (item != null) {
                        if (ItemConstants.isThrowingStar(item.getItemId()) && item.getQuantity() >= projectileConsume) {
                            projectile = item;
                            break;
                        }
                    }
                }
                if (projectile == null) {
                    return false;
                } else {
                    InventoryManipulator.removeFromSlot(applyto.getClient(), InventoryType.USE, projectile.getPosition(), projectileConsume, false, true);
                }
            } finally {
                use.unlockInventory();
            }
        }
        SummonMovementType summonMovementType = getSummonMovementType();
        if (overTime || isCygnusFA() || summonMovementType != null) {
            if (summonMovementType != null && pos != null) {
                if (summonMovementType.getValue() == SummonMovementType.STATIONARY.getValue()) {
                    applyto.cancelBuffStats(BuffStat.PUPPET);
                } else {
                    applyto.cancelBuffStats(BuffStat.SUMMON);
                }

                applyto.sendPacket(PacketCreator.enableActions());
            }

            applyBuffEffect(applyfrom, applyto, primary);
        }

        if (primary) {
            if (overTime) {
                applyBuff(applyfrom, useMaxRange);
            }

            if (isMonsterBuff()) {
                applyMonsterBuff(applyfrom);
            }
        }

        if (this.getFatigue() != 0) {
            applyto.getMapleMount().setTiredness(applyto.getMapleMount().getTiredness() + this.getFatigue());
        }

        if (summonMovementType != null && pos != null) {
            final Summon tosummon = new Summon(applyfrom, sourceid, pos, summonMovementType);
            applyfrom.getMap().spawnSummon(tosummon);
            applyfrom.addSummon(sourceid, tosummon);
            tosummon.addHP(x);
            if (isBeholder()) {
                tosummon.addHP(1);
            }
        }
        if (isMagicDoor() && !FieldLimit.DOOR.check(applyto.getMap().getFieldLimit())) { // Magic Door
            int y = applyto.getFh();
            if (y == 0) {
                y = applyto.getMap().getGroundBelow(applyto.getPosition()).y;    // thanks Lame for pointing out unusual cases of doors sending players on ground below
            }
            Point doorPosition = new Point(applyto.getPosition().x, y);
            Door door = new Door(applyto, doorPosition);

            if (door.getOwnerId() >= 0) {
                applyto.applyPartyDoor(door, false);

                door.getTarget().spawnDoor(door.getAreaDoor());
                door.getTown().spawnDoor(door.getTownDoor());
            } else {
                InventoryManipulator.addFromDrop(applyto.getClient(), new Item(ItemId.MAGIC_ROCK, (short) 0, (short) 1), false);

                if (door.getOwnerId() == -3) {
                    applyto.dropMessage(5, "Mystic Door cannot be cast far from a spawn point. Nearest one is at " + door.getDoorStatus().getRight() + "pts " + door.getDoorStatus().getLeft());
                } else if (door.getOwnerId() == -2) {
                    applyto.dropMessage(5, "Mystic Door cannot be cast on a slope, try elsewhere.");
                } else {
                    applyto.dropMessage(5, "There are no door portals available for the town at this moment. Try again later.");
                }

                applyto.cancelBuffStats(BuffStat.SOULARROW);  // cancel door buff
            }
        } else if (isMist()) {
            Rectangle bounds = calculateBoundingBox(sourceid == NightWalker.POISON_BOMB ? pos : applyfrom.getPosition(), applyfrom.isFacingLeft());
            Mist mist = new Mist(bounds, applyfrom, this);
            applyfrom.getMap().spawnMist(mist, getDuration(), mist.isPoisonMist(), false, mist.isRecoveryMist());
        } else if (isTimeLeap()) {
            applyTimeLeap(applyto, Server.getInstance().getCurrentTime());
        } else if (cp != 0 && applyto.getMonsterCarnival() != null) {
            applyto.gainCP(cp);
        } else if (nuffSkill != 0 && applyto.getParty() != null && applyto.getMap().isCPQMap()) { // added by Drago (Dragohe4rt)
            final MCSkill skill = CarnivalFactory.getInstance().getSkill(nuffSkill);
            if (skill != null) {
                final Disease dis = skill.getDisease();
                Party opposition = applyfrom.getParty().getEnemy();
                if (skill.targetsAll()) {
                    for (PartyCharacter enemyChrs : opposition.getPartyMembers()) {
                        Character chrApp = enemyChrs.getPlayer();
                        if (chrApp != null && chrApp.getMap().isCPQMap()) {
                            if (dis == null) {
                                chrApp.dispel();
                            } else {
                                MobSkill mobSkill = MobSkillFactory.getMobSkillOrThrow(dis.getMobSkillType(), skill.level());
                                chrApp.giveDebuff(dis, mobSkill);
                            }
                        }
                    }
                } else {
                    int amount = opposition.getMembers().size();
                    int randd = (int) Math.floor(Math.random() * amount);
                    Character chrApp = applyfrom.getMap().getCharacterById(opposition.getMemberByPos(randd).getId());
                    if (chrApp != null && chrApp.getMap().isCPQMap()) {
                        if (dis == null) {
                            chrApp.dispel();
                        } else {
                            MobSkill mobSkill = MobSkillFactory.getMobSkillOrThrow(dis.getMobSkillType(), skill.level());
                            chrApp.giveDebuff(dis, mobSkill);
                        }
                    }
                }
            }
        } else if (cureDebuffs != null && cureDebuffs.size() > 0) { // added by Drago (Dragohe4rt); null 守卫防 VSkill 路径 NPE
            for (final Disease debuff : cureDebuffs) {
                applyfrom.dispelDebuff(debuff);
            }
        } else if (mobSkill > 0 && mobSkillLevel > 0) {
            MobSkillType mobSkillType = MobSkillType.from(mobSkill).orElseThrow();
            MobSkill ms = MobSkillFactory.getMobSkillOrThrow(mobSkillType, mobSkillLevel);
            Disease dis = Disease.getBySkill(mobSkillType);

            if (target > 0) {
                for (Character chr : applyto.getMap().getAllPlayers()) {
                    if (chr.getId() != applyto.getId()) {
                        chr.giveDebuff(dis, ms);
                    }
                }
            } else {
                applyto.giveDebuff(dis, ms);
            }
        }
        return true;
    }

    private int applyBuff(Character applyfrom, boolean useMaxRange) {
        int affectedc = 1;

        if (isPartyBuff() && (applyfrom.getParty() != null || isGmBuff())) {
            Rectangle bounds = (!useMaxRange) ? calculateBoundingBox(applyfrom.getPosition(), applyfrom.isFacingLeft()) : new Rectangle(Integer.MIN_VALUE / 2, Integer.MIN_VALUE / 2, Integer.MAX_VALUE, Integer.MAX_VALUE);
            List<MapObject> affecteds = applyfrom.getMap().getMapObjectsInRect(bounds, Arrays.asList(MapObjectType.PLAYER));
            List<Character> affectedp = new ArrayList<>(affecteds.size());
            for (MapObject affectedmo : affecteds) {
                Character affected = (Character) affectedmo;
                if (affected != applyfrom && (isGmBuff() || applyfrom.getParty().equals(affected.getParty()))) {
                    if (!isResurrection()) {
                        if (affected.isAlive()) {
                            affectedp.add(affected);
                        }
                    } else {
                        if (!affected.isAlive()) {
                            affectedp.add(affected);
                        }
                    }
                }
            }

            affectedc += affectedp.size();   // used for heal
            for (Character affected : affectedp) {
                applyTo(applyfrom, affected, false, null, useMaxRange, affectedc);
                affected.sendPacket(PacketCreator.showOwnBuffEffect(sourceid, 2));
                affected.getMap().broadcastMessage(affected, PacketCreator.showBuffEffect(affected.getId(), sourceid, 2), false);
            }
        }

        return affectedc;
    }

    private void applyMonsterBuff(Character applyfrom) {
        Rectangle bounds = calculateBoundingBox(applyfrom.getPosition(), applyfrom.isFacingLeft());
        List<MapObject> affected = applyfrom.getMap().getMapObjectsInRect(bounds, Arrays.asList(MapObjectType.MONSTER));
        Skill skill_ = SkillFactory.getSkill(sourceid);
        int i = 0;
        for (MapObject mo : affected) {
            Monster monster = (Monster) mo;
            if (isDispel()) {
                monster.debuffMob(skill_.getId());
            } else if (isSeal() && monster.isBoss()) {  // thanks IxianMace for noticing seal working on bosses
                // do nothing
            } else {
                if (makeChanceResult()) {
                    monster.applyStatus(applyfrom, new MonsterStatusEffect(getMonsterStati(), skill_, null, false), isPoison(), getDuration());
                    if (isCrash()) {
                        monster.debuffMob(skill_.getId());
                    }
                }
            }
            i++;
            if (i >= mobCount) {
                break;
            }
        }
    }

    /**
     * 技能是否定义了攻击/作用范围框。
     */
    public boolean hasBoundingBox() {
        return lt != null && rb != null;
    }

    /**
     * 根据角色当前位置和朝向，计算技能范围框在地图中的实际矩形。
     */
    boolean inCannonPartyRange(Character owner, Character member) {
        return sourceid == 5321053 && lt != null && rb != null && member.getPosition() != null
                && calculateBoundingBox(owner.getPosition(), owner.isFacingLeft()).contains(member.getPosition());
    }

    public Rectangle calculateBoundingBox(Point posFrom, boolean facingLeft) {
        Point mylt;
        Point myrb;
        if (facingLeft) {
            mylt = new Point(lt.x + posFrom.x, lt.y + posFrom.y);
            myrb = new Point(rb.x + posFrom.x, rb.y + posFrom.y);
        } else {
            myrb = new Point(-lt.x + posFrom.x, rb.y + posFrom.y);  // thanks Conrad, April for noticing a disturbance in AoE skill behavior after a hitched refactor here
            mylt = new Point(-rb.x + posFrom.x, lt.y + posFrom.y);
        }
        Rectangle bounds = new Rectangle(mylt.x, mylt.y, myrb.x - mylt.x, myrb.y - mylt.y);
        return bounds;
    }

    public int getBuffLocalDuration() {
        return !GameConfig.getServerBoolean("use_buff_everlasting") ? duration : Integer.MAX_VALUE;
    }

    public void silentApplyBuff(Character chr, long localStartTime) {
        int localDuration = getBuffLocalDuration();
        localDuration = alchemistModifyVal(chr, localDuration, false);
        //CancelEffectAction cancelAction = new CancelEffectAction(chr, this, starttime);
        //ScheduledFuture<?> schedule = TimerManager.getInstance().schedule(cancelAction, ((starttime + localDuration) - Server.getInstance().getCurrentTime()));

        chr.registerEffect(this, localStartTime, localStartTime + localDuration, true);
        SummonMovementType summonMovementType = getSummonMovementType();
        if (summonMovementType != null) {
            final Summon tosummon = new Summon(chr, sourceid, chr.getPosition(), summonMovementType);
            if (!tosummon.isStationary()) {
                chr.addSummon(sourceid, tosummon);
                tosummon.addHP(x);
            }
        }
        if (sourceid == Corsair.BATTLE_SHIP) {
            chr.announceBattleshipHp();
        }
    }

    public final void applyComboBuff(final Character applyto, int combo) {
        final List<Pair<BuffStat, Integer>> stat = Collections.singletonList(new Pair<>(BuffStat.ARAN_COMBO, combo));
        applyto.sendPacket(PacketCreator.giveBuff(sourceid, 99999, stat));

        final long starttime = Server.getInstance().getCurrentTime();
//	final CancelEffectAction cancelAction = new CancelEffectAction(applyto, this, starttime);
//	final ScheduledFuture<?> schedule = TimerManager.getInstance().schedule(cancelAction, ((starttime + 99999) - Server.getInstance().getCurrentTime()));
        applyto.registerEffect(this, starttime, Long.MAX_VALUE, false);
    }

    public final void applyBeaconBuff(final Character applyto, int objectid) { // thanks Thora & Hyun for reporting an issue with homing beacon autoflagging mobs when changing maps
        final List<Pair<BuffStat, Integer>> stat = Collections.singletonList(new Pair<>(BuffStat.HOMING_BEACON, objectid));
        applyto.sendPacket(PacketCreator.giveBuff(1, sourceid, stat));

        final long starttime = Server.getInstance().getCurrentTime();
        applyto.registerEffect(this, starttime, Long.MAX_VALUE, false);
    }

    public void updateBuffEffect(Character target, List<Pair<BuffStat, Integer>> activeStats, long starttime) {
        int localDuration = getBuffLocalDuration();
        localDuration = alchemistModifyVal(target, localDuration, false);

        long leftDuration = (starttime + localDuration) - Server.getInstance().getCurrentTime();
        if (leftDuration > 0) {
            if (isDash() || isInfusion()) {
                target.sendPacket(PacketCreator.givePirateBuff(activeStats, (skill ? sourceid : -sourceid), (int) leftDuration));
            } else {
                target.sendPacket(PacketCreator.giveBuff((skill ? sourceid : -sourceid), (int) leftDuration, activeStats));
            }
        }
    }

    private void applyBuffEffect(Character applyfrom, Character applyto, boolean primary) {
        if (!isMonsterRiding() && !isCouponBuff() && !isMysticDoor() && !isHyperBody() && !isCombo()) {     // last mystic door already dispelled if it has been used before.
            applyto.cancelEffect(this, true, -1);
        }

        List<Pair<BuffStat, Integer>> localstatups = statups;
        int localDuration = getBuffLocalDuration();
        int localsourceid = sourceid;
        int seconds = localDuration / 1000;
        if (sourceid == 5321004 && applyfrom.getSkillLevel(5320044) > 0 && localDuration != Integer.MAX_VALUE) {
            localDuration += 10_000;
        }
        Mount givemount = null;
        if (isMonsterRiding()) {
            int ridingMountId = 0;
            Item mount = applyfrom.getInventory(InventoryType.EQUIPPED).getItem((short) -18);
            if (mount != null) {
                ridingMountId = mount.getItemId();
            }

            if (sourceid == Corsair.BATTLE_SHIP) {
                ridingMountId = ItemId.BATTLESHIP;
            } else if (sourceid == Beginner.SPACESHIP || sourceid == Noblesse.SPACESHIP) {
                ridingMountId = 1932000 + applyto.getSkillLevel(sourceid);
            } else if (sourceid == Beginner.YETI_MOUNT1 || sourceid == Noblesse.YETI_MOUNT1 || sourceid == Legend.YETI_MOUNT1) {
                ridingMountId = 1932003;
            } else if (sourceid == Beginner.YETI_MOUNT2 || sourceid == Noblesse.YETI_MOUNT2 || sourceid == Legend.YETI_MOUNT2) {
                ridingMountId = 1932004;
            } else if (sourceid == Beginner.WITCH_BROOMSTICK || sourceid == Noblesse.WITCH_BROOMSTICK || sourceid == Legend.WITCH_BROOMSTICK) {
                ridingMountId = 1932005;
            } else if (sourceid == Beginner.BALROG_MOUNT || sourceid == Noblesse.BALROG_MOUNT || sourceid == Legend.BALROG_MOUNT) {
                ridingMountId = 1932010;
            }

            // thanks inhyuk for noticing some skill mounts not acting properly for other players when changing maps
            givemount = applyto.mount(ridingMountId, sourceid);
            applyto.getClient().getWorldServer().registerMountHunger(applyto);

            localDuration = sourceid;
            localsourceid = ridingMountId;
            localstatups = Collections.singletonList(new Pair<>(BuffStat.MONSTER_RIDING, 0));
        } else if (isSkillMorph()) {
            for (int i = 0; i < localstatups.size(); i++) {
                if (localstatups.get(i).getLeft().equals(BuffStat.MORPH)) {
                    localstatups.set(i, new Pair<>(BuffStat.MORPH, getMorph(applyto)));
                    break;
                }
            }
        }
        if (primary) {
            localDuration = alchemistModifyVal(applyfrom, localDuration, false);
            applyto.getMap().broadcastMessage(applyto, PacketCreator.showBuffEffect(applyto.getId(), sourceid, 1, (byte) 3), false);
        }
        // [TMS282] 被动锻炼技能 effect 为空、无 statup，原生不走 giveBuff。
        // 补 WATK=0 占位 statup 让 giveBuff(buffid=skillid, duration) 走通，
        // 并把激活状态+时长写 extend_value 供重登恢复。
        if (localstatups.isEmpty() && isTrainingSkill(sourceid) && skill) {
            localstatups = Collections.singletonList(new Pair<>(BuffStat.WATK, 0));
            ExtendUtil.saveOrUpdateExtendValue(
                    String.valueOf(applyto.getId()),
                    ExtendType.CHARACTER_EXTEND.getType(),
                    "training_skill",
                    sourceid + ":" + localDuration);
        }
        if (localstatups.size() > 0) {
            Packet buff = null;
            Packet mbuff = null;
            if (this.isActive(applyto)) {
                buff = PacketCreator.giveBuff((skill ? sourceid : -sourceid), localDuration, localstatups);
            }
            if (isDash()) {
                buff = PacketCreator.givePirateBuff(statups, sourceid, seconds);
                mbuff = PacketCreator.giveForeignPirateBuff(applyto.getId(), sourceid, seconds, localstatups);
            } else if (isWkCharge()) {
                mbuff = PacketCreator.giveForeignWKChargeEffect(applyto.getId(), sourceid, localstatups);
            } else if (isInfusion()) {
                buff = PacketCreator.givePirateBuff(localstatups, sourceid, seconds);
                mbuff = PacketCreator.giveForeignPirateBuff(applyto.getId(), sourceid, seconds, localstatups);
            } else if (isDs()) {
                List<Pair<BuffStat, Integer>> dsstat = Collections.singletonList(new Pair<>(BuffStat.DARKSIGHT, 0));
                mbuff = PacketCreator.giveForeignBuff(applyto.getId(), dsstat);
            } else if (isWw()) {
                List<Pair<BuffStat, Integer>> dsstat = Collections.singletonList(new Pair<>(BuffStat.WIND_WALK, 0));
                mbuff = PacketCreator.giveForeignBuff(applyto.getId(), dsstat);
            } else if (isCombo()) {
                Integer comboCount = applyto.getBuffedValue(BuffStat.COMBO);
                if (comboCount == null) {
                    comboCount = 0;
                }

                List<Pair<BuffStat, Integer>> cbstat = Collections.singletonList(new Pair<>(BuffStat.COMBO, comboCount));
                buff = PacketCreator.giveBuff((skill ? sourceid : -sourceid), localDuration, cbstat);
                mbuff = PacketCreator.giveForeignBuff(applyto.getId(), cbstat);
            } else if (isMonsterRiding()) {
                if (sourceid == Corsair.BATTLE_SHIP) {//hp
                    if (applyto.getBattleshipHp() <= 0) {
                        applyto.resetBattleshipHp();
                    }

                    localstatups = statups;
                }
                buff = PacketCreator.giveBuff(localsourceid, localDuration, localstatups);
                mbuff = PacketCreator.showMonsterRiding(applyto.getId(), givemount);
                localDuration = duration;
            } else if (isShadowPartner()) {
                List<Pair<BuffStat, Integer>> stat = Collections.singletonList(new Pair<>(BuffStat.SHADOWPARTNER, 0));
                mbuff = PacketCreator.giveForeignBuff(applyto.getId(), stat);
            } else if (isSoulArrow()) {
                List<Pair<BuffStat, Integer>> stat = Collections.singletonList(new Pair<>(BuffStat.SOULARROW, 0));
                mbuff = PacketCreator.giveForeignBuff(applyto.getId(), stat);
            } else if (isEnrage()) {
                applyto.handleOrbconsume();
            } else if (isMorph()) {
                List<Pair<BuffStat, Integer>> stat = Collections.singletonList(new Pair<>(BuffStat.MORPH, getMorph(applyto)));
                mbuff = PacketCreator.giveForeignBuff(applyto.getId(), stat);
            } else if (isAriantShield()) {
                List<Pair<BuffStat, Integer>> stat = Collections.singletonList(new Pair<>(BuffStat.AURA, 1));
                mbuff = PacketCreator.giveForeignBuff(applyto.getId(), stat);
            }

            if (buff != null) {
                //Thanks flav for such a simple release! :)
                //Thanks Conrad, Atoot for noticing summons not using buff icon

                applyto.sendPacket(buff);
            }

            long starttime = Server.getInstance().getCurrentTime();
            //CancelEffectAction cancelAction = new CancelEffectAction(applyto, this, starttime);
            //ScheduledFuture<?> schedule = TimerManager.getInstance().schedule(cancelAction, localDuration);
            applyto.registerEffect(this, starttime, starttime + localDuration, false);
            if (mbuff != null) {
                applyto.getMap().broadcastMessage(applyto, mbuff, false);
            }
            if (sourceid == Corsair.BATTLE_SHIP) {
                applyto.announceBattleshipHp();
            }
        }
    }

    private int calcHPChange(Character applyfrom, boolean primary, int affectedPlayers) {
        int hpchange = 0;
        if (hp != 0) {
            if (!skill) {
                if (primary) {
                    hpchange += alchemistModifyVal(applyfrom, hp, true);
                } else {
                    hpchange += hp;
                }
                if (applyfrom.hasDisease(Disease.ZOMBIFY)) {
                    hpchange /= 2;
                }
            } else { // assumption: this is heal
                float hpHeal = (applyfrom.getCurrentMaxHp() * (float) hp / (100.0f * affectedPlayers));
                hpchange += hpHeal;
                if (applyfrom.hasDisease(Disease.ZOMBIFY)) {
                    hpchange = -hpchange;
                    hpCon = 0;
                }
            }
        }
        if (hpR != 0) {
            hpchange += (int) (applyfrom.getCurrentMaxHp() * hpR) / (applyfrom.hasDisease(Disease.ZOMBIFY) ? 2 : 1);
        }
        if (primary) {
            if (hpCon != 0) {
                hpchange -= hpCon;
            }
        }
        if (isChakra()) {
            hpchange += makeHealHP(getY() / 100.0, applyfrom.getTotalLuk(), 2.3, 3.5);
        } else if (sourceid == SuperGM.HEAL_PLUS_DISPEL) {
            hpchange += applyfrom.getCurrentMaxHp();
        }

        return hpchange;
    }

    private int makeHealHP(double rate, double stat, double lowerfactor, double upperfactor) {
        return (int) ((Math.random() * ((int) (stat * upperfactor * rate) - (int) (stat * lowerfactor * rate) + 1)) + (int) (stat * lowerfactor * rate));
    }

    private int vSkillHpCost(Character player) {
        // TMS282 Job.applyHpCost 与 DemonicBlast.begin：按最大生命值计算，至少保留 1 HP。
        return Math.clamp((long) player.getCurrentMaxHp() * hpRCon / 100, 0, Math.max(0, player.getHp() - 1));
    }

    /** 预检沿用实际扣费算法，避免五转受魔力削弱等影响时误报或空蓝造成伤害。 */
    public boolean canPayVSkillCost(Character player) {
        return player.isAlive() && (hpRCon > 0 || player.getHp() > hpCon)
                && (long) player.getMp() + calcMPChange(player, true) >= 0;
    }

    private int calcMPChange(Character applyfrom, boolean primary) {
        int mpchange = 0;
        if (mp != 0) {
            if (primary) {
                mpchange += alchemistModifyVal(applyfrom, mp, true);
            } else {
                mpchange += mp;
            }
        }
        if (mpR != 0) {
            mpchange += (int) (applyfrom.getCurrentMaxMp() * mpR);
        }
        if (primary) {
            // TMS282 的 mpRCon 覆盖固定消耗，随后套用本服现有天赋及减耗效果。
            int cost = mpRCon > 0
                    ? Math.clamp((long) applyfrom.getCurrentMaxMp() * mpRCon / 100, 0, Integer.MAX_VALUE)
                    : mpCon;
            if (cost != 0) {
                double mod = 1.0;
                boolean isAFpMage = applyfrom.getJob().isA(Job.FP_MAGE);
                boolean isCygnus = applyfrom.getJob().isA(Job.BLAZEWIZARD2);
                boolean isEvan = applyfrom.getJob().isA(Job.EVAN7);
                if (isAFpMage || isCygnus || isEvan || applyfrom.getJob().isA(Job.IL_MAGE)) {
                    Skill amp = isAFpMage ? SkillFactory.getSkill(FPMage.ELEMENT_AMPLIFICATION) : (isCygnus ? SkillFactory.getSkill(BlazeWizard.ELEMENT_AMPLIFICATION) : (isEvan ? SkillFactory.getSkill(Evan.MAGIC_AMPLIFICATION) : SkillFactory.getSkill(ILMage.ELEMENT_AMPLIFICATION)));
                    int ampLevel = applyfrom.getSkillLevel(amp);
                    if (ampLevel > 0) {
                        mod = amp.getEffect(ampLevel).getX() / 100.0;
                    }
                }
                // 2026-11-29 天赋系统：魔力削弱——降低技能 MP 消耗（每级 10%，满级免耗）。
                try {
                    int manaDown = applyfrom.getTalentLevels().getOrDefault(
                            org.gms.combat.provider.TalentConfig.T_MANA_DOWN, 0);
                    if (manaDown > 0) {
                        mod *= Math.max(0.0, 1.0 - 0.10 * manaDown);
                    }
                } catch (Throwable ignored) {
                    // 天赋未就绪时跳过
                }
                mpchange -= cost * mod;
                if (applyfrom.getBuffedValue(BuffStat.INFINITY) != null) {
                    mpchange = 0;
                } else if (applyfrom.getBuffedValue(BuffStat.CONCENTRATE) != null) {
                    mpchange -= (int) (mpchange * (applyfrom.getBuffedValue(BuffStat.CONCENTRATE).doubleValue() / 100));
                }
            }
        }
        if (sourceid == SuperGM.HEAL_PLUS_DISPEL) {
            mpchange += applyfrom.getCurrentMaxMp();
        }

        return mpchange;
    }

    private int alchemistModifyVal(Character chr, int val, boolean withX) {
        if (!skill && (chr.getJob().isA(Job.HERMIT) || chr.getJob().isA(Job.NIGHTWALKER3))) {
            StatEffect alchemistEffect = getAlchemistEffect(chr);
            if (alchemistEffect != null) {
                return (int) (val * ((withX ? alchemistEffect.getX() : alchemistEffect.getY()) / 100.0));
            }
        }
        return val;
    }

    private StatEffect getAlchemistEffect(Character chr) {
        int id = Hermit.ALCHEMIST;
        if (chr.isCygnus()) {
            id = NightWalker.ALCHEMIST;
        }
        int alchemistLevel = chr.getSkillLevel(SkillFactory.getSkill(id));
        return alchemistLevel == 0 ? null : SkillFactory.getSkill(id).getEffect(alchemistLevel);
    }

    private boolean isGmBuff() {
        switch (sourceid) {
            case Beginner.ECHO_OF_HERO:
            case Noblesse.ECHO_OF_HERO:
            case Legend.ECHO_OF_HERO:
            case Evan.ECHO_OF_HERO:
            case SuperGM.HEAL_PLUS_DISPEL:
            case SuperGM.HASTE:
            case SuperGM.HOLY_SYMBOL:
            case SuperGM.BLESS:
            case SuperGM.RESURRECTION:
            case SuperGM.HYPER_BODY:
                return true;
            default:
                return false;
        }
    }

    private boolean isMonsterBuff() {
        if (!skill) {
            return false;
        }
        switch (sourceid) {
            case Page.THREATEN:
            case FPWizard.SLOW:
            case ILWizard.SLOW:
            case FPMage.SEAL:
            case ILMage.SEAL:
            case Priest.DOOM:
            case Hermit.SHADOW_WEB:
            case NightLord.NINJA_AMBUSH:
            case Shadower.NINJA_AMBUSH:
            case BlazeWizard.SLOW:
            case BlazeWizard.SEAL:
            case NightWalker.SHADOW_WEB:
            case Crusader.ARMOR_CRASH:
            case DragonKnight.POWER_CRASH:
            case WhiteKnight.MAGIC_CRASH:
            case Priest.DISPEL:
            case SuperGM.HEAL_PLUS_DISPEL:
                return true;
        }
        return false;
    }

    private boolean isPartyBuff() {
        // 五转 common 的攻击范围不授予旧版队伍增益。
        if (VSkillUse.isFifthJob(sourceid) || lt == null || rb == null) {
            return false;
        }
        // wk charges have lt and rb set but are neither player nor monster buffs
        return (sourceid < 1211003 || sourceid > 1211008) && sourceid != Paladin.SWORD_HOLY_CHARGE && sourceid != Paladin.BW_HOLY_CHARGE && sourceid != DawnWarrior.SOUL_CHARGE;
    }

    private boolean isHeal() {
        return sourceid == Cleric.HEAL || sourceid == SuperGM.HEAL_PLUS_DISPEL;
    }

    private boolean isResurrection() {
        return sourceid == Bishop.RESURRECTION || sourceid == GM.RESURRECTION || sourceid == SuperGM.RESURRECTION;
    }

    private boolean isTimeLeap() {
        return sourceid == Buccaneer.TIME_LEAP;
    }

    static void applyTimeLeap(Character target, long now) {
        if (target.getJob() != Job.HERO) {
            target.removeAllCooldownsExcept(Buccaneer.TIME_LEAP, true);
            return;
        }
        // 六转起源有独立的持久化冷却。只清理快照中仍匹配的普通技能，不能先归零再补发。
        for (var row : target.getAllCooldowns()) {
            int id = row.skillId;
            if (id == Buccaneer.TIME_LEAP || id == HeroOrigin.SLASH) continue;
            if (target.reduceVCoreCooldown(id, row.startTime, row.length, now, 0)) {
                target.sendPacket(PacketCreator.skillCooldown(id, 0));
            }
        }
    }

    public boolean isDragonBlood() {
        return skill && sourceid == DragonKnight.DRAGON_BLOOD;
    }

    public boolean isBerserk() {
        return skill && sourceid == DarkKnight.BERSERK;
    }

    public boolean isRecovery() {
        return sourceid == Beginner.RECOVERY || sourceid == Noblesse.RECOVERY || sourceid == Legend.RECOVERY || sourceid == Evan.RECOVERY;
    }

    public boolean isMapChair() {
        return sourceid == Beginner.MAP_CHAIR || sourceid == Noblesse.MAP_CHAIR || sourceid == Legend.MAP_CHAIR;
    }

    public static boolean isMapChair(int sourceid) {
        return sourceid == Beginner.MAP_CHAIR || sourceid == Noblesse.MAP_CHAIR || sourceid == Legend.MAP_CHAIR;
    }

    public static boolean isHpMpRecovery(int sourceid) {
        return sourceid == ItemId.RUSSELLONS_PILLS || sourceid == ItemId.SORCERERS_POTION;
    }

    public static boolean isAriantShield(int sourceid) {
        return sourceid == ItemId.ARPQ_SHIELD;
    }

    private boolean isDs() {
        return skill && (sourceid == Rogue.DARK_SIGHT || sourceid == NightWalker.DARK_SIGHT);
    }

    private boolean isWw() {
        return skill && (sourceid == WindArcher.WIND_WALK);
    }

    private boolean isCombo() {
        return skill && (sourceid == Crusader.COMBO || sourceid == DawnWarrior.COMBO);
    }

    private boolean isEnrage() {
        return skill && sourceid == Hero.ENRAGE;
    }

    public boolean isBeholder() {
        return skill && sourceid == DarkKnight.BEHOLDER;
    }

    private boolean isShadowPartner() {
        return skill && (sourceid == Hermit.SHADOW_PARTNER || sourceid == NightWalker.SHADOW_PARTNER);
    }

    private boolean isChakra() {
        return skill && sourceid == ChiefBandit.CHAKRA;
    }

    private boolean isCouponBuff() {
        return ItemId.isRateCoupon(sourceid);
    }

    private boolean isAriantShield() {
        int itemid = sourceid;
        return isAriantShield(itemid);
    }

    private boolean isMysticDoor() {
        return skill && sourceid == Priest.MYSTIC_DOOR;
    }

    public boolean isMonsterRiding() {
        return skill && !VSkillUse.isFifthJob(sourceid) && (sourceid % 10000000 == 1004 || sourceid == Corsair.BATTLE_SHIP || sourceid == Beginner.SPACESHIP || sourceid == Noblesse.SPACESHIP
                || sourceid == Beginner.YETI_MOUNT1 || sourceid == Beginner.YETI_MOUNT2 || sourceid == Beginner.WITCH_BROOMSTICK || sourceid == Beginner.BALROG_MOUNT
                || sourceid == Noblesse.YETI_MOUNT1 || sourceid == Noblesse.YETI_MOUNT2 || sourceid == Noblesse.WITCH_BROOMSTICK || sourceid == Noblesse.BALROG_MOUNT
                || sourceid == Legend.YETI_MOUNT1 || sourceid == Legend.YETI_MOUNT2 || sourceid == Legend.WITCH_BROOMSTICK || sourceid == Legend.BALROG_MOUNT);
    }

    public boolean isMagicDoor() {
        return skill && sourceid == Priest.MYSTIC_DOOR;
    }

    public boolean isPoison() {
        return skill && (sourceid == FPMage.POISON_MIST || sourceid == FPWizard.POISON_BREATH || sourceid == FPMage.ELEMENT_COMPOSITION || sourceid == NightWalker.POISON_BOMB || sourceid == BlazeWizard.FLAME_GEAR);
    }

    public boolean isMorph() {
        return morphId > 0;
    }

    public boolean isMorphWithoutAttack() {
        return morphId > 0 && morphId < 100; // Every morph item I have found has been under 100, pirate skill transforms start at 1000.
    }

    private boolean isMist() {
        return skill && (sourceid == FPMage.POISON_MIST || sourceid == Shadower.SMOKE_SCREEN || sourceid == BlazeWizard.FLAME_GEAR || sourceid == NightWalker.POISON_BOMB || sourceid == Evan.RECOVERY_AURA);
    }

    private boolean isSoulArrow() {
        return skill && (sourceid == Hunter.SOUL_ARROW || sourceid == Crossbowman.SOUL_ARROW || sourceid == WindArcher.SOUL_ARROW);
    }

    private boolean isShadowClaw() {
        return skill && sourceid == NightLord.SHADOW_STARS;
    }

    private boolean isCrash() {
        return skill && (sourceid == DragonKnight.POWER_CRASH || sourceid == Crusader.ARMOR_CRASH || sourceid == WhiteKnight.MAGIC_CRASH);
    }

    private boolean isSeal() {
        return skill && (sourceid == ILMage.SEAL || sourceid == FPMage.SEAL || sourceid == BlazeWizard.SEAL);
    }

    private boolean isDispel() {
        return skill && (sourceid == Priest.DISPEL || sourceid == SuperGM.HEAL_PLUS_DISPEL);
    }

    private boolean isCureAllAbnormalStatus() {
        if (skill) {
            return isHerosWill(sourceid);
        } else {
            return sourceid == ItemId.WHITE_ELIXIR;
        }
    }

    public static boolean isHerosWill(int skillid) {
        switch (skillid) {
            case Hero.HEROS_WILL:
            case Paladin.HEROS_WILL:
            case DarkKnight.HEROS_WILL:
            case FPArchMage.HEROS_WILL:
            case ILArchMage.HEROS_WILL:
            case Bishop.HEROS_WILL:
            case Bowmaster.HEROS_WILL:
            case Marksman.HEROS_WILL:
            case NightLord.HEROS_WILL:
            case Shadower.HEROS_WILL:
            case Buccaneer.PIRATES_RAGE:
            case 5321006: // 火炮手的净化
            case Aran.HEROS_WILL:
                return true;

            default:
                return false;
        }
    }

    private boolean isWkCharge() {
        if (!skill) {
            return false;
        }

        for (Pair<BuffStat, Integer> p : statups) {
            if (p.getLeft().equals(BuffStat.WK_CHARGE)) {
                return true;
            }
        }

        return false;
    }

    private boolean isDash() {
        return skill && (sourceid == Pirate.DASH || sourceid == ThunderBreaker.DASH || sourceid == Beginner.SPACE_DASH || sourceid == Noblesse.SPACE_DASH);
    }

    private boolean isSkillMorph() {
        return skill && (sourceid == Buccaneer.SUPER_TRANSFORMATION || sourceid == Marauder.TRANSFORMATION || sourceid == WindArcher.EAGLE_EYE || sourceid == ThunderBreaker.TRANSFORMATION);
    }

    private boolean isInfusion() {
        return skill && (sourceid == Buccaneer.SPEED_INFUSION || sourceid == Corsair.HEROS_WILL || sourceid == ThunderBreaker.SPEED_INFUSION);
    }

    private boolean isCygnusFA() {
        return skill && (sourceid == DawnWarrior.FINAL_ATTACK || sourceid == WindArcher.FINAL_ATTACK);
    }

    private boolean isHyperBody() {
        return skill && (sourceid == Spearman.HYPER_BODY || sourceid == GM.HYPER_BODY || sourceid == SuperGM.HYPER_BODY);
    }

    private boolean isComboReset() {
        return sourceid == Aran.COMBO_BARRIER || sourceid == Aran.COMBO_DRAIN;
    }

    private int getFatigue() {
        return fatigue;
    }

    private int getMorph() {
        return morphId;
    }

    private int getMorph(Character chr) {
        if (morphId == 1000 || morphId == 1001 || morphId == 1003) { // morph skill
            return chr.getGender() == 0 ? morphId : morphId + 100;
        }
        return morphId;
    }

    private SummonMovementType getSummonMovementType() {
        if (!skill) {
            return null;
        }
        switch (sourceid) {
            case Ranger.PUPPET:
            case Sniper.PUPPET:
            case WindArcher.PUPPET:
            case Outlaw.OCTOPUS:
            case Corsair.WRATH_OF_THE_OCTOPI:
            case 5321003:
            case 5321052:
                return SummonMovementType.STATIONARY;
            case Ranger.SILVER_HAWK:
            case Sniper.GOLDEN_EAGLE:
            case Priest.SUMMON_DRAGON:
            case Marksman.FROST_PREY:
            case Bowmaster.PHOENIX:
            case Outlaw.GAVIOTA:
                return SummonMovementType.CIRCLE_FOLLOW;
            case DarkKnight.BEHOLDER:
            case FPArchMage.ELQUINES:
            case ILArchMage.IFRIT:
            case Bishop.BAHAMUT:
            case DawnWarrior.SOUL:
            case BlazeWizard.FLAME:
            case BlazeWizard.IFRIT:
            case WindArcher.STORM:
            case NightWalker.DARKNESS:
            case ThunderBreaker.LIGHTNING:
            case 5321004:
            case 400051038:
                return SummonMovementType.FOLLOW;
        }
        return null;
    }

    public boolean isSkill() {
        return skill;
    }

    /** 083 的 HYPERBODY 为百分比，猴子魔法三个独立平加值只参与角色本地属性重算。 */
    public int getPartyStat() {
        return partyStat;
    }

    public int getPartyHp() {
        return partyHp;
    }

    public int getPartyMp() {
        return partyMp;
    }

    public int getSourceId() {
        return sourceid;
    }
    // 2026-12-01：公会技能模板 getter（对齐 197 MapleStatEffect）。
    public int getPeriod() { return period; }
    public int getReqGuildLevel() { return reqGuildLevel; }
    public int getLevel() { return level; }
    public void setSourceId(int id) {
        sourceid = id;
    }
    public int getBuffSourceId() {
        return skill ? sourceid : -sourceid;
    }

    public boolean makeChanceResult() {
        return prop == 1.0 || Math.random() < prop;
    }

    /*
     private static class CancelEffectAction implements Runnable {

     private StatEffect effect;
     private WeakReference<Character> target;
     private long startTime;

     public CancelEffectAction(Character target, StatEffect effect, long startTime) {
     this.effect = effect;
     this.target = new WeakReference<>(target);
     this.startTime = startTime;
     }

     @Override
     public void run() {
     Character realTarget = target.get();
     if (realTarget != null) {
     realTarget.cancelEffect(effect, false, startTime);
     }
     }
     }
     */
    public short getHp() {
        return hp;
    }

    public short getMp() {
        return mp;
    }

    public double getHpRate() {
        return hpR;
    }

    public double getMpRate() {
        return mpR;
    }

    public byte getHpR() {
        return mhpR;
    }

    public byte getMpR() {
        return mmpR;
    }

    public short getHpRRate() {
        return mhpRRate;
    }

    public short getMpRRate() {
        return mmpRRate;
    }

    public short getHpCon() {
        return hpCon;
    }

    public short getMpCon() {
        return mpCon;
    }

    public short getMatk() {
        return matk;
    }

    public short getWatk() {
        return watk;
    }

    public int getDuration() {
        return duration;
    }

    public List<Pair<BuffStat, Integer>> getStatups() {
        return statups;
    }

    public boolean sameSource(StatEffect effect) {
        return this.sourceid == effect.sourceid && this.skill == effect.skill;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getDamage() {
        return damage;
    }

    int attackDelayMillis() {
        return attackDelay;
    }

    public int getAttackCount() {
        return attackCount;
    }

    public int getMobCount() {
        return mobCount;
    }

    /**
     * [VSkill-6th] 带角色的攻击段数（含职业特例 + VCore 加成链）。
     * 权威依据：197 MapleStatEffect.java:1890-1945 getAttackCount(MapleCharacter)。
     * 零回归守卫：非 VSkill（5转 40000-40005 / 6转 HEXA）直接返回原值，
     * 老技能行为与改动前完全一致（197 原版对所有技能加成为 s9 无数据源，避免引入回归）。
     *
     * @param chr 释放者；null 时退化为无角色加成的原值
     */
    public int getAttackCount(Character chr) {
        int base = this.attackCount;
        if (CannoneerSkillUse.isBook(sourceid)) return CannoneerSkillUse.lines(chr, sourceid, base);
        if (chr == null || !Skill.isVSkill(this.sourceid)) {
            return base; // 其他非 VSkill 保持原值
        }
        int attackCount = base;
        // 职业特例：197 MapleStatEffect.java:1892-1942 switch（承接技能覆盖攻击段数）
        switch (this.sourceid) {
            case 63111012: { // 197:1893-1900：原版取 hasBuffEffect(63121044).x 覆盖段数。
                // s9 无 63121044 buff 常量/数据（全库检索确认），禁臆造 → 降级为无覆盖，保持基础段数。
                break;
            }
            case 164101002: { // 197:1901
                StatEffect ef = getChrSkillEffect(chr, 164101001);
                if (ef != null) {
                    attackCount = ef.attackCount;
                }
                break;
            }
            case 164111010: { // 197:1909
                StatEffect ef = getChrSkillEffect(chr, 164111009);
                if (ef != null) {
                    attackCount = ef.attackCount;
                }
                break;
            }
            case 164111005: // 197:1917
            case 164111006: {
                StatEffect ef = getChrSkillEffect(chr, 164111004);
                if (ef != null) {
                    attackCount = ef.attackCount;
                }
                break;
            }
            case 164121002: { // 197:1926
                StatEffect ef = getChrSkillEffect(chr, 164121001);
                if (ef != null) {
                    attackCount = ef.attackCount;
                }
                break;
            }
            case 175111003: { // 197:1934
                StatEffect ef = getChrSkillEffect(chr, 175111002);
                if (ef != null) {
                    attackCount = ef.y; // 197: getInfoValue(s2)，s9 StatEffect 无 s2，用 y 近似
                }
                break;
            }
        }
        // 197:1943-1944 addcount = (3220015 技能>0 && attackCount>=2) ? 1 : 0
        int addcount = (chr.getSkillLevel(3220015) > 0 && base >= 2) ? 1 : 0;
        // VCore 加成：197 chr.getStat().getAttackCount(sourceid) 由 add_skill_attackCount map 提供；
        // s9 VCoreSkillEntry(VCoreSkillEntry.java:24-46) 无该字段、无数据源，返回 0（禁臆造）。
        int vcoreBonus = getVCoreAttackCountBonus(chr, this.sourceid);
        return attackCount + vcoreBonus + addcount;
    }

    /**
     * [VSkill-6th] 带角色的命中目标数（含职业特例 + VCore 加成链）。
     * 权威依据：197 MapleStatEffect.java:1968-1994 getMobCount(MapleCharacter)。
     * 零回归守卫同 getAttackCount(chr)：非 VSkill 直接返回原值。
     */
    public int getMobCount(Character chr) {
        int base = this.mobCount;
        if (sourceid == 5321000 && chr != null && chr.getJob() == org.gms.client.Job.CANNONEER4
                && chr.getSkillLevel(5320047) > 0) return Math.min(base + 2, 15);
        if (chr == null || !Skill.isVSkill(this.sourceid)) {
            return base;
        }
        int count = base;
        switch (this.sourceid) { // 197:1970-1992
            case 164101002: count = getChrSkillEffectValue(chr, 164101001, true); break;
            case 164111010: count = getChrSkillEffectValue(chr, 164111009, true); break;
            case 164111002: count = getChrSkillEffectValue(chr, 164111001, true); break;
            case 164111005: // fall through
            case 164111006: count = getChrSkillEffectValue(chr, 164111004, true); break;
            case 164121002: count = getChrSkillEffectValue(chr, 164121001, true); break;
        }
        // VCore 加成：197 chr.getStat().getMobCount(sourceid) → s9 无数据源，返回 0（禁臆造）。
        return count + getVCoreMobCountBonus(chr, this.sourceid);
    }

    /** 取角色某技能当前等级的 effect（对齐 197 MapleCharacter.getSkillEffect:3205-3218）。 */
    private static StatEffect getChrSkillEffect(Character chr, int skillId) {
        int level = chr.getSkillLevel(skillId);
        if (level <= 0) {
            return null;
        }
        Skill skill = SkillFactory.getSkill(skillId);
        return skill == null ? null : skill.getEffect(level);
    }

    /** 取角色某技能 effect 的 mobCount（对齐 197 getEffectValue(id, MapleStatInfo.mobCount):3220-3226）。 */
    private static int getChrSkillEffectValue(Character chr, int skillId, boolean mobCount) {
        StatEffect ef = getChrSkillEffect(chr, skillId);
        return ef == null ? 0 : (mobCount ? ef.mobCount : ef.attackCount);
    }

    /**
     * [VSkill-6th] VCore 攻击段数加成扩展点。
     * s9 VCoreSkillEntry 无 attackCount/targetPlus 字段（见 VCoreSkillEntry.java:24-46），
     * 197 add_skill_attackCount(PlayerStats.java:8112-8117) 无对应数据源 → 返回 0。
     * 未来接入 TMS282 VCore 模板数据时只需实现本方法，不改调用方。
     */
    private static int getVCoreAttackCountBonus(Character chr, int sourceid) {
        return 0;
    }

    /** [VSkill-6th] VCore 目标数加成扩展点，同上，s9 无数据源返回 0。 */
    private static int getVCoreMobCountBonus(Character chr, int sourceid) {
        return 0;
    }

    public int getFixDamage() {
        return fixdamage;
    }

    public short getBulletCount() {
        return bulletCount;
    }

    public short getBulletConsume() {
        return bulletConsume;
    }

    public int getMoneyCon() {
        return moneyCon;
    }

    public int getCooldown() {
        return cooldown;
    }

    public Map<MonsterStatus, Integer> getMonsterStati() {
        return monsterStatus;
    }

    /** Prepare a private effect for new casts. Never write to a WZ template or a running buff. */
    public StatEffect withSchemeFields(Map<String, Object> fields) {
        try {
            StatEffect copy = (StatEffect) super.clone();
            copy.applySchemeFields(fields);
            if ((sourceid == 5321012 || MercedesTraining.ranged(sourceid)) && fields.containsKey("bulletCount")
                    && !fields.containsKey("attackCount") && !rawFields.contains("attackCount")) {
                copy.attackCount = copy.bulletCount;
            }
            if (statups != null) {
                if (derivedBegin >= 0 && (fields.containsKey("x") || fields.containsKey("y")
                        || fields.containsKey("time"))) {
                    copy.statups = new ArrayList<>(statups.subList(0, derivedBegin));
                    copy.monsterStatus = new EnumMap<>(MonsterStatus.class);
                    deriveSkillStats(copy, copy.statups, copy.monsterStatus, false);
                    copy.derivedEnd = copy.statups.size();
                    copy.statups.addAll(statups.subList(derivedEnd, statups.size()));
                } else {
                    copy.statups = new ArrayList<>(statups);
                }
                if (attackBuffStart >= 0 && (fields.containsKey("watk") || fields.containsKey("matk"))) {
                    copy.rebuildAttackBuffs(this);
                }
            }
            return copy;
        } catch (CloneNotSupportedException impossible) {
            throw new AssertionError(impossible);
        }
    }

    // Rebuild only the generic attack/defense prefix. Zero values have no buff slot.
    private void rebuildAttackBuffs(StatEffect previous) {
        int end = attackBuffStart + (previous.watk != 0 ? 1 : 0) + (previous.wdef != 0 ? 1 : 0)
                + (previous.matk != 0 ? 1 : 0);
        var prefix = new ArrayList<Pair<BuffStat, Integer>>(3);
        addBuffStatPairToListIfNotZero(prefix, BuffStat.WATK, (int) watk);
        addBuffStatPairToListIfNotZero(prefix, BuffStat.WDEF, (int) wdef);
        addBuffStatPairToListIfNotZero(prefix, BuffStat.MATK, (int) matk);
        statups.subList(attackBuffStart, end).clear();
        statups.addAll(attackBuffStart, prefix);
        if (derivedBegin >= 0) {
            int change = attackBuffStart + prefix.size() - end;
            derivedBegin += change;
            derivedEnd += change;
        } else if (!CannoneerSkillUse.summon(sourceid)) {
            overTime = !statups.isEmpty();
        }
    }

    /**
     * 技改方案热应用：仅覆盖管理端可编辑字段（WZ 名 → StatEffect 成员）。
     * 未知键忽略；null 值跳过。
     */
    public void applySchemeFields(Map<String, Object> fields) {
        if (fields == null || fields.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Object> e : fields.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) {
                continue;
            }
            final String key = e.getKey();
            final int asInt = toInt(e.getValue());
            switch (key) {
                case "damage" -> this.damage = asInt;
                case "mad", "matk" -> this.matk = (short) asInt;
                case "pad", "watk" -> this.watk = (short) asInt;
                case "attackCount" -> this.attackCount = asInt;
                case "mobCount" -> this.mobCount = asInt;
                case "bulletCount" -> this.bulletCount = (short) asInt;
                case "bulletConsume" -> this.bulletConsume = (short) asInt;
                case "hpCon" -> this.hpCon = (short) asInt;
                case "mpCon" -> this.mpCon = (short) asInt;
                // 与 loadFromData():241 完全一致：s9 的 WZ `time` 直接赋给 duration，不换算。
                // 若技改表用秒，请显式传 durationMs = 秒*1000，避免口径漂移。
                case "time", "duration" -> this.duration = asInt;
                case "durationMs" -> this.duration = asInt;
                case "cooltime", "cooldown" -> this.cooldown = asInt;
                case "x" -> this.x = asInt;
                case "y" -> this.y = asInt;
                case "prop" -> this.prop = e.getValue() instanceof Number n
                        ? (n.doubleValue() > 1.0 ? n.doubleValue() / 100.0 : n.doubleValue())
                        : this.prop;
                case "fixdamage" -> this.fixdamage = asInt;
                default -> {
                    // ignore unsupported
                }
            }
        }
    }

    private static int toInt(Object v) {
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (Exception e) {
            return 0;
        }
    }

    /** [TMS282] 被动锻炼技能 ID：武器锻炼/高级武器锻炼/装饰品强化/上级装饰品强化。 */
    private static boolean isTrainingSkill(int id) {
        return id == 80002362 || id == 80002363 || id == 80002364 || id == 80002365;
    }

}
