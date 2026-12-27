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
package org.gms.client;

import org.gms.constants.skills.Aran;
import org.gms.constants.skills.Archer;
import org.gms.constants.skills.Assassin;
import org.gms.constants.skills.Bandit;
import org.gms.constants.skills.Beginner;
import org.gms.constants.skills.Bishop;
import org.gms.constants.skills.BlazeWizard;
import org.gms.constants.skills.Bowmaster;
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
import org.gms.constants.skills.Warrior;
import org.gms.constants.skills.WhiteKnight;
import org.gms.constants.skills.WindArcher;
import org.gms.constants.HexaMatrixConstants;
import org.gms.provider.Data;
import org.gms.provider.DataDirectoryEntry;
import org.gms.provider.DataFileEntry;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.DataTool;
import org.gms.provider.wz.WZFiles;
import org.gms.server.StatEffect;
import org.gms.server.life.Element;

import java.util.HashMap;
import java.util.Map;

public class SkillFactory {
    /** [VSkill] 上线级日志：VSkill/6转加载结果与缺口告警。 */
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(SkillFactory.class);
    private static volatile Map<Integer, Skill> skills = new HashMap<>();
    private static final DataProvider datasource = DataProviderFactory.getDataProvider(WZFiles.SKILL);
    /**
     * [技改管理端性能] String.wz/Skill.img（技能名/描述）的共享只读快照。
     * 修复前 getSkillName/getSkillDesc 每次都 DataProviderFactory.getDataProvider(STRING).getData("Skill.img")，
     * 而 getDataProvider 每次 new XMLWZFile()（递归扫整个 String.wz 目录）、getData 每次 new XMLDomMapleData
     * 全量 DOM 解析 Skill.img.xml；skillTree 对 2651 个技能逐个调用两者 → 实测 36s。
     * 这里做成单例 provider + 一次解析的 Data 缓存，行为不变（XMLDomMapleData 只读、getChildByPath/getChildren 皆 synchronized）。
     */
    private static final DataProvider stringDatasource = DataProviderFactory.getDataProvider(WZFiles.STRING);
    private static volatile Data stringSkillData;
    /**
     * [V技能名修复 2026-12-08] 原版 String.wz/Skill.img 缓存。
     * 中文版 wz-zh-CN/String.wz/Skill.img.xml 被裁剪（1.0MB vs 原版 1.6MB），不含 400001000 等
     * V 技能名节点；LocalizedDataProvider 优先返回中文版导致 getSkillName 查不到 → 名字兜底成数字 ID。
     * 这里缓存原版，localized 查不到时回退原版取值。
     */
    private static volatile Data stringSkillDataBase;

    /** String.wz/Skill.img 只读缓存（懒加载，双重检查；解析失败返回 null 由调用方兜底）。 */
    private static Data stringSkillData() {
        Data d = stringSkillData;
        if (d == null) {
            synchronized (SkillFactory.class) {
                d = stringSkillData;
                if (d == null) {
                    d = stringDatasource.getData("Skill.img");
                    stringSkillData = d;
                }
            }
        }
        return d;
    }

    /** 原版（非本地化）String.wz/Skill.img 缓存，仅用于 V 技能名/描述回退。 */
    private static Data stringSkillDataBase() {
        Data d = stringSkillDataBase;
        if (d == null) {
            synchronized (SkillFactory.class) {
                d = stringSkillDataBase;
                if (d == null) {
                    d = new org.gms.provider.wz.XMLWZFile(WZFiles.STRING.getBaseFile()).getData("Skill.img");
                    stringSkillDataBase = d;
                }
            }
        }
        return d;
    }

    public static Skill getSkill(int id) {
        return skills.get(id);
    }

    /** 只读视图：技改方案初始化 / 管理端枚举用。 */
    public static Map<Integer, Skill> getSkills() {
        return java.util.Collections.unmodifiableMap(skills);
    }

