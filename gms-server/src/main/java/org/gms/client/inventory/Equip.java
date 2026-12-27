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
package org.gms.client.inventory;

import com.alibaba.fastjson2.JSONObject;
import lombok.Getter;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.config.GameConfig;
import org.gms.constants.game.ExpTable;
import org.gms.constants.inventory.ItemConstants;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.gms.util.Randomizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.server.ItemInformationProvider;
import org.gms.util.Pair;

import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

public class Equip extends Item {
    private static final Logger log = LoggerFactory.getLogger(Equip.class);

    public enum ScrollResult {

        FAIL(0), SUCCESS(1), CURSE(2);
        private int value = -1;

        ScrollResult(int value) {
            this.value = value;
        }

        public int getValue() {
            return value;
        }
    }

    public enum StatUpgrade {

        incDEX(0), incSTR(1), incINT(2), incLUK(3),
        incMHP(4), incMMP(5), incPAD(6), incMAD(7),
        incPDD(8), incMDD(9), incEVA(10), incACC(11),
        incSpeed(12), incJump(13), incVicious(14), incSlot(15);
        private int value = -1;

        StatUpgrade(int value) {
            this.value = value;
        }
    }

    private byte upgradeSlots;
    @Getter
    private byte level, itemLevel;
    private short flag;
    private short str, dex, _int, luk, hp, mp, watk, matk, wdef, mdef, acc, avoid, hands, speed, jump, vicious;
    // 095 潜能/魔方：3 条主潜能 + 3 条 bonus 潜能（值为 PotentialOption / 197 option id，0 = 空）。
    // 2026-11-25：第 6 槽 bonusPotential3 对齐 197 Equip.java:56-61 的 6 槽模型（D2 三端同步）。
    private short potential1, potential2, potential3, bonusPotential1, bonusPotential2, bonusPotential3;
    // 2026-11-25 197 同步：潜能品级从「p1 id 分段」改为独立 state 字段。
    // 197 Equip.java:877 getState(): state/addState 两 byte；值域 1..4（普通）/17..20（附加），0=无。
    // state 独立下发后，客户端 potential_rank_of 不再靠 option id 数值推品级。
    private byte potState, addState;
    // ⑦ 095 强化三件套（Round 15）：火花(AdditionalOption) / 宝珠(Soul) / 星之力(StarForce)。
    // 值语义与潜能一致：spark/soul 是词条 id（0 = 无），starForce 是星数 0..25。
    // 与客户端 ItemParser.add_equip 尾部 5 字节严格对齐：short + short + byte。
    @Getter
    private short spark, soul;
    // 2026-12-23 高版本强化重构第三批：灵魂武器 3 列（V1.11.84__soul_weapon_columns.sql）：
    // soulEnchanter=灵魂卷轴解锁标记(0=未解锁，>0=所用卷ID)；soulOption=灵魂宝珠词条ID(1..N)；
    // soulSkill=由宝珠决定的灵魂技能ID(0=无)。默认 0 零回归。
    @Getter
    private int soulEnchanter, soulOption, soulSkill;
    // 2026-11-25 197 TMS280 火花移植：20 维属性容器（与 spark 词条 id 并存，不删除 spark 以保兼容）。
    // 默认 new NirvanaFlame()：未 roll 过时为零值容器，避免 null 判断扩散。
    @Getter
    private NirvanaFlame nirvanaFlame = new NirvanaFlame();
    @Getter
    private byte starForce;
    // 2026-12-21 高版本强化重构第一批：星之力连续降星计数 / 破坏痕迹 + 主/附加潜能词条等级档位。
    // 与 V1.11.83__enhance_starforce_potential_meta.sql 四列一一对应，默认 0 零回归。
    @Getter
    private byte sfBonusStreak, sfTrace, potOptionLevel, addOptionLevel;
    // 197 TMS280 武器级突破上限（方案 C 混合，2026-11-25）：对齐 197 Equip.java:68-71。
    // limitBreak = 突破上限卷累计值；addLimitPoint = 极限突破石一次性加成；addLimitNum = 0/1 防重复标记。
    // 三者都是数值加数（非 flag），经 Character.computeEffectiveDamageCap 汇总后由 0x3730 下发。
    @Getter
    private long limitBreak;
    @Getter
    private long addLimitPoint;
    @Getter
    private int addLimitNum;
    // 2026-12-02 神秘/奥术符文【装备实例级】状态（197 Equip.java:87-92 + PLAN-FULL-FORCE §5.4）：
    // arc* = Arcane Force 符文（1712000-06，满级20）；aut* = Authentic/Grand 符文（1713xxx/1714xxx，满级11）。
    // 默认 0（Java 基本类型），老存档/普通装备读出即 0 ⇒ 零回归：不触发任何符文加成与重算。
    // 字段为装备实例级而非角色级，与 197 getArcLevel/getArcExp/getAutLevel/getAutExp 对齐。
    @Getter
    private int arcLevel, arcExp, autLevel, autExp;
    // 符文力值派生属性（197 Equip.arc/aut，:87/:90）：由 recalcArcStat/recalcAutStat 按 level 算出，
    // 属内存派生值、不入库（level 才是权威存档字段，读档后按需 recalc 重建即可）。默认 0 零回归。
    @Getter
    private short arc, aut;
    // 融合外观（anvil）：视觉替换用的皮肤 itemId（0=无）。属性/真 itemId 不变。
    @Getter
    private int anvilItemId;
    // 仅跟随本件机器人保存。每次在线写入还需验证当前装备槽、实例及旧值。
    @Getter
    private volatile int androidAppearance;

    void restoreAndroidAppearance(int packed) {
        androidAppearance = AndroidChoices.valid(getItemId(), packed) ? packed : 0;
    }

    private float itemExp;
    private int ringid = -1;
    private boolean wear = false;
    private boolean isUpgradeable, isElemental = false;    // timeless or reverse, or any equip that could levelup on GMS for all effects
    private static ItemInformationProvider ii = ItemInformationProvider.getInstance();

    public Equip(int id, short position) {
        this(id, position, 0);
    }

    public Equip(int id, short position, int slots) {
        super(id, position, (short) 1);
        this.upgradeSlots = (byte) slots;
        this.itemExp = 0;
        this.itemLevel = 1;

        this.isElemental = (ii.getEquipLevel(id, false) > 1);
    }

