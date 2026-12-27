/*
 * V 矩阵核心（V Core）服务端数据层 —— 197 TMS280 → s9 移植。
 *
 * 源码依据（197 只读参考，均已实读）：
 *   - client/VCoreSkillEntry.java(188)：字段 vcoreid/level/exp/skill1-3/dateExpire/slot/index/lock；
 *     getType()=vcoreid/10000000-1（第 119-121 行）；levelUP 上限 25（第 127-134 行）。
 *   - client/VMatrixOptionBans.java(145)：单例配置容器（slotMax/equipSlotMin/craftGemstoneCost 等）。
 *   - server/VCoreDataEntry.java(89)：核心模板（id/name/type/maxLevel/job/connectSkill/jobs）。
 *   - server/MapleItemInformationProvider.java:504-543：VCore.img 读取的默认值（见下常量注释）。
 *   - handling/channel/handler/PlayerHandler.java:5620-5858：装备/卸下/强化/分解/制作主逻辑。
 *   - handling/opcode/VCoreOpcode.java(45)：模式 0/1/2/4/5/6/7/9/10/11/13/14。
 *
 * <p><b>核心简化（诚实标注，务必先读）</b>：
 * <ol>
 *   <li><b>缓存 + DB</b>：按角色 id 用 {@code static ConcurrentHashMap} 缓存，
 *       VCoreDAO（V1.11.32__vcore.sql 三表）负责 loadAll/saveAll 单事务读写。</li>
 *   <li><b>经验/碎片分档表</b>：197 从 VCore.img 的 Enforcement 表读
 *       Triple(nextExp, expEnforce, extract)（MapleItemInformationProvider.java:538-543），
 *       第三批替换为 BWiki 高版本分档表（见 {@link #nextExpForLevel} / {@link #extractForLevel}）。</li>
 *   <li><b>制作成本为 197 真值</b>：skill 型 140 / enchant 型 70 / special 型 250 碎片
 *       （PlayerHandler.java:5809）；二级技能随机组合简化为 skill2/skill3=0。</li>
 *   <li><b>矩阵点数</b>：第三批接入 {@link #availableMatrixPoints(Character)} =
 *       max(0, chr.getLevel() - 200)，栏位增强校验并扣除可用点数。</li>
 *   <li><b>碎片余额</b>：197 用 OneInfo(1477,"count") 存碎片数，s9 由 vcorefragments 表持久化。</li>
 * </ol>
 * </p>
 */
package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.net.server.channel.handlers.VCoreHandler;
import org.gms.client.inventory.VCoreSkillEntry;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.Item;
import org.gms.constants.inventory.ItemConstants;
import org.gms.util.Pair;
import org.gms.dao.VCoreDAO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * V 核心缓存 + 装备/卸下/强化/分解/制作/栏位增强核心方法（静态工具类，无 Spring 依赖）。
 *
 * <p>线程安全：缓存本身 ConcurrentHashMap；每角色 List 用 copy-on-write 风格的新 ArrayList 替换，
 * get 返回不可修改视图，避免读写时 ConcurrentModificationException。
 */
public final class VCoreService {
    private static final Logger log = LoggerFactory.getLogger(VCoreService.class);

    // ========================================================================
    // 结果码（与 VCoreHandler / VCORE_RESULT.code 契约一致）
    // ========================================================================
    public static final int CODE_OK = 0;              // 成功
    public static final int CODE_NOT_FOUND = 1;       // 核心不存在
    public static final int CODE_INVALID_STATE = 2;   // 状态不允许（如已装备/已锁定/未装备）
    public static final int CODE_FULL = 3;            // 栏位已满
    public static final int CODE_NO_MATERIAL = 4;     // 材料不足（碎片/核心）
    public static final int CODE_MAX_LEVEL = 5;       // 已达最高等级 25
    public static final int CODE_NO_CONFIG = 6;       // 核心模板配置不存在（TODO 接入 WZ 配置）
    public static final int CODE_LOCKED = 7;          // 核心已锁定（不可强化/分解/移动）
    public static final int CODE_NO_POINTS = 8;       // 可用矩阵点数不足
    public static final int CODE_SLOT_NOT_UNLOCKED = 9; // 栏位未扩展

    // ========================================================================
    // 配置常量（逐条标注来源）
    // ========================================================================
    /** 高版本 V 核心最高等级 60（第三批：技能等级加成 + 终伤轴统一到 60）。 */
    public static final int MAX_LEVEL = 60;
    /** 强化核心每级最终伤害加成 %（满 60 级 +120% 终伤）。 */
    public static final int FINAL_DAMAGE_PER_LEVEL = 2;
    /** 强化核心 ≥40 级额外无视防御 %。 */
    public static final int IGNORE_PDR_LEVEL_THRESHOLD = 40;
    public static final int IGNORE_PDR_BONUS = 20;
    /** 初始核心编号基数（合法 getType()=0/1/2，规避 400011xxx 溢出 type=39）。 */
    public static final int SKILL_CORE_ID_BASE = 10000000;
    public static final int ENCHANT_CORE_ID_BASE = 20000000;
    public static final int SPECIAL_CORE_ID_BASE = 30000000;
    /** 单个初始核心编号上限（不与其他段重叠）。 */
    public static final int CORE_ID_MODULUS = 1000000;
    /** 角色等级≥200 后每级提供 1 点可用矩阵点数。 */
    public static final int MATRIX_POINT_MIN_LEVEL = 200;
    /** 核心类型 0=技能核心（skill 型 140 碎片）。 */
    public static final int TYPE_SKILL = 0;
    /** 核心类型 1=强化核心（enchant 型 70 碎片）。 */
    public static final int TYPE_ENCHANT = 1;
    /** 核心类型 2=特殊核心（special 型 250 碎片）。 */
    public static final int TYPE_SPECIAL = 2;
    /** 制作技能核心所需碎片（197 PlayerHandler.java:5809 真值）。 */
    public static final int CRAFT_SKILL_CORE_COST = 140;
    /** 制作强化核心所需碎片（197 同上真值）。 */
    public static final int CRAFT_ENCHANT_CORE_COST = 70;
    /** 制作特殊核心所需碎片（197 同上真值）。 */
    public static final int CRAFT_SPECIAL_CORE_COST = 250;
    /** 默认装备栏起点（197 VMatrixOptionBans/MapleItemInformationProvider.java:510 equipSlotMin=4 默认值）。 */
    public static final int EQUIP_SLOT_MIN = 4;
    /** 默认装备栏上限（197 MapleItemInformationProvider.java:511 equipSlotMax=25 默认值）。 */
    public static final int EQUIP_SLOT_MAX = 25;
    /** 单角色 V 矩阵栏位总数（197 MapleItemInformationProvider.java:509 slotMax=500 默认值）。 */
    public static final int SLOT_MAX = 500;