    public static void loadAllSkills() {
        final Map<Integer, Skill> loadedSkills = new HashMap<>();
        final DataDirectoryEntry root = datasource.getRoot();
        for (DataFileEntry topDir : root.getFiles()) { // Loop thru jobs
            // 2026-11-30 V技能加载修复：5/6转技能 img 名为 40000.img..40005.img（9 字符），
            // 原 <=8 过滤把它们全部跳过 → getSkill(400011004 等) 返回 null → 快速转职"V技能数据暂未配置"。
            // 放宽到 <=9 恰好只多加载这 6 个 V 技能分卷；长度 >9 的 MobSkill/ItemSkill/MCSkill/BFSkill/MCGuardian
            // 仍被排除（非职业技能，不可混入 skills map）。证据：wz/Skill.wz 顶层名长度分布实测。
            if (topDir.getName().length() <= 9) {
                for (Data data : datasource.getData(topDir.getName())) { // Loop thru each jobs
                    // 2026-12-01：公会技能 9100.img 结构与职业 img 不同——技能节点直接挂在 img 根下
                    // （<imgdir name="91000008">…），没有 "skill" 中间层。特判直接遍历。
                    if (topDir.getName().startsWith("9100")) {
                        for (Data data2 : data) {
                            if (data2 != null && data2.getName().startsWith("9100")) {
                                try {
                                    int skillId = Integer.parseInt(data2.getName());
                                    loadedSkills.put(skillId, loadFromData(skillId, data2));
                                } catch (NumberFormatException ignore) { /* info 等非技能节点 */ }
                            }
                        }
                    } else if (data.getName().equals("skill")) {
                        for (Data data2 : data) { // Loop thru each jobs
                            if (data2 != null) {
                                int skillId = Integer.parseInt(data2.getName());
                                loadedSkills.put(skillId, loadFromData(skillId, data2));
                            }
                        }
                    }
                }
            }
        }

        NightWalkerTraining.register(loadedSkills);
        VSkillPrerequisites.register(loadedSkills);
        AranTraining.register(loadedSkills);
        skills = loadedSkills;
    }