    @Override
    public Item copy() {
        Equip ret = new Equip(getItemId(), getPosition(), getUpgradeSlots());
        ret.str = str;
        ret.dex = dex;
        ret._int = _int;
        ret.luk = luk;
        ret.hp = hp;
        ret.mp = mp;
        ret.matk = matk;
        ret.mdef = mdef;
        ret.watk = watk;
        ret.wdef = wdef;
        ret.acc = acc;
        ret.avoid = avoid;
        ret.hands = hands;
        ret.speed = speed;
        ret.jump = jump;
        ret.flag = flag;
        ret.vicious = vicious;
        ret.ringid = ringid;
        ret.anvilItemId = anvilItemId;
        ret.upgradeSlots = upgradeSlots;
        ret.itemLevel = itemLevel;
        ret.itemExp = itemExp;
        ret.level = level;
        // 2026-11-25 修复（研究 R7）：copy() 原本漏拷潜能/强化字段，分裂/镜像路径会丢属性。
        ret.potential1 = potential1;
        ret.potential2 = potential2;
        ret.potential3 = potential3;
        ret.bonusPotential1 = bonusPotential1;
        ret.bonusPotential2 = bonusPotential2;
        ret.bonusPotential3 = bonusPotential3;
        ret.potState = potState;
        ret.addState = addState;
        ret.spark = spark;
        ret.soul = soul;
        ret.soulEnchanter = soulEnchanter;
        ret.soulOption = soulOption;
        ret.soulSkill = soulSkill;
        // 197 火花容器用 copy 构造复制，避免 copy() 后与原装备共享同一容器实例。
        ret.nirvanaFlame = new NirvanaFlame(nirvanaFlame);
        ret.starForce = starForce;
        ret.sfBonusStreak = sfBonusStreak;
        ret.sfTrace = sfTrace;
        ret.potOptionLevel = potOptionLevel;
        ret.addOptionLevel = addOptionLevel;
        // 197 武器突破值：copy() 必须拷贝，避免分裂/镜像路径丢失突破属性（研究 R7 同类问题）。
        ret.limitBreak = limitBreak;
        ret.addLimitPoint = addLimitPoint;
        ret.addLimitNum = addLimitNum;
        // 2026-12-02 符文装备实例级状态：分裂/镜像路径必须拷贝，避免等级/EXP 丢失（研究 R7 同类问题）。
        ret.arcLevel = arcLevel;
        ret.arcExp = arcExp;
        ret.autLevel = autLevel;
        ret.autExp = autExp;
        ret.arc = arc;
        ret.aut = aut;
        ret.androidAppearance = androidAppearance;
        ret.itemLog = new LinkedList<>(itemLog);
        ret.setOwner(getOwner());
        ret.setQuantity(getQuantity());
        ret.setExpiration(getExpiration());
        ret.setGiftFrom(getGiftFrom());
        return ret;
    }

    // 面交展示的是报价时的装备。仍在同一格，也可能已洗潜能、升级或改造。
    boolean sameTradeStats(Equip e) {
        if (!FlameTrade.transferable(this)) return false;
        return upgradeSlots == e.upgradeSlots && level == e.level && itemLevel == e.itemLevel
                && str == e.str && dex == e.dex && _int == e._int && luk == e.luk && hp == e.hp && mp == e.mp
                && watk == e.watk && matk == e.matk && wdef == e.wdef && mdef == e.mdef && acc == e.acc
                && avoid == e.avoid && hands == e.hands && speed == e.speed && jump == e.jump && vicious == e.vicious
                && potential1 == e.potential1 && potential2 == e.potential2 && potential3 == e.potential3
                && bonusPotential1 == e.bonusPotential1 && bonusPotential2 == e.bonusPotential2
                && bonusPotential3 == e.bonusPotential3 && potState == e.potState && addState == e.addState
                && spark == e.spark && soul == e.soul && soulEnchanter == e.soulEnchanter
                && soulOption == e.soulOption && soulSkill == e.soulSkill && starForce == e.starForce
                && sfBonusStreak == e.sfBonusStreak && sfTrace == e.sfTrace
                && potOptionLevel == e.potOptionLevel && addOptionLevel == e.addOptionLevel
                && limitBreak == e.limitBreak && addLimitPoint == e.addLimitPoint && addLimitNum == e.addLimitNum
                && arcLevel == e.arcLevel && arcExp == e.arcExp && autLevel == e.autLevel && autExp == e.autExp
                && arc == e.arc && aut == e.aut && anvilItemId == e.anvilItemId
                && androidAppearance == e.androidAppearance
                && itemExp == e.itemExp && ringid == e.ringid && nirvanaFlame.sameStats(e.nirvanaFlame);
    }

    @Override
    public short getFlag() {
        return flag;
    }

    @Override
    public byte getItemType() {
        return 1;
    }

    public byte getUpgradeSlots() {
        return upgradeSlots;
    }

    public short getStr() {
        return str;
    }

    public short getDex() {
        return dex;
    }

    public short getInt() {
        return _int;
    }

    public short getLuk() {
        return luk;
    }

    public short getHp() {
        return hp;
    }

    public short getMp() {
        return mp;
    }

    public short getWatk() {
        return watk;
    }

    public short getMatk() {
        return matk;
    }

    public short getWdef() {
        return wdef;
    }

    public short getMdef() {
        return mdef;
    }

    public short getAcc() {
        return acc;
    }

    public short getAvoid() {
        return avoid;
    }

    public short getHands() {
        return hands;
    }

    public short getSpeed() {
        return speed;
    }

    public short getJump() {
        return jump;
    }

    public short getVicious() {
        return vicious;
    }

    @Override
    public void setFlag(short flag) {
        this.flag = flag;
    }

    /**
     * 装备继承单参便捷重载（任务契约签名 {@code public void inherit(Equip src)}）。
     * 2026-11-26：内部以当前 this 的副本作为继承前快照，再调双参版本，
     * 保证差值累加公式 {@code this.X += src.X - decBefore.X} 与 197 一致。
     *
     * @param src 属性来源装备（197 调用中的 decEquip）
     */
    public void inherit(Equip src) {
        inherit(src, (Equip) copy());
    }