    // ========================================================================
    // 角色缓存，修改只在 DAO 事务提交后对外可见
    // ========================================================================
    /** 角色 id → 该角色拥有的 V 核心列表（197 player.getVCoreSkill() 的 Map 简化为 List）。 */
    private static final ConcurrentHashMap<Integer, List<VCoreSkillEntry>> CACHE = new ConcurrentHashMap<>();
    /** 角色 id → 碎片余额（独立于 282 的 V 点）。 */
    private static final ConcurrentHashMap<Integer, Integer> FRAGMENTS = new ConcurrentHashMap<>();
    /** 角色 id → 各栏位 extend 等级（197 VMatrixSlotEntry.extend 的进程内替代）。 */
    private static final ConcurrentHashMap<Integer, int[]> SLOT_EXTEND = new ConcurrentHashMap<>();
    /** 角色 id → 已消耗矩阵点数（与 max(0, level-200) 配合校验栏位强化）。 */
    private static final ConcurrentHashMap<Integer, Integer> MATRIX_POINTS_SPENT = new ConcurrentHashMap<>();
    /** 每角色一次完整读取。失败在下次登录重试，战斗属性查询不会不断重试数据库。 */
    private static final ConcurrentHashMap<Integer, Boolean> LOADED = new ConcurrentHashMap<>();
    /** 栏位增强上限（197 MapleItemInformationProvider.java:522 equipSlotEnhanceMax=5 默认值）。 */
    public static final int EQUIP_SLOT_ENHANCE_MAX = 5;

    private static final ConcurrentHashMap<Integer, Integer> V_POINTS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer, Map<Integer, VCoreCatalog.Core>> CATALOG = new ConcurrentHashMap<>();
    private static final Object[] GUARDS = new Object[128];
    static {
        Arrays.setAll(GUARDS, i -> new Object());
    }

    static Object guard(int id) {
        return GUARDS[Math.floorMod(id, GUARDS.length)];
    }

    private VCoreService() {
    }

    // ========================================================================
    // 查询 / 列表
    // ========================================================================

    /** 取玩家核心列表（不可修改视图）。 */
    public static List<VCoreSkillEntry> getCores(int characterId) {
        loadOnce(characterId);
        List<VCoreSkillEntry> list = CACHE.get(characterId);
        if (list == null) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(list);
    }

    /** 角色在本次载入中的实例号。模板相同的两枚核心不会互相替代。 */
    public static VCoreSkillEntry findById(int characterId, int oid) {
        return find(getCores(characterId), oid);
    }

    static VCoreSkillEntry find(List<VCoreSkillEntry> rows, int oid) {
        for (VCoreSkillEntry e : rows) if (e.getInstanceId() == oid) return e;
        return null;
    }

    /** 取碎片余额（197 player.getVCraftCore() 简化）。 */
    public static int getFragments(int characterId) {
        loadOnce(characterId);
        return FRAGMENTS.getOrDefault(characterId, 0);
    }

    /** 直接增减碎片（197 player.gainVCraftCore(int) 简化）。 */
    public static void gainFragments(int characterId, int delta) {
        if (!loadOnce(characterId)) {
            return;
        }
        synchronized (guard(characterId)) {
            long total = (long) getFragments(characterId) + delta;
            if (total >= 0 && total <= Integer.MAX_VALUE) {
                commit(characterId, getCores(characterId), (int) total, getSlotExtend(characterId));
            }
        }
    }

    /** 取栏位 extend 数组（197 VMatrixSlotEntry.extend 简化）。 */
    public static int[] getSlotExtend(int characterId) {
        if (!loadOnce(characterId)) {
            return new int[SLOT_MAX];
        }
        return SLOT_EXTEND.computeIfAbsent(characterId, k -> new int[SLOT_MAX]);
    }

    /**
     * 首次访问某角色时从 DB 载入 V 核心/碎片/栏位；之后走内存缓存。
     * 与登录预加载（PlayerLoggedinHandler 调 VCoreService.load）共用同一守卫。
     */
    public static boolean loadOnce(int characterId) {
        return LOADED.computeIfAbsent(characterId, id -> VCoreDAO.loadAll(id, SLOT_MAX,
                cores -> CACHE.put(id, cores),
                frags -> FRAGMENTS.put(id, frags),
                ext -> {
                    SLOT_EXTEND.put(id, ext);
                    MATRIX_POINTS_SPENT.put(id, Arrays.stream(ext).sum());
                }, points -> V_POINTS.put(id, points)));
    }