    private static Skill loadFromData(int id, Data data) {
        Skill ret = new Skill(id);
        ret.setNotCooltimeReset(DataTool.getIntConvert("notCooltimeReset", data, 0) != 0);
        boolean isBuff = false;
        int skillType = DataTool.getInt("skillType", data, -1);
        String elem = DataTool.getString("elemAttr", data, null);
        if (elem != null) {
            ret.setElement(Element.getFromChar(elem.charAt(0)));
        } else {
            ret.setElement(Element.NEUTRAL);
        }
        Data effect = data.getChildByPath("effect");
        if (skillType != -1) {
            if (skillType == 2) {
                isBuff = true;
            }
        } else {
            Data action_ = data.getChildByPath("action");
            boolean action = false;
            if (action_ == null) {
                if (data.getChildByPath("prepare/action") != null) {
                    action = true;
                } else {
                    switch (id) {
                        case Gunslinger.INVISIBLE_SHOT:
                        case Corsair.HYPNOTIZE:
                            action = true;
                            break;
                    }
                }
            } else {
                action = true;
            }
            ret.setAction(action);
            Data hit = data.getChildByPath("hit");
            Data ball = data.getChildByPath("ball");
            isBuff = effect != null && hit == null && ball == null;
            isBuff |= action_ != null && DataTool.getString("0", action_, "").equals("alert2");
            switch (id) {
                case Hero.RUSH:
                case Paladin.RUSH:
                case DarkKnight.RUSH:
                case DragonKnight.SACRIFICE:
                case FPMage.EXPLOSION:
                case FPMage.POISON_MIST:
                case Cleric.HEAL:
                case Ranger.MORTAL_BLOW:
                case Sniper.MORTAL_BLOW:
                case Assassin.DRAIN:
                case Hermit.SHADOW_WEB:
                case Bandit.STEAL:
                case Shadower.SMOKE_SCREEN:
                case SuperGM.HEAL_PLUS_DISPEL:
                case Hero.MONSTER_MAGNET:
                case Paladin.MONSTER_MAGNET:
                case DarkKnight.MONSTER_MAGNET:
                case Evan.ICE_BREATH:
                case Evan.FIRE_BREATH:
                case Gunslinger.RECOIL_SHOT:
                case Marauder.ENERGY_DRAIN:
                case BlazeWizard.FLAME_GEAR:
                case NightWalker.SHADOW_WEB:
                case NightWalker.POISON_BOMB:
                case NightWalker.VAMPIRE:
                case ChiefBandit.CHAKRA:
                case Aran.COMBAT_STEP:
                case Evan.RECOVERY_AURA:
                    isBuff = false;
                    break;
                case Beginner.RECOVERY:
                case Beginner.NIMBLE_FEET:
                case Beginner.MONSTER_RIDER:
                case Beginner.ECHO_OF_HERO:
                case Beginner.MAP_CHAIR:
                case Warrior.IRON_BODY:
                case Fighter.AXE_BOOSTER:
                case Fighter.POWER_GUARD:
                case Fighter.RAGE:
                case Fighter.SWORD_BOOSTER:
                case Crusader.ARMOR_CRASH:
                case Crusader.COMBO:
                case Hero.ENRAGE:
                case Hero.HEROS_WILL:
                case Hero.MAPLE_WARRIOR:
                case Hero.STANCE:
                case Page.BW_BOOSTER:
                case Page.POWER_GUARD:
                case Page.SWORD_BOOSTER:
                case Page.THREATEN:
                case WhiteKnight.BW_FIRE_CHARGE:
                case WhiteKnight.BW_ICE_CHARGE:
                case WhiteKnight.BW_LIT_CHARGE:
                case WhiteKnight.MAGIC_CRASH:
                case WhiteKnight.SWORD_FIRE_CHARGE:
                case WhiteKnight.SWORD_ICE_CHARGE:
                case WhiteKnight.SWORD_LIT_CHARGE:
                case Paladin.BW_HOLY_CHARGE:
                case Paladin.HEROS_WILL:
                case Paladin.MAPLE_WARRIOR:
                case Paladin.STANCE:
                case Paladin.SWORD_HOLY_CHARGE:
                case Spearman.HYPER_BODY:
                case Spearman.IRON_WILL:
                case Spearman.POLEARM_BOOSTER:
                case Spearman.SPEAR_BOOSTER:
                case DragonKnight.DRAGON_BLOOD:
                case DragonKnight.POWER_CRASH:
                case DarkKnight.AURA_OF_BEHOLDER:
                case DarkKnight.BEHOLDER:
                case DarkKnight.HEROS_WILL:
                case Corsair.HEROS_WILL:
                case DarkKnight.HEX_OF_BEHOLDER:
                case DarkKnight.MAPLE_WARRIOR:
                case DarkKnight.STANCE:
                case Magician.MAGIC_GUARD:
                case Magician.MAGIC_ARMOR:
                case FPWizard.MEDITATION:
                case FPWizard.SLOW:
                case FPMage.SEAL:
                case FPMage.SPELL_BOOSTER:
                case FPArchMage.HEROS_WILL:
                case FPArchMage.INFINITY:
                case FPArchMage.MANA_REFLECTION:
                case FPArchMage.MAPLE_WARRIOR:
                case ILWizard.MEDITATION:
                case ILMage.SEAL:
                case ILWizard.SLOW:
                case ILMage.SPELL_BOOSTER:
                case ILArchMage.HEROS_WILL:
                case ILArchMage.INFINITY:
                case ILArchMage.MANA_REFLECTION:
                case ILArchMage.MAPLE_WARRIOR:
                case Cleric.INVINCIBLE:
                case Cleric.BLESS:
                case Priest.DISPEL:
                case Priest.DOOM:
                case Priest.HOLY_SYMBOL:
                case Priest.MYSTIC_DOOR:
                case Bishop.HEROS_WILL:
                case Bishop.HOLY_SHIELD:
                case Bishop.INFINITY:
                case Bishop.MANA_REFLECTION:
                case Bishop.MAPLE_WARRIOR:
                case Archer.FOCUS:
                case Hunter.BOW_BOOSTER:
                case Hunter.SOUL_ARROW:
                case Ranger.PUPPET:
                case Bowmaster.CONCENTRATE:
                case Bowmaster.HEROS_WILL:
                case Bowmaster.MAPLE_WARRIOR:
                case Bowmaster.SHARP_EYES:
                case Crossbowman.CROSSBOW_BOOSTER:
                case Crossbowman.SOUL_ARROW:
                case Sniper.PUPPET:
                case Marksman.BLIND:
                case Marksman.HEROS_WILL:
                case Marksman.MAPLE_WARRIOR:
                case Marksman.SHARP_EYES:
                case Rogue.DARK_SIGHT:
                case Assassin.CLAW_BOOSTER:
                case Assassin.HASTE:
                case Hermit.MESO_UP:
                case Hermit.SHADOW_PARTNER:
                case NightLord.HEROS_WILL:
                case NightLord.MAPLE_WARRIOR:
                case NightLord.NINJA_AMBUSH:
                case NightLord.SHADOW_STARS:
                case Bandit.DAGGER_BOOSTER:
                case Bandit.HASTE:
                case ChiefBandit.MESO_GUARD:
                case ChiefBandit.PICKPOCKET:
                case Shadower.HEROS_WILL:
                case Shadower.MAPLE_WARRIOR:
                case Shadower.NINJA_AMBUSH:
                case Pirate.DASH:
                case Marauder.TRANSFORMATION:
                case Buccaneer.SUPER_TRANSFORMATION:
                case Corsair.BATTLE_SHIP:
                case GM.HIDE:
                case SuperGM.HASTE:
                case SuperGM.HOLY_SYMBOL:
                case SuperGM.BLESS:
                case SuperGM.HIDE:
                case SuperGM.HYPER_BODY:
                case Noblesse.BLESSING_OF_THE_FAIRY:
                case Noblesse.ECHO_OF_HERO:
                case Noblesse.MONSTER_RIDER:
                case Noblesse.NIMBLE_FEET:
                case Noblesse.RECOVERY:
                case Noblesse.MAP_CHAIR:
                case DawnWarrior.COMBO:
                case DawnWarrior.FINAL_ATTACK:
                case DawnWarrior.IRON_BODY:
                case DawnWarrior.RAGE:
                case DawnWarrior.SOUL:
                case DawnWarrior.SOUL_CHARGE:
                case DawnWarrior.SWORD_BOOSTER:
                case BlazeWizard.ELEMENTAL_RESET:
                case BlazeWizard.FLAME:
                case BlazeWizard.IFRIT:
                case BlazeWizard.MAGIC_ARMOR:
                case BlazeWizard.MAGIC_GUARD:
                case BlazeWizard.MEDITATION:
                case BlazeWizard.SEAL:
                case BlazeWizard.SLOW:
                case BlazeWizard.SPELL_BOOSTER:
                case WindArcher.BOW_BOOSTER:
                case WindArcher.EAGLE_EYE:
                case WindArcher.FINAL_ATTACK:
                case WindArcher.FOCUS:
                case WindArcher.PUPPET:
                case WindArcher.SOUL_ARROW:
                case WindArcher.STORM:
                case WindArcher.WIND_WALK:
                case NightWalker.CLAW_BOOSTER:
                case NightWalker.DARKNESS:
                case NightWalker.DARK_SIGHT:
                case NightWalker.HASTE:
                case NightWalker.SHADOW_PARTNER:
                case ThunderBreaker.DASH:
                case ThunderBreaker.ENERGY_CHARGE:
                case ThunderBreaker.ENERGY_DRAIN:
                case ThunderBreaker.KNUCKLER_BOOSTER:
                case ThunderBreaker.LIGHTNING:
                case ThunderBreaker.SPARK:
                case ThunderBreaker.LIGHTNING_CHARGE:
                case ThunderBreaker.SPEED_INFUSION:
                case ThunderBreaker.TRANSFORMATION:
                case Legend.BLESSING_OF_THE_FAIRY:
                case Legend.AGILE_BODY:
                case Legend.ECHO_OF_HERO:
                case Legend.RECOVERY:
                case Legend.MONSTER_RIDER:
                case Legend.MAP_CHAIR:
                case Aran.MAPLE_WARRIOR:
                case Aran.HEROS_WILL:
                case Aran.POLEARM_BOOSTER:
                case Aran.COMBO_DRAIN:
                case Aran.SNOW_CHARGE:
                case Aran.BODY_PRESSURE:
                case Aran.SMART_KNOCKBACK:
                case Aran.COMBO_BARRIER:
                case Aran.COMBO_ABILITY:
                case Evan.BLESSING_OF_THE_FAIRY:
                case Evan.RECOVERY:
                case Evan.NIMBLE_FEET:
                case Evan.HEROS_WILL:
                case Evan.ECHO_OF_HERO:
                case Evan.MAGIC_BOOSTER:
                case Evan.MAGIC_GUARD:
                case Evan.ELEMENTAL_RESET:
                case Evan.MAPLE_WARRIOR:
                case Evan.MAGIC_RESISTANCE:
                case Evan.MAGIC_SHIELD:
                case Evan.SLOW:
                    isBuff = true;
                    break;
            }
        }

        // Modern GMS skill imgs may ship common/maxLevel formulas without an expanded
        // level/ subtree. Null here used to NPE and abort the whole wz load task.
        Data levelRoot = data.getChildByPath("level");
        // 282 火炮手、古迹猎人和双弩精灵以 common 为准；无有效 common 时仍兼容旧版的逐级模板。
        boolean modernBook = CannoneerSkillUse.handles(id) || Job.isPathfinder(id / 10000)
                || Job.isMercedes(id / 10000) || levelRoot == null && NightWalkerTraining.governs(id);
        boolean formulaBook = modernBook && DataTool.getInt("common/maxLevel", data, 0) > 0;
        if (levelRoot != null && !formulaBook) {
            for (Data level : levelRoot) {
                ret.addLevelEffect(StatEffect.loadSkillEffectFromData(level, id, isBuff));
            }
        } else if (modernBook || Skill.isVSkill(id) || id / 10000 == 9100 || id / 10000 == 8000 || id / 10000 == 8001) {
            // 2026-12-01：公会技能(9100段)同样无 level/ 子树，按 common/maxLevel 公式逐等级
            // 生成 effects，对齐 197 MapleStatEffectFactory.parseEval + MapleGuild.purchaseSkill
            // (server197 MapleGuild.java:1247)。9100.img.xml 已从 197 导入 wz/Skill.wz。
            // 2026-11-30 V技能(4xxxxxxx) + 2026-12-01 6转 HEXA：无 level/ 子树，
            // 按 common/maxLevel 公式逐等级生成 effects，对齐 197 MapleStatEffectFactory.parseEval
            // (server197/src/server/MapleStatEffectFactory.java:33-48) + CaltechEval，让 getMaxLevel/changeSkillLevel 生效。
            // [VSkill-6th] 统一走 Skill.isVSkill(id)（40000-40005 段 + HexaMatrixConstants 全量6转ID），
            // 旧技能因 levelRoot!=null 走原分支，零回归。
            Data common = data.getChildByPath("common");
            if (common != null) {
                int maxLevel = DataTool.getInt("maxLevel", common, 0);
                if (maxLevel > 0) {
                    for (int lv = 1; lv <= maxLevel; ++lv) {
                        ret.addLevelEffect(StatEffect.loadVSkillEffectFromCommon(common, id, lv, isBuff));
                    }
                    log.info("[VSkill] 技能 {} 走 common 公式加载 effects，maxLevel={}，6转={}",
                            id, maxLevel, HexaMatrixConstants.isSixthJobSkill(id));
                } else {
                    // [VSkill-6th] 空壳/无数值源 6转 img：保留 Skill 对象但 effects 为空，
                    // changeSkillLevel 不会 NPE；缺口见 evidence/vskill_6th/6th_xml_gap_report.txt。
                    log.warn("[VSkill-6th] 技能 {} 的 common 无有效 maxLevel（空壳/数值源缺失），effects 为空", id);
                }
            } else {
                log.warn("[VSkill] 技能 {} 无 common 节点且无 level 子树，effects 为空", id);
            }
        }
        ret.setAnimationTime(0);
        if (effect != null) {
            for (Data effectEntry : effect) {
                ret.incAnimationTime(DataTool.getIntConvert("delay", effectEntry, 0));
            }
        }
        return ret;
    }

