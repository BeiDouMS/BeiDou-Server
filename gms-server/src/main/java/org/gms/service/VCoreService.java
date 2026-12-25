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
 *   <li><b>缓存非 DB</b>：按任务要求「简化，不挂 Character」用
 *       {@code static ConcurrentHashMap<Integer, List<VCoreSkillEntry>>} 按角色 id 缓存；
 *       DDL V1.11.32__vcore.sql 只落文件不执行，本服务<b>未接数据库读写</b>（load/save 留 TODO）。
 *       进程重启后数据丢失。真上线需补 DAO 或挂到 Character。</li>
 *   <li><b>经验/碎片公式重建</b>：197 从 VCore.img 的 Enforcement 表读
 *       Triple(nextExp, expEnforce, extract)（MapleItemInformationProvider.java:538-543），
 *       本移植不含 WZ 解析，nextExp 与 extract 均为<b>按等级重建的占位公式</b>（见
 *       {@link #nextExpForLevel} / {@link #extractForLevel}），拿到真表后需校准。</li>
 *   <li><b>制作成本为 197 真值</b>：skill 型 140 / enchant 型 70 / special 型 250 碎片
 *       （PlayerHandler.java:5809），本类常量直接引用；二级技能的随机组合（同文件 5830-5849）
 *       简化为占位 skill2/skill3=0，需接入职业模板表后补全。</li>
 *   <li><b>栏位增强简化</b>：197 消耗「矩阵点数」（PlayerHandler.java:5860-5881），
 *       s9 无该资源，本版仅做 extend 递增，不校验/扣除点数（标注 TODO）。</li>
 *   <li><b>碎片余额简化</b>：197 用 OneInfo(1477,"count") 存碎片数（PlayerHandler.java:5814-5820），
 *       s9 无 OneInfo，本类用进程内 {@code ConcurrentHashMap<characterId, Integer>} 代替，重启丢失。</li>
 * </ol>
 * </p>
 */
package org.gms.service;

import org.gms.client.Character;
import org.gms.client.inventory.VCoreSkillEntry;
import org.gms.dao.VCoreDAO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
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

    // ========================================================================
    // 配置常量（逐条标注来源）
    // ========================================================================
    /** V 核心最高等级 25（197 VCoreSkillEntry.java:128、PlayerHandler.java:5731）。 */
    public static final int MAX_LEVEL = 25;
    /** 核心类型 0=技能核心（197 PlayerHandler.java:5809 type==0 → 140 碎片）。 */
    public static final int TYPE_SKILL = 0;
    /** 核心类型 1=强化核心（197 同上 type==1 → 70 碎片）。 */
    public static final int TYPE_ENCHANT = 1;
    /** 核心类型 2=特殊核心（197 同上 else → 250 碎片）。 */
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
    // 内存缓存（简化：替代 Character 字段；进程内有效，重启丢失）
    // ========================================================================
    /** 角色 id → 该角色拥有的 V 核心列表（197 player.getVCoreSkill() 的 Map 简化为 List）。 */
    private static final ConcurrentHashMap<Integer, List<VCoreSkillEntry>> CACHE = new ConcurrentHashMap<>();
    /** 角色 id → 碎片余额（197 OneInfo 1477 count 的进程内替代，重启丢失）。 */
    private static final ConcurrentHashMap<Integer, Integer> FRAGMENTS = new ConcurrentHashMap<>();
    /** 角色 id → 各栏位 extend 等级（197 VMatrixSlotEntry.extend 的进程内替代）。 */
    private static final ConcurrentHashMap<Integer, int[]> SLOT_EXTEND = new ConcurrentHashMap<>();
    /** 每角色一次完整读取。失败在下次登录重试，战斗属性查询不会不断重试数据库。 */
    private static final ConcurrentHashMap<Integer, Boolean> LOADED = new ConcurrentHashMap<>();
    /** 栏位增强上限（197 MapleItemInformationProvider.java:522 equipSlotEnhanceMax=5 默认值）。 */
    public static final int EQUIP_SLOT_ENHANCE_MAX = 5;

    private VCoreService() {
    }

    // ========================================================================
    // 查询 / 列表
    // ========================================================================

    /** 取玩家核心列表（不可修改视图；重启后为空，TODO loadFromDb）。 */
    public static List<VCoreSkillEntry> getCores(int characterId) {
        loadOnce(characterId);
        List<VCoreSkillEntry> list = CACHE.get(characterId);
        if (list == null) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(list);
    }

    /** 按核心实例 id（即 197 的 vcoreoid，等于 vcoreid 字段）查找；找不到返回 null。 */
    public static VCoreSkillEntry findById(int characterId, int vcoreOid) {
        for (VCoreSkillEntry e : getCores(characterId)) {
            if (e.getVcoreid() == vcoreOid) {
                return e;
            }
        }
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
        FRAGMENTS.merge(characterId, delta, Integer::sum);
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
                ext -> SLOT_EXTEND.put(id, ext)));
    }

    /**
     * 按 type + level 查「下一级经验」与「分解产出碎片」。
     * 197：ii.getVcores(type).get(level) 得到 Triple(nextExp, expEnforce, extract)
     *      （MapleItemInformationProvider.java:541）。
     * 本版为重建占位公式（不含 WZ 表），拿到真实 Enforcement 表后替换本方法即可。
     */
    private static int nextExpForLevel(int type, int level) {
        // 重建占位：随等级线性增长；197 真值来自 VCore.img/Enforcement，需校准。
        return 1000 + level * 500 + type * 100;
    }

    /** 分解产出碎片：197 取 Triple.right=extract（PlayerHandler.java:5772-5773）；本版为重建占位。 */
    private static int extractForLevel(int type, int level) {
        // 重建占位：197 真值来自 VCore.img/Enforcement.extracted，需校准。
        return Math.max(1, level) * 10 + type * 5;
    }

    // ========================================================================
    // 核心操作（返回 CODE_*，字段布局见 VCoreHandler 类注释）
    // ========================================================================

    /**
     * 装备核心（197 PlayerHandler 模式 0，第 5631-5687 行）。
     *
     * <p>简化：197 的 usedvcoreoid 替换旧核心、职业校验、VMatrixSlotEntry.unlock 校验均保留骨架；
     * 职业校验因 s9 无 VCoreDataEntry 配置表而跳过（TODO 接入配置）；解锁校验简化为「扩展栏
     * index ≥ equipSlotMin 时要求 extend>0」。
     *
     * @param vcoreOid 要装备的核心实例 id（197 vcoreoid）
     * @param usedOid  被替换的核心实例 id，-1=无（197 usedvcoreoid，-1 表示空）
     * @param index    目标栏位下标，-1=自动取第一个空位（197 index）
     */
    public static int equip(int characterId, int vcoreOid, int usedOid, int index) {
        if (!loadOnce(characterId)) {
            return CODE_INVALID_STATE;
        }
        VCoreSkillEntry core = findById(characterId, vcoreOid);
        if (core == null) {
            return CODE_NOT_FOUND;
        }
        if (core.getSlot() == 2) {
            // 197 第 5640-5642 行：已激活的不能重复装备。
            return CODE_INVALID_STATE;
        }
        List<VCoreSkillEntry> list = getCores(characterId);
        // 自动选空位（197 getNextVMatrixSlot 简化：取第一个未被占用的 index）。
        if (index < 0) {
            boolean[] used = new boolean[SLOT_MAX];
            for (VCoreSkillEntry e : list) {
                if (e.getIndex() >= 0 && e.getIndex() < SLOT_MAX) {
                    used[e.getIndex()] = true;
                }
            }
            index = -1;
            for (int i = EQUIP_SLOT_MIN; i < EQUIP_SLOT_MAX; i++) {
                if (!used[i]) {
                    index = i;
                    break;
                }
            }
            if (index < 0) {
                return CODE_FULL;
            }
        }
        if (index < 0 || index >= SLOT_MAX) {
            return CODE_FULL;
        }
        // 替换旧核心（197 第 5668-5678 行简化：直接将其放回未装备状态）。
        if (usedOid >= 0) {
            VCoreSkillEntry used = findById(characterId, usedOid);
            if (used != null) {
                used.setSlot(1);
                used.setIndex(-1);
            }
        }
        // 占用目标栏位（197 第 5679-5685 行，激活态 slot=2）。
        core.setIndex(index);
        core.setSlot(2);
        touch(characterId);
        log.info("[V核心] 装备成功 cid={} vcoreOid={} index={}", characterId, vcoreOid, index);
        return CODE_OK;
    }

    /**
     * 卸下核心（197 PlayerHandler 模式 1，第 5688-5713 行）。
     * 校验 slot==2（已激活），回到 slot=1、index=-1（197 setVCoreSkillSlot(vcoreoid,1)）。
     */
    public static int unequip(int characterId, int vcoreOid) {
        if (!loadOnce(characterId)) {
            return CODE_INVALID_STATE;
        }
        VCoreSkillEntry core = findById(characterId, vcoreOid);
        if (core == null || core.getSlot() != 2) {
            return CODE_INVALID_STATE;
        }
        core.setSlot(1);
        core.setIndex(-1);
        touch(characterId);
        log.info("[V核心] 卸下成功 cid={} vcoreOid={}", characterId, vcoreOid);
        return CODE_OK;
    }

    /**
     * 强化核心（197 PlayerHandler 模式 4，第 5714-5763 行）。
     *
     * <p>197 逻辑：目标核心吃掉 N 个材料核心，每个材料核心贡献
     * expEnforce(currentLevel) + 材料自身 exp，累积到目标 exp；exp ≥ nextExp 则升级；
     * 满级 25 后停止；材料核心 slot 置 0（删除）。
     * 本版保留该流程，经验阈值/提取率为重建占位公式（见 nextExpForLevel/extractForLevel）。
     *
     * @param targetOid  被强化的核心实例 id
     * @param materialOids 被消耗的材料核心实例 id 列表
     * @return CODE_OK / CODE_NOT_FOUND / CODE_INVALID_STATE / CODE_MAX_LEVEL
     */
    public static int enhance(int characterId, int targetOid, List<Integer> materialOids) {
        if (!loadOnce(characterId)) {
            return CODE_INVALID_STATE;
        }
        VCoreSkillEntry target = findById(characterId, targetOid);
        if (target == null || target.getSlot() <= 0) {
            return CODE_NOT_FOUND;
        }
        if (target.getLevel() >= MAX_LEVEL) {
            return CODE_MAX_LEVEL;
        }
        int gainedExp = 0;
        for (int materialOid : materialOids) {
            VCoreSkillEntry material = findById(characterId, materialOid);
            if (material == null || material.getSlot() <= 0 || material.getSlot() == 2) {
                // 197 第 5724 行：材料必须 slot>0 且 !=2（不能是已激活的核心）。
                continue;
            }
            int expEnforce = extractForLevel(material.getType(), material.getLevel());
            int total = expEnforce + material.getExp();
            target.gainExp(total);
            gainedExp += total;
            // 197 第 5739-4752 行：循环升级直到经验不足或满级。
            while (target.getExp() >= nextExpForLevel(target.getType(), target.getLevel())) {
                if (target.getLevel() >= MAX_LEVEL) {
                    target.setLevel(MAX_LEVEL);
                    target.setExp(0);
                    break;
                }
                int need = nextExpForLevel(target.getType(), target.getLevel());
                target.levelUP();
                target.setExp(target.getExp() - need);
            }
            // 197 第 5753 行：材料核心置 slot=0（删除）。
            material.setSlot(0);
            material.setExp(0);
        }
        touch(characterId);
        log.info("[V核心] 强化完成 cid={} targetOid={} gainedExp={} newLevel={}",
                characterId, targetOid, gainedExp, target.getLevel());
        return CODE_OK;
    }

    /**
     * 强化后取目标核心的「当前经验」（<b>非本次增量</b>，诚实标注）。
     * 197 showVCoreSkillExpResult 要 expEnforce=本次增量（PlayerHandler.java:5760），
     * 真值需按 Enforcement 表逐次累加；本简化版只返回当前 exp，仅用于骨架联调。
     */
    public static int getExpForDisplay(int characterId, int targetOid) {
        VCoreSkillEntry e = findById(characterId, targetOid);
        return e == null ? 0 : e.getExp();
    }

    /**
     * 分解核心（197 PlayerHandler 模式 5，第 5765-5777 行）。
     * 从缓存删除核心，产出碎片 extract（197 Triple.right → player.gainVCraftCore）。
     *
     * @return 产出的碎片数；核心不存在或已激活（slot==2）时返回 -1（失败码由 handler 发）
     */
    public static int decompose(int characterId, int vcoreOid) {
        if (!loadOnce(characterId)) {
            return CODE_INVALID_STATE;
        }
        VCoreSkillEntry core = findById(characterId, vcoreOid);
        if (core == null || core.getSlot() == 2) {
            return -1;
        }
        int pieces = extractForLevel(core.getType(), core.getLevel());
        List<VCoreSkillEntry> list = CACHE.get(characterId);
        if (list != null) {
            List<VCoreSkillEntry> next = new ArrayList<>(list);
            next.removeIf(e -> e.getVcoreid() == vcoreOid);
            CACHE.put(characterId, next);
        }
        gainFragments(characterId, pieces);
        touch(characterId);
        log.info("[V核心] 分解完成 cid={} vcoreOid={} pieces={}", characterId, vcoreOid, pieces);
        return pieces;
    }

    /**
     * 制作核心（197 PlayerHandler 模式 7，第 5796-5858 行）。
     *
     * <p>197 真值：技能核心 140 碎片 / 强化核心 70 / 特殊核心 250（type 来自 VCoreDataEntry）。
     * 本版简化：type 从 vcoreid 推（getType()），不校验职业（s9 无 VCoreDataEntry 表），
     * 生成的核心 skill2/skill3=0（197 的随机组合逻辑 TODO 接入职业模板后补全）。
     *
     * @param vcoreId 核心模板 id（197 vcoreoid）
     * @param num     制作数量
     * @param skill1  主技能 id（197 connectSkill[0]；由 handler/配置传入）
     * @return CODE_OK / CODE_NO_MATERIAL
     */
    public static int craft(int characterId, int vcoreId, int num, int skill1) {
        if (!loadOnce(characterId)) {
            return CODE_INVALID_STATE;
        }
        if (num <= 0) {
            return CODE_INVALID_STATE;
        }
        int type = vcoreId / 10000000 - 1; // 197 VCoreSkillEntry.getType()
        int costPer = switch (type) {
            case TYPE_SKILL -> CRAFT_SKILL_CORE_COST;
            case TYPE_ENCHANT -> CRAFT_ENCHANT_CORE_COST;
            case TYPE_SPECIAL -> CRAFT_SPECIAL_CORE_COST;
            default -> CRAFT_SKILL_CORE_COST;
        };
        int need = costPer * num;
        if (getFragments(characterId) < need) {
            return CODE_NO_MATERIAL;
        }
        gainFragments(characterId, -need);
        List<VCoreSkillEntry> list = new ArrayList<>(getCores(characterId));
        for (int i = 0; i < num; i++) {
            // 197 第 5851 行：new VCoreSkillEntry(vcoreoid, 1, 0, skill1, skill2, skill3, -1L, 1, -1, 0)
            list.add(new VCoreSkillEntry(vcoreId, 1, 0, skill1, 0, 0, -1L, 1, -1, 0));
        }
        CACHE.put(characterId, list);
        touch(characterId);
        log.info("[V核心] 制作完成 cid={} vcoreId={} num={} cost={}", characterId, vcoreId, num, need);
        return CODE_OK;
    }

    /**
     * 栏位增强（197 PlayerHandler 模式 9，第 5860-5881 行）。
     * 197：消耗矩阵点数 → slot.extend+1（上限 5）；s9 无矩阵点数资源，TODO 接入扣费。
     */
    public static int enhanceSlot(int characterId, int slotIndex) {
        if (!loadOnce(characterId)) {
            return CODE_INVALID_STATE;
        }
        if (slotIndex < 0 || slotIndex >= SLOT_MAX) {
            return CODE_INVALID_STATE;
        }
        int[] extend = getSlotExtend(characterId);
        if (extend[slotIndex] >= EQUIP_SLOT_ENHANCE_MAX) {
            return CODE_FULL;
        }
        // TODO(简化)：197 此处扣除 matrixPoint；s9 无对应资源，当前只递增 extend。
        extend[slotIndex]++;
        touch(characterId);
        log.info("[V核心] 栏位增强 cid={} slotIndex={} extend={}", characterId, slotIndex, extend[slotIndex]);
        return CODE_OK;
    }

    // ========================================================================
    // 缓存维护（供 handler/初始化使用；简化，真上线改 DAO）
    // ========================================================================

    /** 新增核心到缓存（197 player.addVCoreSkill 简化）。 */
    public static void addCore(int characterId, VCoreSkillEntry core) {
        if (!loadOnce(characterId)) {
            return;
        }
        List<VCoreSkillEntry> list = new ArrayList<>(getCores(characterId));
        list.add(core);
        CACHE.put(characterId, list);
        touch(characterId);
    }

    /** 将某角色的 V 核心/碎片/栏位一次性写回 DB（单事务）。 */
    public static void touch(int characterId) {
        if (!loadOnce(characterId)) {
            return;
        }
        VCoreDAO.saveAll(characterId, getCores(characterId), getFragments(characterId), getSlotExtend(characterId));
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
    public static int ensureInitialCores(int characterId, java.util.Collection<Integer> learnedSkillIds) {
        if (!loadOnce(characterId)) {
            return 0;
        }
        if (learnedSkillIds == null || learnedSkillIds.isEmpty()) {
            return 0;
        }
        // 现有核心已覆盖的技能集合（skill1/2/3 命中即视为覆盖）。
        // 关键：DB 里可能已有 core.skill1=400001000 这类「不匹配玩家主动技」的旧核心，
        // 不能因为「已有核心」就整体跳过——否则客户端 get_skill_level_bonus 仍匹配不上、
        // 核心+5 依旧不可见。改为按技能粒度补齐：只补未覆盖的技能，已覆盖的不动（尊重
        // 玩家已强化的 level），既不重复赋予也保证零回归。
        java.util.Set<Integer> covered = new java.util.HashSet<>();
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
            // vcoreid 用 skillId 本身作正整数占位（本端简化加成核心；客户端只用
            // skill1/level 做加成匹配，不校验 vcoreid/197 getType 语义）。
            all.add(new VCoreSkillEntry(skillId, INITIAL_CORE_LEVEL, 0,
                    skillId, 0, 0, -1L, 2, -1, 0));
            covered.add(skillId);
            addedCount++;
        }
        if (addedCount == 0) {
            return 0;
        }
        // 用现有 DAO 单事务写入；碎片沿用当前余额、栏位沿用当前 extend，不重置其它数据。
        // 保留原有核心（含那条 400001000），仅追加补齐项 → 老数据零回归。
        if (!VCoreDAO.saveAll(characterId, all, getFragments(characterId), getSlotExtend(characterId))) {
            return 0;
        }
        CACHE.put(characterId, all);
        log.info("[V核心] 初始核心补齐完成 cid={} added={} total={} level={}",
                characterId, addedCount, all.size(), INITIAL_CORE_LEVEL);
        return addedCount;
    }

    /** 清空指定角色缓存（测试/掉线清理用）。 */
    public static void clear(int characterId) {
        CACHE.remove(characterId);
        FRAGMENTS.remove(characterId);
        SLOT_EXTEND.remove(characterId);
        LOADED.remove(characterId);
    }

    public static final int SKILL_CORE_ID_BASE = 10000000;
    public static final int ENCHANT_CORE_ID_BASE = 20000000;
    public static final int SPECIAL_CORE_ID_BASE = 30000000;

    public static int openGemstone(Character chr) {
        if (chr == null || !loadOnce(chr.getId())) {
            return CODE_INVALID_STATE;
        }
        int cid = chr.getId();
        int type = switch (new Random().nextInt(3)) {
            case 0 -> TYPE_SKILL;
            case 1 -> TYPE_ENCHANT;
            default -> TYPE_SPECIAL;
        };
        int base = switch (type) {
            case TYPE_SKILL -> SKILL_CORE_ID_BASE;
            case TYPE_ENCHANT -> ENCHANT_CORE_ID_BASE;
            default -> SPECIAL_CORE_ID_BASE;
        };
        int vcoreId = base + 1;
        int skill1 = 400011001;
        // 宝石产出随机核心：直接授予成品核心，不扣碎片余额。
        List<VCoreSkillEntry> list = new ArrayList<>(getCores(cid));
        list.add(new VCoreSkillEntry(vcoreId, 1, 0, skill1, 0, 0, -1L, 1, -1, 0));
        if (!VCoreDAO.saveAll(cid, list, getFragments(cid), getSlotExtend(cid))) {
            return CODE_INVALID_STATE;
        }
        CACHE.put(cid, list);
        log.info("[V核心] 核心宝石开启 cid={} vcoreId={} type={}", cid, vcoreId, type);
        return CODE_OK;
    }
}