    /**
     * BWiki 高版本 V 核心经验分档表（第 0..60 级升到下一级所需经验）。
     * 低等级快速起步、中高等级阶梯递增，满级 60 后不再需要经验。
     */
    private static final int[] NEXT_EXP_BY_LEVEL = buildNextExpTable();

    /** BWiki 高版本分解碎片分档表（按核心等级返回碎片数，1..60）。 */
    private static final int[] EXTRACT_BY_LEVEL = buildExtractTable();

    private static int[] buildNextExpTable() {
        int[] table = new int[MAX_LEVEL + 1];
        for (int lv = 0; lv < MAX_LEVEL; lv++) {
            // 分档：0-9 / 10-24 / 25-39 / 40-59 四档阶梯递增，档内小幅线性增长
            int base;
            int step;
            if (lv < 10) {
                base = 200;
                step = 100;
            } else if (lv < 25) {
                base = 2000;
                step = 300;
            } else if (lv < 40) {
                base = 8000;
                step = 800;
            } else {
                base = 22000;
                step = 1500;
            }
            table[lv] = base + (lv % 10) * step;
        }
        return table;
    }

    private static int[] buildExtractTable() {
        int[] table = new int[MAX_LEVEL + 1];
        for (int lv = 1; lv <= MAX_LEVEL; lv++) {
            // 分解碎片随等级分档：1-10 级每级 +2，11-30 +5，31-60 +10
            table[lv] = table[lv - 1] + (lv <= 10 ? 2 : lv <= 30 ? 5 : 10);
        }
        return table;
    }

    /**
     * 按 type + level 查「下一级经验」（BWiki 高版本分档表，满级返回 Integer.MAX_VALUE）。
     * 197 对应 ii.getVcores(type).get(level) 的 Triple.nextExp（MapleItemInformationProvider.java:541）。
     */
    public static int nextExpForLevel(int type, int level) {
        if (level >= MAX_LEVEL) {
            return Integer.MAX_VALUE;
        }
        int idx = Math.max(0, Math.min(MAX_LEVEL - 1, level));
        int typeFactor = type == TYPE_SPECIAL ? 120 : type == TYPE_ENCHANT ? 100 : 110;
        return NEXT_EXP_BY_LEVEL[idx] * typeFactor / 100;
    }

    /** 分解产出碎片（BWiki 高版本分档表，197 Triple.right=extract）。 */
    public static int extractForLevel(int type, int level) {
        int idx = Math.max(1, Math.min(MAX_LEVEL, level));
        int typeFactor = type == TYPE_SPECIAL ? 12 : type == TYPE_ENCHANT ? 10 : 11;
        return EXTRACT_BY_LEVEL[idx] * typeFactor / 10;
    }

    // ========================================================================
    // V 矩阵战斗加成（技能等级 / 强化核心终伤与无视）
    // ========================================================================

    /** 取角色已装备核心对指定技能的等级加成（level + 对应栏位 extend，上限 60）。 */
    public static int getEquippedSkillBonus(int chrId, int skillId) {
        if (skillId <= 0) {
            return 0;
        }
        int[] extend = getSlotExtend(chrId);
        int bonus = 0;
        for (VCoreSkillEntry e : getCores(chrId)) {
            // 只有技能核心（type=0）提供技能等级加成；强化核心（type=1）只提供终伤/无视。
            if (e.getSlot() != 2 || expiredLegacy(e) || e.getType() != TYPE_SKILL || !matchesSkill(e, skillId)) {
                continue;
            }
            int slotExtend = e.getIndex() >= 0 && e.getIndex() < extend.length ? extend[e.getIndex()] : 0;
            bonus += Math.min(MAX_LEVEL, Math.max(0, e.getLevel()) + Math.max(0, slotExtend));
        }
        return Math.min(MAX_LEVEL, bonus);
    }

    /**
     * 强化核心（getType()==TYPE_ENCHANT）每级 +2% 最终伤害，满 60 级 +120%。
     * 只统计已激活（slot==2）的核心；同名多枚按来源独立连乘（CombatStatType.FINAL_DAM_R）。
     */
    public static int getBoostFinalDamagePercent(int chrId, int skillId) {
        int total = 0;
        for (VCoreSkillEntry e : getCores(chrId)) {
            if (e.getSlot() != 2 || expiredLegacy(e) || e.getType() != TYPE_ENCHANT) {
                continue;
            }
            if (skillId > 0 && !matchesSkill(e, skillId) && e.getSkill1() != 0) {
                continue;
            }
            total += Math.min(MAX_LEVEL, Math.max(0, e.getLevel())) * FINAL_DAMAGE_PER_LEVEL;
        }
        return total;
    }

    /** 强化核心 ≥40 级额外 +20% 无视防御（只统计已激活核心）。 */
    public static int getBoostIgnorePdr(int chrId, int skillId) {
        int total = 0;
        for (VCoreSkillEntry e : getCores(chrId)) {
            if (e.getSlot() != 2 || expiredLegacy(e) || e.getType() != TYPE_ENCHANT) {
                continue;
            }
            if (skillId > 0 && !matchesSkill(e, skillId) && e.getSkill1() != 0) {
                continue;
            }
            if (Math.min(MAX_LEVEL, Math.max(0, e.getLevel())) >= IGNORE_PDR_LEVEL_THRESHOLD) {
                total += IGNORE_PDR_BONUS;
            }
        }
        return total;
    }