    public static String getSkillName(int skillid) {
        if (AranTraining.governs(skillid)) return AranTraining.name(skillid);
        String passive = NightWalkerTraining.name(skillid);
        if (passive != null) return passive;
        if (skillid == Character.DAMAGE_RANK_DOT_SKILL_ID) {
            return "DoT Damage";
        }

        Data data = stringSkillData();
        if (data == null) {
            return null;
        }
        StringBuilder skill = new StringBuilder();
        skill.append(skillid);
        if (skill.length() == 4) {
            skill.delete(0, 4);
            skill.append("000").append(skillid);
        }
        String name = findSkillName(data, skill.toString());
        if (name == null) {
            // 中文版裁剪可能缺 V 技能名 → 回退原版 String.wz
            name = findSkillName(stringSkillDataBase(), skill.toString());
        }
        return name;
    }

    // 迁入的 05011000 等补零编号与服务端 int 技能号表示同一技能，优先保留已有短键。
    private static Data skillTextNode(Data data, String key) {
        if (data == null) return null;
        Data node = data.getChildByPath(key);
        if (node == null && key.length() == 7) {
            int id = Integer.parseInt(key);
            if (CannoneerSkillUse.handles(id) || Job.isPathfinder(id / 10000)) {
                node = data.getChildByPath("0" + key);
            }
        }
        return node;
    }