    /**
     * 装备继承（传承卷轴；2026-11-26，方案A，严格照搬 197 TMS280）。
     *
     * <p><b>权威依据</b>：197 Equip.java:332-380 {@code inherit(srcEquip, decEquip)} +
     * ItemScrollHandler.java:546-550 mode==2 入口 + :579-597 inheritEquip。
     * 197 调用方式为 {@code srcEquip.inherit(decEquip, srcEquip)}：
     * 本方法在「幸存目标装备」(src 槽) 上调用，{@code src} 传「属性来源装备」(dec 槽)，
     * {@code decBefore} 传幸存目标装备继承前的字段快照。
     *
     * <p><b>属性累加语义</b>：基础属性一律 {@code this.X += src.X - decBefore.X}，
     * 保证只把「来源相对目标原有值的增量」搬到目标，而非直接覆盖。
     * 其余字段按 197 顺序直接覆盖为 src 的值。
     *
     * <p><b>s9 缺失字段映射/跳过清单（照 197 :348-384 逐项核对）</b>：
     * <ul>
     *   <li>upgradeSlots/level/itemEXP/durability/vicious/addvicious/platinumHammer/
     *       enhance/charmExp/pvpDamage/incSkill → s9 对应 upgradeSlots/level/itemExp/
     *       (durability 无)/vicious/(addvicious、platinumHammer、charmExp、pvpDamage、
     *       incSkill 无)/starForce(enhance=星数)；有则覆盖，无则跳过。</li>
     *   <li>limitBreak/addLimitInfo/addLimitPoint/addLimitNum → s9 有
     *       limitBreak/addLimitPoint/addLimitNum，无 addLimitInfo（跳过）。</li>
     *   <li>enhanctBuff/reqLevel/yggdrasilWisdom/finalStrike/bossDamage/ignorePDR/
     *       totalDamage/allStat/karmaCount/fire → s9 无对应字段；这些增强维度统一由
     *       nirvanaFlame（20 维短值容器）承载，随容器整包复制。</li>
     *   <li>nirvanaFlame = new NirvanaFlame(src.nirvanaFlame)：197 :373 逐字段 copy 构造，
     *       避免与来源装备共享同一容器实例。</li>
     *   <li>soulname/soulenchanter/soulpotential/soulSkill → s9 仅单个 short soul，
     *       直接拷 src.soul。</li>
     *   <li>sealed/socket → s9 无（跳过）。</li>
     *   <li>copyPotential：6 槽潜能 + potState/addState，逐字段覆盖（197 :392-401）。</li>
     * </ul>
     *
     * @param src       属性来源装备（dec 槽，继承成功后从背包删除）
     * @param decBefore 目标装备继承前的字段快照（即调用前的 this，197 中记作 srcEquip）
     */
    public void inherit(Equip src, Equip decBefore) {
        if (src == null || decBefore == null) {
            return;
        }
        // ---- 197 Equip.java:333-347：基础属性按差值累加（增量继承） ----
        this.str += (short) (src.str - decBefore.str);
        this.dex += (short) (src.dex - decBefore.dex);
        this._int += (short) (src._int - decBefore._int);
        this.luk += (short) (src.luk - decBefore.luk);
        this.hp += (short) (src.hp - decBefore.hp);
        this.mp += (short) (src.mp - decBefore.mp);
        this.matk += (short) (src.matk - decBefore.matk);
        this.mdef += (short) (src.mdef - decBefore.mdef);
        this.watk += (short) (src.watk - decBefore.watk);
        this.wdef += (short) (src.wdef - decBefore.wdef);
        this.acc += (short) (src.acc - decBefore.acc);
        this.avoid += (short) (src.avoid - decBefore.avoid);
        this.hands += (short) (src.hands - decBefore.hands);
        this.speed += (short) (src.speed - decBefore.speed);
        this.jump += (short) (src.jump - decBefore.jump);

        // ---- 197 Equip.java:348-358：强化进度字段直接覆盖 ----
        this.upgradeSlots = src.upgradeSlots;
        this.level = src.level;
        this.itemExp = src.itemExp;                 // 197 itemEXP
        this.vicious = src.vicious;                 // 197 vicioushammer
        this.starForce = src.starForce;             // 197 enhance（星数）
        // 197 durability/addvicioushammer/platinumHammer/charmExp/pvpDamage/incSkill：s9 无对应字段，跳过。

        // ---- 197 Equip.java:359-362：武器突破值（s9 无 addLimitInfo） ----
        this.limitBreak = src.limitBreak;
        this.addLimitPoint = src.addLimitPoint;
        this.addLimitNum = src.addLimitNum;

        // ---- 197 Equip.java:363-372：增强维度 → s9 由 nirvanaFlame 承载 ----
        this.nirvanaFlame = new NirvanaFlame(src.nirvanaFlame); // 197 :373，copy 构造，不共享引用

        // ---- 197 Equip.java:374-376：soul 族（含第三批灵魂武器 3 列） ----
        this.soul = src.soul;
        this.soulEnchanter = src.soulEnchanter;
        this.soulOption = src.soulOption;
        this.soulSkill = src.soulSkill;
        // 197 :377-381 sealedLevel/sealedExp/socket1..3：s9 无对应字段，跳过。
        // 197 :382 equipAddFlag：s9 无对应字段，跳过。

        // ---- 197 Equip.java:384 → copyPotential(197 :392-401)：6 槽潜能 + 品级 ----
        copyPotential(src);
    }

    /** 197 Equip.java:392-401 copyPotential：6 槽潜能 + state/addState 逐字段覆盖。 */
    private void copyPotential(Equip src) {
        this.potential1 = src.potential1;
        this.potential2 = src.potential2;
        this.potential3 = src.potential3;
        this.bonusPotential1 = src.bonusPotential1;
        this.bonusPotential2 = src.bonusPotential2;
        this.bonusPotential3 = src.bonusPotential3;
        this.potState = src.potState;
        this.addState = src.addState;
        this.potOptionLevel = src.potOptionLevel;
        this.addOptionLevel = src.addOptionLevel;
    }

    public void setStr(short str) {
        this.str = str;
    }

    public void setDex(short dex) {
        this.dex = dex;
    }

    public void setInt(short _int) {
        this._int = _int;
    }