    /** 保留旧档，过期的限时核心不再占用栏位或贡献属性。 */
    public static boolean expiredLegacy(VCoreSkillEntry row) {
        return row.getSlot() >= 1 && row.getSlot() <= 2 && row.getDateExpire() > 0
                && row.getDateExpire() <= System.currentTimeMillis();
    }

    private static boolean matchesSkill(VCoreSkillEntry e, int skillId) {
        return e.getSkill1() == skillId || e.getSkill2() == skillId || e.getSkill3() == skillId;
    }

    /** 等级提供的矩阵点数上限 = max(0, chr.getLevel() - 200)。 */
    public static int availableMatrixPoints(Character chr) {
        return chr == null ? 0 : Math.max(0, chr.getLevel() - MATRIX_POINT_MIN_LEVEL);
    }

    /** 当前剩余可用矩阵点数 = 等级点数 - 已消耗点数（供 VCORE_LIST 下发客户端显示）。 */
    public static int remainingMatrixPoints(Character chr) {
        if (chr == null) {
            return 0;
        }
        return Math.max(0, availableMatrixPoints(chr) - MATRIX_POINTS_SPENT.getOrDefault(chr.getId(), 0));
    }

    public static int points(int cid) {
        return V_POINTS.getOrDefault(cid, 0);
    }

    public static int effectiveSkillLevel(int cid, int skill, int base) {
        if (base <= 0 || skill < 400000000 || skill >= 400100000) return base;
        int legacy = Math.min(60, base + getEquippedSkillBonus(cid, skill));
        for (var def : CATALOG.getOrDefault(cid, Map.of()).values()) {
            if (def.skill() == skill) {
                int actual = VCoreCatalog.level(def, getCores(cid));
                return Math.min(def.limit(), Math.max(legacy, actual));
            }
            for (int linked : VCoreCatalog.linked(def.template())) {
                if (linked != skill) continue;
                Skill child = SkillFactory.getSkill(skill);
                if (child == null || child.getMaxLevel() < 1) return base;
                return Math.min(child.getMaxLevel(), Math.max(base, displayLevel(cid, def)));
            }
        }
        return legacy;
    }

    /** 已授予 5 转技能对应 282 中的唯一核心。旧角色实例原样保留，不再重新赠送可分解的副本。 */
    public static int ensureInitialCores(Character chr, Collection<Integer> learned) {
        if (chr == null || !loadOnce(chr.getId())) return 0;
        int learnedCount = refresh(chr).size();
        VCoreSpecial.enter(chr, learnedCount > 0);
        return learnedCount;
    }

    /** 转职脚本只能申请当前职业，不能传入任意技能编号。旧角色只补缺失模板。 */
    public static int grantFifth(Character chr, int expectedJob) {
        if (chr == null) return 0;
        synchronized (chr) {
            if (!chr.isAlive() || chr.getLevel() < 200 || chr.getJob() == null
                    || chr.getJob().getId() != expectedJob || !loadOnce(chr.getId())) return 0;
            int granted = 0;
            for (int id : VCoreCatalog.grantSkills(expectedJob)) {
                Skill skill = SkillFactory.getSkill(id);
                if (skill == null || skill.getMaxLevel() <= 0) continue;
                if (teachIfMissing(chr, skill)) granted++;
            }
            for (var core : refresh(chr).values()) {
                for (int linked : VCoreCatalog.linked(core.template())) {
                    Skill child = SkillFactory.getSkill(linked);
                    if (child != null && child.getMaxLevel() > 0) teachIfMissing(chr, child);
                }
            }
            ensureInitialCores(chr, List.of());
            chr.sendPacket(VCoreHandler.listPacket(chr));
            return granted;
        }
    }

    private static boolean teachIfMissing(Character chr, Skill skill) {
        var old = chr.getSkills().get(skill);
        if (old != null && old.skillLevel > 0) return false;
        chr.changeSkillLevel(skill, (byte) 1, Math.min(30, skill.getMaxLevel()), -1L);
        return true;
    }

    public static Map<Integer, VCoreCatalog.Core> refresh(Character chr) {
        var skills = VCoreCatalog.learned(chr);
        CATALOG.put(chr.getId(), skills);
        return skills;
    }

    public static boolean legacyAllowed(Character chr, VCoreSkillEntry item) {
        if (item == null || item.getSlot() != 1 && item.getSlot() != 2 || item.getSkill1() <= 0) return false;
        if (item.getDateExpire() > 0 && item.getDateExpire() <= System.currentTimeMillis()) return false;
        if (item.getType() != TYPE_SKILL && item.getType() != TYPE_ENCHANT) return false;
        for (int i = 1; i <= 3; i++) {
            int id = item.getSkill(i);
            if (id == 0) continue;
            if (id < 0 || chr.getSkills().entrySet().stream().noneMatch(e ->
                    e.getKey().getId() == id && e.getValue().skillLevel > 0)) return false;
            if (item.getType() == TYPE_SKILL && CATALOG.getOrDefault(chr.getId(), Map.of()).values()
                    .stream().noneMatch(core -> core.skill() == id)) return false;
        }
        return true;
    }

    /** 标价、确认和持久化只依据职业技能永久等级。旧核心加成只参与实际战斗。 */
    public static int permanentLevel(int cid, VCoreCatalog.Core definition) {
        return VCoreCatalog.level(definition, getCores(cid));
    }