    /** 在给定 Skill.img Data 下查 skillId 节点的 name 子节点值；查不到返回 null。 */
    private static String findSkillName(Data data, String key) {
        Data node = skillTextNode(data, key);
        if (node == null) return null;
        for (Data skilldata : node.getChildren()) {
            if ("name".equals(skilldata.getName())) {
                return DataTool.getString(skilldata, null);
            }
        }
        return null;
    }

    /** 技能描述（String.wz Skill.img/{id}/desc），技改管理 UI 详情展示用；无则返回空串。 */
    public static String getSkillDesc(int skillid) {
        if (AranTraining.governs(skillid)) return AranTraining.description(skillid);
        String passive = NightWalkerTraining.description(skillid);
        if (passive != null) return passive;
        try {
            Data data = stringSkillData();
            if (data == null) {
                return "";
            }
            String key = String.valueOf(skillid);
            if (key.length() < 7) {
                key = String.format("%07d", skillid);
            }
            Data node = skillTextNode(data, key);
            if (node == null) {
                // 中文版裁剪可能缺 V 技能节点 → 回退原版 String.wz
                node = skillTextNode(stringSkillDataBase(), key);
            }
            if (node == null) {
                return "";
            }
            String desc = DataTool.getString("desc", node, "");
            return desc == null ? "" : desc;
        } catch (Exception e) {
            return "";
        }
    }
}