    public void setLuk(short luk) {
        this.luk = luk;
    }

    public void setHp(short hp) {
        this.hp = hp;
    }

    public void setMp(short mp) {
        this.mp = mp;
    }

    public void setWatk(short watk) {
        this.watk = watk;
    }

    public void setMatk(short matk) {
        this.matk = matk;
    }

    public void setWdef(short wdef) {
        this.wdef = wdef;
    }

    public void setMdef(short mdef) {
        this.mdef = mdef;
    }

    public void setAcc(short acc) {
        this.acc = acc;
    }

    public void setAvoid(short avoid) {
        this.avoid = avoid;
    }

    public void setHands(short hands) {
        this.hands = hands;
    }

    public void setSpeed(short speed) {
        this.speed = speed;
    }

    public void setJump(short jump) {
        this.jump = jump;
    }

    public void setVicious(short vicious) {
        this.vicious = vicious;
    }

    public void setUpgradeSlots(byte upgradeSlots) {
        this.upgradeSlots = upgradeSlots;
    }

    public byte getLevel() {
        return level;
    }

    public void setLevel(byte level) {
        this.level = level;
    }

    private static int getStatModifier(boolean isAttribute) {
        // each set of stat points grants a chance for a bonus stat point upgrade at equip level up.

        if (GameConfig.getServerBoolean("use_equipment_level_up_power")) {
            if (isAttribute) {
                return 2;
            } else {
                return 4;
            }
        } else {
            if (isAttribute) {
                return 4;
            } else {
                return 16;
            }
        }
    }

    private static int randomizeStatUpgrade(int top) {
        int limit = Math.min(top, GameConfig.getServerInt("max_equipment_level_up_stat_up"));

        int poolCount = (limit * (limit + 1) / 2) + limit;
        int rnd = Randomizer.rand(0, poolCount);

        int stat = 0;
        if (rnd >= limit) {
            rnd -= limit;
            stat = 1 + (int) Math.floor((-1 + Math.sqrt((8 * rnd) + 1)) / 2);    // optimized randomizeStatUpgrade author: David A.
        }

        return stat;
    }

    private static boolean isPhysicalWeapon(int itemid) {
        Equip eqp = (Equip) ii.getEquipById(itemid);
        return eqp.getWatk() >= eqp.getMatk();
    }

    private boolean isNotWeaponAffinity(StatUpgrade name) {
        // Vcoc's idea - WATK/MATK expected gains lessens outside of weapon affinity (physical/magic)

        if (ItemConstants.isWeapon(this.getItemId())) {
            if (name.equals(StatUpgrade.incPAD)) {
                return !isPhysicalWeapon(this.getItemId());
            } else if (name.equals(StatUpgrade.incMAD)) {
                return isPhysicalWeapon(this.getItemId());
            }
        }

        return false;
    }

    private void getUnitStatUpgrade(List<Pair<StatUpgrade, Integer>> stats, StatUpgrade name, int curStat, boolean isAttribute) {
        isUpgradeable = true;

        int maxUpgrade = randomizeStatUpgrade((int) (1 + (curStat / (getStatModifier(isAttribute) * (isNotWeaponAffinity(name) ? 2.7 : 1)))));
        if (maxUpgrade == 0) {
            return;
        }

        stats.add(new Pair<>(name, maxUpgrade));
    }