    public static int displayLevel(int cid, VCoreCatalog.Core definition) {
        int active = VCoreCatalog.level(definition, getCores(cid));
        if (active < 0) return -1;
        return Math.min(definition.limit(), Math.max(active,
                definition.base() + getEquippedSkillBonus(cid, definition.skill())));
    }

    public static int upgrade(Character chr, int template, int current, int target) {
        if (chr == null || !chr.isAlive()) return CODE_INVALID_STATE;
        int cid = chr.getId();
        synchronized (guard(cid)) {
            if (!loadOnce(cid)) return CODE_INVALID_STATE;
            var core = refresh(chr).get(template);
            if (core == null) return CODE_NO_CONFIG;
            return upgrade(cid, core, current, target);
        }
    }

    static int upgrade(int cid, VCoreCatalog.Core core, int current, int target) {
        if (current < 0 || target != current + 1 || permanentLevel(cid, core) != current) return CODE_INVALID_STATE;
        if (target > core.limit()) return CODE_MAX_LEVEL;
        int price = VCoreCatalog.cost(target);
        int balance = points(cid);
        if (price <= 0 || balance < price) return CODE_NO_POINTS;
        List<VCoreSkillEntry> rows = copyRows(cid);
        VCoreSkillEntry prior = rows.stream().filter(row -> row.getSlot() == VCoreCatalog.ACTIVE
                && row.getVcoreid() == core.template()).findFirst().orElse(null);
        if (prior == null) rows.add(VCoreCatalog.active(core, target));
        else prior.setLevel(target);
        if (!VCoreDAO.saveAll(cid, rows, getFragments(cid), getSlotExtend(cid), balance - price, null))
            return CODE_INVALID_STATE;
        CACHE.put(cid, rows);
        V_POINTS.put(cid, balance - price);
        return CODE_OK;
    }

    /** 282 coreGemstone 第 4 组，2435719 每枚给 1 点。物品与点数同一事务。 */
    public static int openGemstone(Character chr, short slot, int id) {
        return consumeGems(chr, slot, id, 1, -1, -1);
    }

    /** 282 批量请求绑定同一叠的原数量和 V 点余额，拒绝重复发送或跨槽自动补扣。 */
    public static int openGemstones(Character chr, short slot, int id, int count, int expectedQuantity, int expectedPoints) {
        if (expectedQuantity <= 0 || expectedPoints < 0) return CODE_INVALID_STATE;
        return consumeGems(chr, slot, id, count, expectedQuantity, expectedPoints);
    }

    static int projectedPoints(int balance, int current, int count, int expectedQuantity, int expectedPoints) {
        if (balance < 0 || balance > VCoreCatalog.POINT_CAP || count <= 0 || count > current
                || count > VCoreCatalog.POINT_CAP - balance || current > Short.MAX_VALUE) return -1;
        if (expectedQuantity != -1 && current != expectedQuantity || expectedPoints != -1 && balance != expectedPoints)
            return -1;
        return balance + count;
    }

    private static int consumeGems(Character chr, short slot, int id, int count, int expectedQuantity, int expectedPoints) {
        if (chr == null || id != 2435719 || slot <= 0 || !chr.isAlive() || count <= 0 || count > VCoreCatalog.POINT_CAP)
            return CODE_INVALID_STATE;
        int cid = chr.getId();
        InventoryTransfer[] payment = new InventoryTransfer[1];
        synchronized (chr) {
            synchronized (guard(cid)) {
                if (!chr.isAlive() || chr.requiresMerchantReload() || !loadOnce(cid) || refresh(chr).isEmpty()
                        || points(cid) >= VCoreCatalog.POINT_CAP) return CODE_INVALID_STATE;
                List<Inventory> inventories = Arrays.stream(InventoryType.values())
                        .filter(type -> type != InventoryType.UNDEFINED && type != InventoryType.CANHOLD)
                        .map(chr::getInventory).toList();
                if (!InventoryTransfer.withLocks(inventories, () -> {
                    Inventory use = chr.getInventory(InventoryType.USE);
                    Item gem = use.getItem(slot);
                    if (slot > use.getSlotLimit() || gem == null || gem.getPosition() != slot || gem.getItemId() != id
                            || gem.getQuantity() <= 0 || (gem.getFlag() & ItemConstants.LOCK) != 0
                            || gem.getExpiration() != -1 && gem.getExpiration() <= System.currentTimeMillis()) return false;
                    int total = projectedPoints(points(cid), gem.getQuantity(), count, expectedQuantity, expectedPoints);
                    if (total < 0) return false;
                    payment[0] = InventoryTransfer.remove(use, gem, (short) count);
                    if (payment[0] == null) return false;
                    var expected = chr.getInventory(InventoryType.EQUIP).storeVersion().snapshot();
                    List<Pair<Item, InventoryType>> projected = new ArrayList<>();
                    boolean found = false;
                    for (Inventory bag : inventories) {
                        for (Item entry : bag.list()) {
                            if (entry == gem) {
                                if (found || bag != use) return false;
                                found = true;
                                if (entry.getQuantity() == count) continue;
                                entry = InventoryTransfer.copy(entry);
                                if (entry == null) return false;
                                entry.setQuantity((short) (entry.getQuantity() - count));
                            }
                            projected.add(new Pair<>(entry, bag.getType()));
                        }
                    }
                    if (!found) return false;
                    if (!payment[0].apply(() -> VCoreDAO.saveAll(cid, getCores(cid), getFragments(cid),
                            getSlotExtend(cid), total, projected, expected))) return false;
                    V_POINTS.put(cid, total);
                    return true;
                })) return CODE_INVALID_STATE;
            }
        }
        payment[0].notifyPlayer(chr);
        return CODE_OK;
    }

    static boolean saveSpecial(int cid, List<VCoreSkillEntry> rows, int balance) {
        if (!Thread.holdsLock(guard(cid)) || balance < 0 || balance > VCoreCatalog.POINT_CAP
                || !loadOnce(cid) || !VCoreDAO.saveAll(cid, rows, getFragments(cid), getSlotExtend(cid), balance, null)) return false;
        CACHE.put(cid, rows);
        V_POINTS.put(cid, balance);
        return true;
    }

    static List<VCoreSkillEntry> copyRows(int cid) {
        List<VCoreSkillEntry> next = new ArrayList<>();
        for (var old : getCores(cid)) next.add(old.snapshot());
        return next;
    }

    private static boolean commit(int cid, List<VCoreSkillEntry> next, int fragments, int[] ext) {
        if (!loadOnce(cid) || fragments < 0 || !VCoreDAO.saveAll(cid, next, fragments, ext)) return false;
        CACHE.put(cid, next);
        FRAGMENTS.put(cid, fragments);
        SLOT_EXTEND.put(cid, ext);
        MATRIX_POINTS_SPENT.put(cid, Arrays.stream(ext).sum());
        return true;
    }

    private static int commit(int cid, List<VCoreSkillEntry> next) {
        return commit(cid, next, getFragments(cid), getSlotExtend(cid)) ? CODE_OK : CODE_INVALID_STATE;
    }

    public static int equip(int cid, int oid, int usedOid, int index) {
        synchronized (guard(cid)) {
            var rows = copyRows(cid);
            var next = find(rows, oid);
            if (next == null || next.getSlot() != 1 || expiredLegacy(next)) return CODE_INVALID_STATE;
            if (next.getLock() != 0) return CODE_LOCKED;
            if (index < 0) {
                boolean[] taken = new boolean[EQUIP_SLOT_MAX];
                for (var row : rows) if (row.getSlot() == 2 && !expiredLegacy(row) && row.getIndex() >= 0 && row.getIndex() < taken.length)
                    taken[row.getIndex()] = true;
                for (int i = 0; i < taken.length; i++) if (!taken[i]) { index = i; break; }
            }
            if (index < 0 || index >= EQUIP_SLOT_MAX) return CODE_FULL;
            var replaced = usedOid > 0 ? find(rows, usedOid) : null;
            if (usedOid > 0 && (replaced == null || replaced.getSlot() != 2 || replaced.getIndex() != index
                    || replaced.getLock() != 0)) return CODE_INVALID_STATE;
            for (var row : rows) {
                if (row.getSlot() == 2 && !expiredLegacy(row) && row != replaced && (row.getIndex() == index
                        || row.getVcoreid() == next.getVcoreid())) return CODE_FULL;
            }
            if (replaced != null) {
                replaced.setSlot(1);
                replaced.setIndex(-1);
            }
            next.setIndex(index);
            next.setSlot(2);
            return commit(cid, rows);
        }
    }

    public static int unequip(int cid, int oid) {
        synchronized (guard(cid)) {
            var rows = copyRows(cid);
            var row = find(rows, oid);
            if (row == null || row.getSlot() != 2) return CODE_INVALID_STATE;
            if (row.getLock() != 0) return CODE_LOCKED;
            row.setSlot(1);
            row.setIndex(-1);
            return commit(cid, rows);
        }
    }

    private static boolean expendable(VCoreSkillEntry item) {
        return item != null && item.getSlot() == 1 && item.getLock() == 0 && item.getLevel() > 0
                && item.getLevel() <= MAX_LEVEL && item.getExp() >= 0
                && (item.getDateExpire() <= 0 || item.getDateExpire() > System.currentTimeMillis());
    }

    /** 197 兼容。审核整批后才扣除，按实例号分辨同模板、同技能、同等级的核心。 */
    public static int enhance(int cid, int targetId, List<Integer> materialIds) {
        synchronized (guard(cid)) {
            if (materialIds == null || materialIds.isEmpty() || materialIds.size() > 100) return CODE_NO_MATERIAL;
            var rows = copyRows(cid);
            var target = find(rows, targetId);
            if (target == null || expiredLegacy(target) || target.getSlot() < 1 || target.getSlot() > 2 || target.getLevel() < 1
                    || target.getType() == TYPE_SPECIAL || target.getExp() < 0) return CODE_INVALID_STATE;
            if (target.getLock() != 0) return CODE_LOCKED;
            Set<Integer> selected = new HashSet<>();
            for (var id : materialIds) {
                if (id == null || id == targetId || !selected.add(id)) return CODE_INVALID_STATE;
                var material = find(rows, id);
                if (!expendable(material) || material.getVcoreid() != target.getVcoreid()
                        || material.getSkill1() != target.getSkill1()) return CODE_INVALID_STATE;
                if (target.getLevel() >= MAX_LEVEL) return CODE_MAX_LEVEL;
                long exp = (long) target.getExp() + material.getExp() + extractForLevel(material.getType(), material.getLevel());
                while (target.getLevel() < MAX_LEVEL && exp >= nextExpForLevel(target.getType(), target.getLevel())) {
                    exp -= nextExpForLevel(target.getType(), target.getLevel());
                    target.setLevel(target.getLevel() + 1);
                }
                target.setExp(target.getLevel() >= MAX_LEVEL ? 0 : (int) exp);
            }
            rows.removeIf(row -> selected.contains(row.getInstanceId()));
            return commit(cid, rows);
        }
    }