    /**
     * 尝试为单位插槽添加升级属性（默认10%成功率）
     * @private
     * @static
     * @param {List<Pair<StatUpgrade, Integer>>} stats - 存储升级属性的列表（需传入引用）
     * @param {StatUpgrade} name - 要尝试升级的属性类型
     * @description 调用重载方法时默认使用10%的成功概率
     */
    private static void getUnitSlotUpgrade(List<Pair<StatUpgrade, Integer>> stats, StatUpgrade name) {
        getUnitSlotUpgrade(stats, name, 0.1);  // 默认10%成功率的快捷调用
    }
    /**
     * 尝试为单位插槽添加升级属性（可配置概率）
     * @private
     * @static
     * @param {List<Pair<StatUpgrade, Integer>>} stats - 存储升级属性的列表（需传入引用）
     * @param {StatUpgrade} name - 要尝试升级的属性类型
     * @param {double} chance - 成功概率值（范围0.0\~1.0）
     * @description 通过随机数判断是否成功添加属性升级项
     */
    private static void getUnitSlotUpgrade(List<Pair<StatUpgrade, Integer>> stats, StatUpgrade name, double chance) {
        if (Math.random() <= chance) {  // 概率判定核心逻辑
            stats.add(new Pair<>(name, 1));  // 成功时添加新属性项
        }
    }
    /**
     * 判断是否需要增加砸卷次数或者减少金锤子已使用次数
     */
    private void UpgradeSlotProcessing(List<Pair<StatUpgrade, Integer>> stats,int equipLevel) {
        if (GameConfig.getServerBoolean("use_equipment_level_up_slots")) {// 处理可砸卷次数逻辑
            getUnitSlotUpgrade(stats, StatUpgrade.incSlot); // 增加升级槽
        }
        if (GameConfig.getServerBoolean("use_equipment_level_up_vicious") && vicious > 0) { // 金锤子已使用次数大于0时
            double[][] chanceList = {{0, 255, 0.1}};
            String chanceParam = GameConfig.getServerString("use_equipment_level_up_vicious_levelrange_chance");
            if(chanceParam != null) {
                try {
                    chanceList = JSONObject.parseObject(chanceParam, double[][].class);
                } catch (Throwable e) {
                    log.warn("金锤子装备等级范围概率参数解析失败，请检查是否正确");
                }
            }
            for(double[] obj : chanceList) {
                double minLevel = obj[0],maxLevel = obj[1], chance = obj[2];
                if(equipLevel >= minLevel && equipLevel <= maxLevel) {
                    getUnitSlotUpgrade(stats, StatUpgrade.incVicious,chance); // 减少金锤子
                    break;
                }
            }
        }
    }
    private void improveDefaultStats(List<Pair<StatUpgrade, Integer>> stats) {
        if (dex > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incDEX, dex, true);
        }
        if (str > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incSTR, str, true);
        }
        if (_int > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incINT, _int, true);
        }
        if (luk > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incLUK, luk, true);
        }
        if (hp > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incMHP, hp, false);
        }
        if (mp > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incMMP, mp, false);
        }
        if (watk > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incPAD, watk, false);
        }
        if (matk > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incMAD, matk, false);
        }
        if (wdef > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incPDD, wdef, false);
        }
        if (mdef > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incMDD, mdef, false);
        }
        if (avoid > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incEVA, avoid, false);
        }
        if (acc > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incACC, acc, false);
        }
        if (speed > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incSpeed, speed, false);
        }
        if (jump > 0) {
            getUnitStatUpgrade(stats, StatUpgrade.incJump, jump, false);
        }
    }

    public Map<StatUpgrade, Short> getStats() {
        Map<StatUpgrade, Short> stats = new HashMap<>(5);

        if (dex > 0) {
            stats.put(StatUpgrade.incDEX, dex);
        }
        if (str > 0) {
            stats.put(StatUpgrade.incSTR, str);
        }
        if (_int > 0) {
            stats.put(StatUpgrade.incINT, _int);
        }
        if (luk > 0) {
            stats.put(StatUpgrade.incLUK, luk);
        }
        if (hp > 0) {
            stats.put(StatUpgrade.incMHP, hp);
        }
        if (mp > 0) {
            stats.put(StatUpgrade.incMMP, mp);
        }
        if (watk > 0) {
            stats.put(StatUpgrade.incPAD, watk);
        }
        if (matk > 0) {
            stats.put(StatUpgrade.incMAD, matk);
        }
        if (wdef > 0) {
            stats.put(StatUpgrade.incPDD, wdef);
        }
        if (mdef > 0) {
            stats.put(StatUpgrade.incMDD, mdef);
        }
        if (avoid > 0) {
            stats.put(StatUpgrade.incEVA, avoid);
        }
        if (acc > 0) {
            stats.put(StatUpgrade.incACC, acc);
        }
        if (speed > 0) {
            stats.put(StatUpgrade.incSpeed, speed);
        }
        if (jump > 0) {
            stats.put(StatUpgrade.incJump, jump);
        }

        return stats;
    }

    /**
     * 装备升级时计算增加的属性值，值>0才显示，避免显示负数或者0，避免玩家以为属性被扣除了
     * 优化提示消息，使其更易懂
     * @param stats 属性升级列表，包含属性类型和增加值
     * @return 返回一个 Pair，包含提示消息和两个布尔值（是否增加升级槽、是否减少金锤子）
     */
    public Pair<String, Pair<Boolean, Boolean>> gainStats(List<Pair<StatUpgrade, Integer>> stats) {
        boolean gotSlot = false, gotVicious = false; // 标记是否增加了升级槽或减少了金锤子
        StringBuilder lvupStr = new StringBuilder(); // 使用 StringBuilder 提高字符串拼接效率
        int maxStat = GameConfig.getServerInt("max_equipment_stat"); // 获取属性最大值

        for (Pair<StatUpgrade, Integer> stat : stats) { // 遍历属性升级列表
            StatUpgrade type = stat.getLeft(); // 属性类型
            int value = stat.getRight(); // 属性增加值

            switch (type) {
                case incVicious: // 减少金锤子
                    vicious -= value;
                    gotVicious = true;
                    break;
                case incSlot: // 增加升级槽
                    upgradeSlots += value;
                    gotSlot = true;
                    break;
                default: // 处理普通属性
                    int statUp = handleStatUpgrade(type, value, maxStat);
                    if (statUp > 0) {
                        lvupStr.append(getStatMessage(type, statUp)).append("; ");
                    }
                    break;
            }
        }

        return new Pair<>(lvupStr.toString(), new Pair<>(gotSlot, gotVicious));
    }

    /**
     * 处理普通属性的升级逻辑
     * @param type 属性类型
     * @param value 属性增加值
     * @param maxStat 属性最大值
     * @return 实际增加的属性值
     */
    private int handleStatUpgrade(StatUpgrade type, int value, int maxStat) {
        int currentStat = getCurrentStat(type); // 获取当前属性值
        int statUp = Math.min(value, maxStat - currentStat); // 计算实际增加值，不超过最大值
        if (statUp > 0) {
            setCurrentStat(type, currentStat + statUp); // 更新属性值
        }
        return statUp;
    }

    /**
     * 获取当前属性值
     * @param type 属性类型
     * @return 当前属性值
     */
    private int getCurrentStat(StatUpgrade type) {
        switch (type) {
            case incDEX: return dex;
            case incSTR: return str;
            case incINT: return _int;
            case incLUK: return luk;
            case incMHP: return hp;
            case incMMP: return mp;
            case incPAD: return watk;
            case incMAD: return matk;
            case incPDD: return wdef;
            case incMDD: return mdef;
            case incEVA: return avoid;
            case incACC: return acc;
            case incSpeed: return speed;
            case incJump: return jump;
            default: return 0;
        }
    }

    /**
     * 设置当前属性值
     * @param type 属性类型
     * @param value 新的属性值
     */
    private void setCurrentStat(StatUpgrade type, int value) {
        switch (type) {
            case incDEX: dex = (short) value; break;
            case incSTR: str = (short) value; break;
            case incINT: _int = (short) value; break;
            case incLUK: luk = (short) value; break;
            case incMHP: hp = (short) value; break;
            case incMMP: mp = (short) value; break;
            case incPAD: watk = (short) value; break;
            case incMAD: matk = (short) value; break;
            case incPDD: wdef = (short) value; break;
            case incMDD: mdef = (short) value; break;
            case incEVA: avoid = (short) value; break;
            case incACC: acc = (short) value; break;
            case incSpeed: speed = (short) value; break;
            case incJump: jump = (short) value; break;
            default: break;
        }
    }

    /**
     * 获取属性提升的提示消息
     * @param type 属性类型
     * @param value 属性增加值
     * @return 提示消息
     */
    private String getStatMessage(StatUpgrade type, int value) {
        String messageKey = "Equip.gainStats." + type.name().substring(3); // 从 incDEX 中提取 DEX
        return I18nUtil.getMessage(messageKey) + "+" + value;
    }

    /**
     * 处理装备升级的逻辑，包括属性提升、升级槽增加、金锤子减少等，并通知客户端更新装备状态
     * @param c 触发升级的客户端
     */
    private void gainLevel(Client c) {
        List<Pair<StatUpgrade, Integer>> stats = new LinkedList<>(); // 初始化属性升级列表
        int equipLevel = ii.getEquipLevelReq(getItemId()); // 获取装备要求等级

        if (isElemental) {// 如果是元素装备，从配置中获取元素属性升级列表
            List<Pair<String, Integer>> elementalStats = ii.getItemLevelupStats(getItemId(), itemLevel);
            for (Pair<String, Integer> p : elementalStats) {
                if (p.getRight() > 0) { // 只有增加值大于0时才添加到列表
                    stats.add(new Pair<>(StatUpgrade.valueOf(p.getLeft()), p.getRight()));
                }
            }
        }

        if (stats.isEmpty()) {// 如果属性列表为空，则生成默认属性升级列表
            isUpgradeable = false; // 标记装备不可升级
            improveDefaultStats(stats); // 生成默认属性升级列表
        }
        UpgradeSlotProcessing(stats,equipLevel);    // 砸卷次数和减少金锤子次数判断
        if (isUpgradeable && stats.isEmpty()) {// 如果装备仍可升级且属性列表为空，则继续生成属性升级列表
            while (stats.isEmpty()) {
                improveDefaultStats(stats);// 生成默认属性升级列表
                UpgradeSlotProcessing(stats,equipLevel);// 砸卷次数和减少金锤子次数判断
            }
        }

        itemLevel++; // 提升装备等级

        String lvupStr = I18nUtil.getMessage("Equip.gainStats.lvupStr", ii.getName(this.getItemId()), itemLevel) + "; ";  // 生成等级提升的提示消息

        Pair<String, Pair<Boolean, Boolean>> res = this.gainStats(stats);    // 调用 gainStats 计算属性提升和生成提示消息
        lvupStr += res.getLeft(); // 拼接属性提升的提示消息
        boolean gotSlot = res.getRight().getLeft(); // 是否增加了升级槽
        boolean gotVicious = res.getRight().getRight(); // 是否减少了金锤子

        if (gotVicious) {// 如果减少了金锤子，追加提示消息
            lvupStr += I18nUtil.getMessage("Equip.gainStats.Vicious","-1")  + "; ";
        }

        if (gotSlot) {// 如果增加了升级槽，追加提示消息
            lvupStr += I18nUtil.getMessage("Equip.gainStats.UPGSLOT","+1")  + "; ";
        }

        // 通知客户端更新装备状态
        c.getPlayer().equipChanged();
        c.getPlayer().showHint(I18nUtil.getMessage("Equip.gainStats.showHint", ii.getName(this.getItemId()), itemLevel), 300); // 显示等级提升的消息
        c.getPlayer().dropMessage(6, lvupStr); // 显示属性提升的消息

        // 发送装备升级的效果包
        c.sendPacket(PacketCreator.showEquipmentLevelUp());
        c.getPlayer().getMap().broadcastPacket(c.getPlayer(), PacketCreator.showForeignEffect(c.getPlayer().getId(), 15));
        c.getPlayer().forceUpdateItem(this); // 强制更新装备状态
    }

    public int getItemExp() {
        return (int) itemExp;
    }

    private static double normalizedMasteryExp(int reqLevel) {
        // Conversion factor between mob exp and equip exp gain. Through many calculations, the expected for equipment levelup
        // from level 1 to 2 is killing about 100~200 mobs of the same level range, on a 1x EXP rate scenario.

        if (reqLevel < 5) {
            return 42;
        } else if (reqLevel >= 78) {
            return Math.max((10413.648 * Math.exp(reqLevel * 0.03275)), 15);
        } else if (reqLevel >= 38) {
            return Math.max((4985.818 * Math.exp(reqLevel * 0.02007)), 15);
        } else if (reqLevel >= 18) {
            return Math.max((248.219 * Math.exp(reqLevel * 0.11093)), 15);
        } else {
            return Math.max(((1334.564 * Math.log(reqLevel)) - 1731.976), 15);
        }
    }

    /**
     * 处理装备经验值的增加逻辑（Ronan 的装备经验值获取方法）
     * @param c 客户端对象
     * @param gain 获得的经验值
     */
    public synchronized void gainItemExp(Client c, int gain) {
        if (!ii.isUpgradeable(this.getItemId())) {// 检查装备是否可升级
            return;
        }

        int equipMaxLevel = Math.min(30, Math.max(ii.getEquipLevel(this.getItemId(), true), GameConfig.getServerInt("use_equipment_level_up")));// 计算装备的最大等级
        if (itemLevel >= equipMaxLevel) {
            return;
        }

        int reqLevel = ii.getEquipLevelReq(this.getItemId());// 获取装备的需求等级

        // 计算经验值修正因子
        float masteryModifier = (GameConfig.getServerFloat("equip_exp_rate") * ExpTable.getExpNeededForLevel(1)) / (float) normalizedMasteryExp(reqLevel);
        float elementModifier = (isElemental) ? 0.85f : 0.6f;

        float baseExpGain = gain * elementModifier * masteryModifier;// 计算实际获得的经验值

        itemExp += baseExpGain;// 更新装备经验值
        int expNeeded = ExpTable.getEquipExpNeededForLevel(itemLevel);

        // 调试信息：显示经验值获取详情
        if (GameConfig.getServerBoolean("use_debug_show_eqp_exp")) {
            log.info("{} -> EXP Gain: {}, Mastery: {}, Base gain: {}, exp: {} / {}, Kills TNL: {}", ii.getName(getItemId()),
                    gain, masteryModifier, baseExpGain, itemExp, expNeeded, expNeeded / (baseExpGain / c.getPlayer().getExpRate()));
        }


        if (itemExp >= expNeeded) {// 判断是否需要升级
            while (itemExp >= expNeeded) {
                itemExp -= expNeeded;
                gainLevel(c); // 升级装备

                if (itemLevel >= equipMaxLevel || !GameConfig.getServerBoolean("use_equipment_level_up_continuous")) {// 如果达到最大等级或者不允许连续升级，重置经验值并退出循环
                    itemExp = 0.0f;
                    break;
                }

                expNeeded = ExpTable.getEquipExpNeededForLevel(itemLevel);// 更新升级所需经验值
            }
        }

        c.getPlayer().forceUpdateItem(this);// 通知客户端更新装备状态
    }

    private boolean reachedMaxLevel() {
        if (isElemental) {
            if (itemLevel < ItemInformationProvider.getInstance().getEquipLevel(getItemId(), true)) {
                return false;
            }
        }

        return itemLevel >= GameConfig.getServerInt("use_equipment_level_up");
    }

    public String showEquipFeatures(Client c) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        if (!ii.isUpgradeable(this.getItemId())) {
            return "";
        }

        String eqpName = ii.getName(getItemId());
        String eqpInfo = reachedMaxLevel() ? " #e#rMAX LEVEL#k#n" : (" EXP: #e#b" + (int) itemExp + "#k#n / " + ExpTable.getEquipExpNeededForLevel(itemLevel));

        return "'" + eqpName + "' -> LV: #e#b" + itemLevel + "#k#n    " + eqpInfo + "\r\n";
    }

    public void setItemExp(int exp) {
        this.itemExp = exp;
    }

    public void setItemLevel(byte level) {
        this.itemLevel = level;
    }

    @Override
    public void setQuantity(short quantity) {
        if (quantity < 0 || quantity > 1) {
            throw new RuntimeException("Setting the quantity to " + quantity + " on an equip (itemid: " + getItemId() + ")");
        }
        super.setQuantity(quantity);
    }

    public void setUpgradeSlots(int i) {
        this.upgradeSlots = (byte) i;
    }

    public void setVicious(int i) {
        this.vicious = (short) i;
    }

    public int getRingId() {
        return ringid;
    }

    public void setRingId(int id) {
        this.ringid = id;
    }

    // 197 的 SS 词条编号可达 42xxx。包内仍为 16 位，向业务层和 INT 列交付正整数。
    public int getPotential1() {
        return Short.toUnsignedInt(potential1);
    }

    public void setPotential1(int v) {
        this.potential1 = (short) v;
    }

    public int getPotential2() {
        return Short.toUnsignedInt(potential2);
    }

    public void setPotential2(int v) {
        this.potential2 = (short) v;
    }

    public int getPotential3() {
        return Short.toUnsignedInt(potential3);
    }

    public void setPotential3(int v) {
        this.potential3 = (short) v;
    }

    public int getBonusPotential1() {
        return Short.toUnsignedInt(bonusPotential1);
    }

    public void setBonusPotential1(int v) {
        this.bonusPotential1 = (short) v;
    }

    public int getBonusPotential2() {
        return Short.toUnsignedInt(bonusPotential2);
    }

    public void setBonusPotential2(int v) {
        this.bonusPotential2 = (short) v;
    }

    /** 第 6 槽（附加潜能 3）：197 六槽模型，2026-11-25 D2 三端同步新增。 */
    public int getBonusPotential3() {
        return Short.toUnsignedInt(bonusPotential3);
    }

    public void setBonusPotential3(int v) {
        this.bonusPotential3 = (short) v;
    }

    /** 197 独立品级字段（主潜能 state / 附加潜能 addState）；0=无，1..4 普通，17..20 附加。 */
    public byte getPotState() { return potState; }
    public void setPotState(int v) { this.potState = (byte) v; }
    public byte getAddState() { return addState; }
    public void setAddState(int v) { this.addState = (byte) v; }

    // ⑦ 095 强化三件套 setter：供 ItemFactory 从 inventoryequipment 新增列装载。
    // getter 由字段上的 @Getter 生成（getSpark/getSoul/getStarForce），PacketCreator 已使用。
    public void setSpark(int v) {
        this.spark = (short) v;
    }

    /** 197 TMS280 火花容器 setter：null 时回填零值容器，保证后续读取不为 null。 */
    public void setNirvanaFlame(NirvanaFlame nirvanaFlame) {
        this.nirvanaFlame = nirvanaFlame == null ? new NirvanaFlame() : nirvanaFlame;
    }

    public void setSoul(int v) {
        this.soul = (short) v;
    }

    /** V1.11.84 灵魂武器 3 列 setter（getter 由字段 @Getter 生成）。 */
    public void setSoulEnchanter(int v) { this.soulEnchanter = v; }
    public void setSoulOption(int v) { this.soulOption = v; }
    public void setSoulSkill(int v) { this.soulSkill = v; }

    public void setAnvilItemId(int v) { this.anvilItemId = v; }

    public void setStarForce(int v) {
        this.starForce = (byte) v;
    }

    /** V1.11.83 星之力/潜能元数据 setter（getter 由字段 @Getter 生成）。 */
    public void setSfBonusStreak(int v) { this.sfBonusStreak = (byte) v; }
    public void setSfTrace(int v) { this.sfTrace = (byte) v; }
    public void setPotOptionLevel(int v) { this.potOptionLevel = (byte) v; }
    public void setAddOptionLevel(int v) { this.addOptionLevel = (byte) v; }

    // 197 TMS280 武器突破值 setter（getter 由字段 @Getter 生成）。脚本/掉落/DB 装载统一走这里。
    public void setLimitBreak(long v) { this.limitBreak = v; }
    public void setAddLimitPoint(long v) { this.addLimitPoint = v; }
    public void setAddLimitNum(int v) { this.addLimitNum = v; }

    // ========================================================================
    // 2026-12-02 神秘/奥术符文【装备实例级】状态 + 属性重算
    // 证据：197 src/client/inventory/Equip.java:87-92(字段) / :1354-1446(recalc/setNewInfo)
    //       / :1999-2040(gain/setter)；s9 此前 0 命中（PLAN-FULL-FORCE §5.4 前置动作确认）。
    // 字段默认 0 ⇒ 普通装备/老存档 arcLevel=autLevel=0，recalc 不被调用 ⇒ 零回归。
    // ========================================================================

    /** setter（字段值即等级/EXP；getter 由字段 @Getter 生成 getArcLevel/getArcExp/...）。 */
    public void setArcLevel(int v) { this.arcLevel = v; }
    public void setArcExp(int v) { this.arcExp = v; }
    public void setAutLevel(int v) { this.autLevel = v; }
    public void setAutExp(int v) { this.autExp = v; }

    /** 197 Equip.gainArcLevel/gainArcExp/gainAutLevel/gainAutExp 等价（:2007-2040）。 */
    public void gainArcLevel(int v) { this.arcLevel += v; }
    public void gainArcExp(int v) { this.arcExp += v; }
    public void gainAutLevel(int v) { this.autLevel += v; }
    public void gainAutExp(int v) { this.autExp += v; }

    /** 197 Equip.setArc/setAut（:1995/:2021）：recalc 写入的派生力值，一般无需外部调用。 */
    public void setArc(int v) { this.arc = (short) v; }
    public void setAut(int v) { this.aut = (short) v; }

    /** 197 Equip.setNewArcInfo/setNewAutInfo（:1354-1358/:1401-1405）：新符文初始 level/exp=1 并立即重算。 */
    public void setNewArcInfo(int job) {
        this.arcLevel = 1;
        this.arcExp = 1;
        recalcArcStat(job);
    }

    public void setNewAutInfo(int job) {
        this.autLevel = 1;
        this.autExp = 1;
        recalcAutStat(job);
    }

    /**
     * 按 ARC 符文等级重算装备属性 —— 逐字移植 197 Equip.java:1360-1399 recalcArcStat(job)。
     * 197 公式：n=ArcLevel+2；arc=10n；恶魔复仇者 hp=2100n/10；尖兵 str/dex/luk=48n；
     * 其余按 JobBranch 1=str 2=int 3=dex 4=luk 5=pirate（197 特例职业走 str，否则 dex）各 100n。
     * s9 无 JobConstants：以 Job.getJobNiche()（(id/100)%10，Job.java:149-160）映射 branch 1..5；
     * 197 特例职业仅对 s9 已登记 id（DEMON_SLAYER=3001/XENON=3002，Job.java:77/:83）精确判定，
     * 其余未登记职业保持默认，不臆造 id。
     */
    public void recalcArcStat(int job) {
        int n = arcLevel + 2;
        if (n <= 2) {  // arcLevel=0（普通装备/老存档）：不产生任何加成，零回归
            return;
        }
        this.arc = (short) (10 * n);   // arc 加成字段见父类/Item 扩展；若 s9 无该字段则此行由编译期裁决
        recalcArcStatByJob(job, n, 100, 48, 2100, 10);
    }

    /**
     * 按 AUT 符文等级重算装备属性 —— 逐字移植 197 Equip.java:1407-1446 recalcAutStat(job)。
     * 197 公式：n=autLevel；aut=10n；恶魔复仇者 hp=(6300+4200n)/10；尖兵 str/dex/luk=144+96n；
     * 其余按 JobBranch 1=str 2=int 3=dex 4=luk 5=pirate 各 300+200n。
     */
    public void recalcAutStat(int job) {
        int n = autLevel;
        if (n <= 0) {  // autLevel=0（普通装备/老存档）：不产生任何加成，零回归
            return;
        }
        this.aut = (short) (10 * n);
        recalcAutStatByJob(job, n, 300, 200, 144, 96, 6300, 4200);
    }

    // ARC/AUT 共用职业分支：baseArg/perArg = 主属性系数（ARC 100n / AUT 300+200n）；
    // xenonArg/xenonAdd = 尖兵三属性系数（ARC 48n / AUT 144+96n）；
    // demonHpBase/demonHpPer = 恶魔复仇者 HP 系数（ARC 2100n/10 / AUT (6300+4200n)/10）。
    private void recalcArcStatByJob(int job, int n, int baseArg, int xenonArg, int demonHpBase, int demonHpPer) {
        applyForceStatByJob(job, n, baseArg, 0, xenonArg, 0, demonHpBase, demonHpPer);
    }

    private void recalcAutStatByJob(int job, int n, int baseArg, int perArg, int xenonArg, int xenonAdd, int demonHpBase, int demonHpPer) {
        applyForceStatByJob(job, n, baseArg, perArg, xenonArg, xenonAdd, demonHpBase, demonHpPer);
    }

    /**
     * 197 recalcArcStat/recalcAutStat 的公共职业分派（197 :1363-1398 / :1410-1445）。
     * mainStat = baseArg + perArg*n（ARC perArg=0 → 100n；AUT 300+200n）；
     * xenon 三属性 = xenonArg + xenonAdd*n（ARC 48n；AUT 144+96n）；
     * demon HP = (demonHpBase + demonHpPer*n)/10（ARC 2100n → base=0，per=2100；AUT 6300+4200n）。
     * 特殊职业（DEMON_SLAYER/XENON）按 s9 Job 已登记 id 精确判定；其余走 getJobNiche() 1..5。
     */
    private void applyForceStatByJob(int job, int n, int baseArg, int perArg,
                                     int xenonArg, int xenonAdd, int demonHpBase, int demonHpPer) {
        if (job == Job.DEMON_SLAYER.getId()) {
            this.hp = (short) ((demonHpBase + demonHpPer * n) / 10);
            return;
        }
        if (job == Job.XENON.getId()) {
            short v = (short) (xenonArg + xenonAdd * n);
            this.str = v;
            this.dex = v;
            this.luk = v;
            return;
        }
        int niche = Job.getById(job).getJobNiche();
        switch (niche) {
            case 1 -> this.str = (short) (baseArg + perArg * n);
            case 2 -> this._int = (short) (baseArg + perArg * n);
            case 3 -> this.dex = (short) (baseArg + perArg * n);
            case 4 -> this.luk = (short) (baseArg + perArg * n);
            case 5 -> {
                // 197 case5：奇袭者/冲锋队长/火炮手/隐月/影魂异人 → str，其余 pirate → dex。
                if (Job.isCannoneer(job) || job == Job.THUNDERBREAKER1.getId()
                        || job == Job.ZERO.getId() || job == Job.SHADE.getId()) {
                    this.str = (short) (baseArg + perArg * n);
                } else {
                    this.dex = (short) (baseArg + perArg * n);
                }
            }
            default -> { /* 未登记职业：保持默认，不臆造 */ }
        }
    }

    /** 该装备的武器突破总加数（WZ 基础值本部署为 0，见 PLAN.md D3）。 */
    public long getTotalLimitBreak() {
        return limitBreak + addLimitPoint;
    }

    public boolean isWearing() {
        return wear;
    }

    public void wear(boolean yes) {
        wear = yes;
    }

}