    public static int decompose(int cid, int oid) {
        return decomposeBatch(cid, List.of(oid));
    }

    public static int decomposeBatch(int cid, List<Integer> oids) {
        synchronized (guard(cid)) {
            if (oids == null || oids.isEmpty() || oids.size() > 100) return -1;
            var rows = copyRows(cid);
            var selected = new HashSet<Integer>();
            long pieces = 0;
            for (var oid : oids) {
                if (oid == null || !selected.add(oid)) return -1;
                var row = find(rows, oid);
                if (!expendable(row)) return -1;
                pieces += extractForLevel(row.getType(), row.getLevel());
            }
            long sum = getFragments(cid) + pieces;
            if (sum > Integer.MAX_VALUE || pieces <= 0) return -1;
            rows.removeIf(row -> selected.contains(row.getInstanceId()));
            return commit(cid, rows, (int) sum, getSlotExtend(cid)) ? (int) pieces : -1;
        }
    }

    /** 兼容制作须选已有本职业实例；客户端不能提交新模板或自定技能。 */
    public static int craftFrom(Character chr, int sourceId) {
        int cid = chr.getId();
        synchronized (guard(cid)) {
            var source = findById(cid, sourceId);
            if (!legacyAllowed(chr, source) || source.getType() != TYPE_SKILL || source.getLock() != 0
                    || source.getSkill2() != 0 || source.getSkill3() != 0 || source.getDateExpire() > 0)
                return CODE_INVALID_STATE;
            return craft(cid, source.getVcoreid(), 1, source.getSkill1());
        }
    }

    public static int craft(int cid, int template, int count, int skill) {
        synchronized (guard(cid)) {
            if (!loadOnce(cid) || count <= 0 || count > 100 || skill <= 0
                    || template / 10000000 != 1) return CODE_INVALID_STATE;
            int cost = CRAFT_SKILL_CORE_COST * count;
            if (getFragments(cid) < cost) return CODE_NO_MATERIAL;
            var rows = copyRows(cid);
            long occupied = rows.stream().filter(e -> e.getSlot() == 1 || e.getSlot() == 2)
                    .filter(e -> !expiredLegacy(e)).count();
            if (occupied + count > SLOT_MAX) return CODE_FULL;
            for (int i = 0; i < count; i++) rows.add(new VCoreSkillEntry(template, 1, 0, skill, 0, 0, -1L, 1, -1, 0));
            return commit(cid, rows, getFragments(cid) - cost, getSlotExtend(cid)) ? CODE_OK : CODE_INVALID_STATE;
        }
    }

    public static int setLock(int cid, int oid, boolean locked) {
        synchronized (guard(cid)) {
            var rows = copyRows(cid);
            var row = find(rows, oid);
            if (row == null || row.getSlot() < 1 || row.getSlot() > 2) return CODE_NOT_FOUND;
            row.setLock(locked ? 1 : 0);
            return commit(cid, rows);
        }
    }

    public static int enhanceSlot(Character chr, int slot) {
        if (chr == null || slot < 0 || slot >= EQUIP_SLOT_MAX) return CODE_INVALID_STATE;
        int cid = chr.getId();
        synchronized (guard(cid)) {
            if (!loadOnce(cid)) return CODE_INVALID_STATE;
            int[] next = getSlotExtend(cid).clone();
            if (next[slot] >= EQUIP_SLOT_ENHANCE_MAX) return CODE_FULL;
            if (remainingMatrixPoints(chr) < 1) return CODE_NO_POINTS;
            next[slot]++;
            return commit(cid, getCores(cid), getFragments(cid), next) ? CODE_OK : CODE_INVALID_STATE;
        }
    }

    public static int moveCore(int cid, int oid, int index) {
        synchronized (guard(cid)) {
            var rows = copyRows(cid);
            var row = find(rows, oid);
            if (row == null || expiredLegacy(row) || row.getSlot() != 2 || index < 0 || index >= EQUIP_SLOT_MAX) return CODE_INVALID_STATE;
            if (row.getLock() != 0) return CODE_LOCKED;
            if (rows.stream().anyMatch(other -> other.getSlot() == 2 && !expiredLegacy(other) && other.getIndex() == index)) return CODE_FULL;
            row.setIndex(index);
            return commit(cid, rows);
        }
    }

    public static int unlockSlot(int cid, int slot) {
        // 原来的 action 10 直接赠送一点强化。实际入口必须通过 enhanceSlot 验证余额。
        return CODE_INVALID_STATE;
    }

    public static int resetSlot(int cid, int index) {
        if (index < 0 || index >= EQUIP_SLOT_MAX) return CODE_INVALID_STATE;
        synchronized (guard(cid)) {
            var rows = copyRows(cid);
            for (var row : rows) {
                if (row.getSlot() != 2 || expiredLegacy(row) || row.getIndex() != index) continue;
                if (row.getLock() != 0) return CODE_LOCKED;
                row.setSlot(1);
                row.setIndex(-1);
            }
            int[] ext = getSlotExtend(cid).clone();
            ext[index] = 0;
            return commit(cid, rows, getFragments(cid), ext) ? CODE_OK : CODE_INVALID_STATE;
        }
    }

    public static void addCore(int cid, VCoreSkillEntry core) {
        synchronized (guard(cid)) {
            if (!loadOnce(cid) || core == null || findById(cid, core.getInstanceId()) != null) return;
            var rows = copyRows(cid);
            rows.add(core.snapshot());
            commit(cid, rows);
        }
    }

    /** 将某角色的 V 核心/碎片/栏位一次性写回 DB（单事务）。 */
    public static void touch(int characterId) {
        if (!loadOnce(characterId)) {
            return;
        }
        synchronized (guard(characterId)) {
            VCoreDAO.saveAll(characterId, getCores(characterId), getFragments(characterId), getSlotExtend(characterId));
        }
    }

    /** 登录预加载别名：与 loadOnce 等价，供 PlayerLoggedinHandler 调用。 */
    public static void load(int characterId) {
        LOADED.remove(characterId, Boolean.FALSE);
        loadOnce(characterId);
    }

    // ========================================================================
    // 初始核心赋予（2026-12-04 核心强化+5 真机可见修复）
    // ========================================================================
    /** 本端「核心+5」加成量：客户端 VCoreState.h:64-79 直接把 core.level 当技能等级加成
     *  （黑暗之矛核心+5 → 技能 25→30），故初始核心 level 固定为 5（非 197 的 0-25 经验轴）。 */
    public static final int INITIAL_CORE_LEVEL = 5;

    /**
     * 幂等赋予初始 V 核心：角色已有任意核心时直接返回（零回归，不覆盖玩家自制/已强化核心）；
     * 无核心时，按传入的「已学主动技能 id」逐个生成一枚加成核心（skill1=skillId、skill2/3=0、
     * level=5、slot=2 已激活、index=-1、exp=0、dateExpire=-1 永久、lock=0），一次性落库。
     *
     * <p>设计依据（证据链）：
     * <ul>
     *   <li>客户端契约 IO/UITypes/VCoreState.h:68-79：get_skill_level_bonus 按 skill1/2/3 命中
     *       技能 id，取核心 level 当加成量；未命中恒 0。</li>
     *   <li>部署文档 ALLFOUR-DEPLOY-2026-12-01.md:12：从 192 导入 400001xxx 强化技能，
     *       核心+5 在 Player::get_skilllevel 叠加 VCoreState bonus。</li>
     *   <li>197 权威 VCore.img.xml/CoreData 的 connectSkill 全为 400001xxx（无 400011xxx），
     *       本端为核心+5可见性做语义转接：核心 skill1 直接填玩家实际技能 id；
     *       这不是 197 原版 vcoreid↔connectSkill 映射（显式标注，避免误认为原生移植）。</li>
     * </ul>
     * 复用现有 VCoreDAO.saveAll(:159) 单事务写入，不改表结构、不新增 SQL 文件以外的 DDL。
     *
     * @param characterId 角色 id
     * @param learnedSkillIds 该角色已学且等级>0 的主动技能 id（由调用方从 Character.getSkills() 提取）
     * @return 本次新赋予的核心数量；0 表示已存在核心或无符合条件的技能
     */
    public static int ensureInitialCores(int characterId, Collection<Integer> learnedSkillIds) {
        if (!loadOnce(characterId)) {
            return 0;
        }
        if (learnedSkillIds == null || learnedSkillIds.isEmpty()) {
            return 0;
        }
        Set<Integer> covered = new HashSet<>();
        for (VCoreSkillEntry e : getCores(characterId)) {
            covered.add(e.getSkill1());
            covered.add(e.getSkill2());
            covered.add(e.getSkill3());
        }
        List<VCoreSkillEntry> all = new ArrayList<>(getCores(characterId));
        int addedCount = 0;
        for (int skillId : learnedSkillIds) {
            if (skillId <= 0 || covered.contains(skillId)) {
                continue;
            }
            // 第三批修复：vcoreid 不得直接用 400011xxx（getType()=vcoreid/10000000-1 会溢出为 39）。
            // 改为合法技能核编号 10000000 + (skillId % CORE_ID_MODULUS)，保证 getType()==0；
            // 强化核 20000000+... → 1，特殊核 30000000+... → 2。
            int vcoreId = SKILL_CORE_ID_BASE + (skillId % CORE_ID_MODULUS);
            all.add(new VCoreSkillEntry(vcoreId, INITIAL_CORE_LEVEL, 0,
                    skillId, 0, 0, -1L, 2, -1, 0));
            covered.add(skillId);
            addedCount++;
        }
        if (addedCount == 0) {
            return 0;
        }
        if (!VCoreDAO.saveAll(characterId, all, getFragments(characterId), getSlotExtend(characterId))) {
            return 0;
        }
        CACHE.put(characterId, all);
        log.info("[V核心] 初始核心补齐完成 cid={} added={} total={} level={}",
                characterId, addedCount, all.size(), INITIAL_CORE_LEVEL);
        return addedCount;
    }

    /** 合法 V 核心模板编号生成：type=0/1/2 分别对应技能核/强化核/特殊核。 */
    public static int makeCoreId(int type, int ordinal) {
        int base = switch (type) {
            case TYPE_SKILL -> SKILL_CORE_ID_BASE;
            case TYPE_ENCHANT -> ENCHANT_CORE_ID_BASE;
            default -> SPECIAL_CORE_ID_BASE;
        };
        return base + Math.floorMod(ordinal, CORE_ID_MODULUS);
    }

    /** 清空指定角色缓存（测试/掉线清理用）。 */
    public static void clear(int... characterIds) {
        for (int characterId : characterIds) {
            VCoreSpecial.clear(characterId);
            CACHE.remove(characterId);
            FRAGMENTS.remove(characterId);
            SLOT_EXTEND.remove(characterId);
            MATRIX_POINTS_SPENT.remove(characterId);
            LOADED.remove(characterId);
            V_POINTS.remove(characterId);
            CATALOG.remove(characterId);
        }
    }
}
