/*
 * EnhanceHandler — 强化族通用 handler（UI_004 强化族移植，2026-11-21；14..20 真实逻辑 2026-11-22）。
 *
 * Wire 契约（自造协议，字段顺序见
 *   docs/features/ui004-enhancement-ui-port-2026-11/CONTRACT.md）：
 *   C→S 0x371D ENHANCE_ACTION : byte action, short cashSlot, int cashId,
 *                                short equipSlot, short matSlot, byte mode
 *   S→C 0x371E ENHANCE_RESULT : PacketCreator.sendEnhanceResult(...) 统一构造
 *
 * action 族 id（CONTRACT.md §族 id 表）：
 *   1..9  魔方族（红/黑/白金/附加/白附加/通用神奇/超级/六角/10 周年）
 *   10/11 金锤 / 白金锤（equip.setVicious +1、setUpgradeSlots +1）
 *   12/13 潜能印章 / 附加印章（<3 条时写下一个 potential 槽）
 *   14..20 石净化/炼金/协同/卷轴协同/罐/MasterPiece/Soul —— 真实逻辑见 applyStonePurify 等，
 *          概率/奖池/权重全部来自 EnhanceConfig7（社区/跨版本初值，非 CMS192 官方）。
 *
 * mode：0=普通执行，黑/白附加魔方仅 1=支付生成候选、2=接受已付候选；matSlot 为该候选流水。
 * 概率与数值全部来自 EnhanceConfig / EnhanceConfig7（非 192 实测，可单点改）。
 * DB 持久化照抄 CashOperationHandler action 0x40 的 DB 全量回写模式
 * （ItemFactory.INVENTORY.saveItems 传全物品，否则其它物品会被删除）。
 *
 * 客户端同步要点：客户端 Equip 字段 private 且无 setter，ENHANCE_RESULT 里的数值仅作
 * UI 刷新/动画提示；改后装备数值必须通过 modifyInventory + forceUpdateItem（内部走
 * PacketCreator.addItemInfo，客户端 ItemParser.add_equip 重建 Equip）才能显示到 tooltip/装备栏。
 *
 * 14..20 背包类族的共同约定（CONTRACT-7 §同步与回包）：
 *   - 这些族多数不需要 equip；消耗/产出统一走 c.getAbstractPlayerInteraction().gainItem(id, ±qty, false)。
 *     已核实 gainItem 负数分支（AbstractPlayerInteraction.java:664-666）调用
 *     InventoryManipulator.removeById(..., true, false) → removeFromSlot → announceModifyInventory
 *     → c.sendPacket(modifyInventory(...))，即“背包增删由 gainItem 自身发包”，无需再手发包。
 *   - 执行成功后统一 persistInventory(chr, action) 做 DB 全量回写（无 equip 也要落库）。
 *   - 所有失败分支 result=0，先校验全部材料再动手，绝不消耗任何道具。
 */
package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.PotionJar;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.server.ItemInformationProvider;
import org.gms.server.SoulRules;
import org.gms.server.SoulWeaponService;
import org.gms.server.StatEffect;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 强化族通用请求 handler。
 *
 * <p>日志级别：入口/分支决策/成功里程碑/失败原因用 INFO；异常栈用 ERROR。
 * 本类不保留调试期 DBG 日志。</p>
 */
public final class EnhanceHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(EnhanceHandler.class);

    // -------------------------------------------------------------------------
    // action 族 id 常量（与 CONTRACT.md §族 id 表一一对应）。
    // -------------------------------------------------------------------------
    private static final byte CUBE_RED = 1;
    private static final byte CUBE_BLACK = 2;
    private static final byte CUBE_PLATINUM = 3;
    private static final byte CUBE_ADDITIONAL = 4;
    private static final byte CUBE_WHITE = 5;
    private static final byte CUBE_MIRACLE = 6;
    private static final byte CUBE_HYPER = 7;
    private static final byte CUBE_HEXA = 8;
    private static final byte CUBE_10TH = 9;
    private static final byte HAMMER_GOLD = 10;
    private static final byte HAMMER_WHITE = 11;
    private static final byte POTENTIAL_STAMP = 12;
    private static final byte ADDITIONAL_STAMP = 13;
    // 14..20 真实逻辑族（CONTRACT-7；配置在 EnhanceConfig7）。
    private static final byte STONE_PURIFY = 14;
    private static final byte JEWEL_CRAFT = 15;
    private static final byte SYNERGY = 16;
    private static final byte SCROLL_SYNERGY = 17;
    private static final byte ITEM_POT = 18;
    private static final byte MASTERPIECE = 19;
    private static final byte SOUL_COLLECTOR = 20;
    // 21 星之力强化（197 ItemScrollHandler.java:600-709 移植，2026-11-25）。
    // 复用 EnhanceActionPacket：cashId=星星道具(4001839)，matSlot=statMode(0普通/1抓星星/2防爆/3两者)。
    private static final byte STAR_FORCE = 21;
    // 22 涅槃火焰/火花（197 NirvanaFlame + nflame.properties 移植，2026-11-25）。
    // 复用 EnhanceActionPacket：cashId=火焰道具(5064501/5064502)，matSlot=品质上限(0=默认)。
    private static final byte FLAME = 22;

    // mode（CONTRACT.md §C→S 请求包）。
    private static final byte MODE_EXECUTE = 0;
    private static final byte MODE_PREVIEW = 1;
    private static final byte MODE_APPLY_PREVIEW = 2;

    // result 结果码（CONTRACT.md §S→C 回包）。
    private static final byte RESULT_FAIL = 0;
    private static final byte RESULT_SUCCESS = 1;

    // 概率/奖池/阈值全部走 EnhanceConfig7，禁止在此硬编码数值。

    // 每个角色背包只保留最近一次已付款的候选，弱键避免角色退出后持有整个背包。
    record CubeKey(byte action, short equipSlot, short cashSlot, int cashId, short token) {}
    private record CubePreview(CubeKey key, Equip target, CubeState before, EquipSnapshot candidate) {}
    record CubeState(int p1, int p2, int p3, int a1, int a2, int a3, int grade, int additionalGrade,
                             int optionLevel, int additionalLevel, int stars, int slots, int level, int hammers,
                             int spark, int soul, int flag, long expiration) {
        static CubeState of(Equip e) {
            return new CubeState(e.getPotential1(), e.getPotential2(), e.getPotential3(),
                    e.getBonusPotential1(), e.getBonusPotential2(), e.getBonusPotential3(),
                    e.getPotState(), e.getAddState(), e.getPotOptionLevel(), e.getAddOptionLevel(),
                    e.getStarForce(), e.getUpgradeSlots(), e.getLevel(), e.getVicious(),
                    e.getSpark(), e.getSoul(), e.getFlag(), e.getExpiration());
        }
    }
    private static final Map<Inventory, CubePreview> PREVIEW_CACHE = Collections.synchronizedMap(new WeakHashMap<>());
    // 同一背包保留最近 64 笔已付款的凭据，接受或取消候选后迟到的重复请求也不能再次扣款。
    // 和 PREVIEW_CACHE 一样只在装备背包锁内读写，弱键的值不引用背包或角色。
    private static final Map<Inventory, java.util.ArrayDeque<CubeKey>> PAID_CUBES =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** 主/附加潜能合法魔方 action 白名单（严格隔离写入字段）。 */
    private static final Set<Byte> MAIN_CUBE_ACTIONS = Set.of(
            CUBE_RED, CUBE_BLACK, CUBE_PLATINUM, CUBE_MIRACLE, CUBE_HYPER, CUBE_HEXA, CUBE_10TH);

    /** 共享随机源（14..20 族的奖池/概率抽取；魔方族沿用其局部 Random，互不干扰）。 */
    private static final Random RANDOM = new Random();

    @Override
    public void handlePacket(InPacket p, Client c) {
        final Character chr = c.getPlayer();
        if (chr == null || p.available() < 12) {
            // 包长不足（至少 1+2+4+2+2+1=12 字节）直接丢弃，避免半包读到野值。
            log.info("[Enhance] rejected: invalid packet or null player (available={})", p.available());
            c.enableActions();
            return;
        }

        // ---- 严格按 CONTRACT.md 顺序读 C→S 请求包 ----
        final byte action = p.readByte();
        final short cashSlot = p.readShort();
        final int cashId = p.readInt();
        final short equipSlot = p.readShort();
        final short matSlot = p.readShort();
        final byte mode = p.readByte();
        CubeKey quoteKey = action == CubeBilling.ACTION ? new CubeKey(mode, equipSlot, cashSlot, cashId, matSlot) : null;

        if (!c.tryacquireClient()) {
            // 客户端并发锁未拿到：不处理，避免重复消耗。
            log.info("[Enhance] rejected: client busy, action={} player={}", action & 0xFF, chr.getName());
            if (SpecialItemUse.accepts(action)) SpecialItemUse.reject(c, action, matSlot);
            else if (quoteKey != null) c.sendPacket(CubeBilling.packet(quoteKey, null));
            else if (action == BlackFlameUse.ACTION) BlackFlameUse.reject(c, equipSlot, matSlot, mode);
            else if (action != PotionJar.ACTION) sendResult(c, action, RESULT_FAIL, equipSlot, emptySnapshot(), cashId);
            c.enableActions();
            return;
        }

        try {
            // 独立药剂罐操作，不进入旧的 ITEM_POT 喝药、装备同步或逐瓶全背包持久化。
            if (action == PotionJar.ACTION) {
                chr.getPotionJar().request(chr, p, cashSlot, cashId, equipSlot, matSlot, mode);
                return;
            }
            if (c.getPlayer() != chr || !chr.isAlive()) {
                if (SpecialItemUse.accepts(action)) SpecialItemUse.reject(c, action, matSlot);
                else if (quoteKey != null) c.sendPacket(CubeBilling.packet(quoteKey, null));
                else if (action == BlackFlameUse.ACTION) BlackFlameUse.reject(c, equipSlot, matSlot, mode);
                else sendResult(c, action, RESULT_FAIL, equipSlot, emptySnapshot(), cashId);
                return;
            }
            if (SpecialItemUse.accepts(action)) {
                SpecialItemUse.handle(c, chr, p, action, cashSlot, cashId, equipSlot, matSlot, mode);
                return;
            }
            if (quoteKey != null) {
                if (p.available() == 0) CubeBilling.handle(c, chr, quoteKey);
                else c.sendPacket(CubeBilling.packet(quoteKey, null));
                return;
            }
            if (action == BlackFlameUse.ACTION) {
                BlackFlameUse.handle(c, chr, cashSlot, cashId, equipSlot, matSlot, mode);
                return;
            }
            // 必须先拦截，星之力会在自身分支直接扣费，协同卷轴旧实现会自动选取前两张。
            if (action == SOUL_COLLECTOR && (mode == 3 || mode == 4) && cashSlot == 0 && cashId == 0
                    && equipSlot == -11 && matSlot == 0 && p.available() == 0) {
                if (mode == 4) chr.soulActive().use(chr);
                SoulRequest.status(chr);
                return;
            }
            if (!modeAllowed(action, mode)) {
                sendResult(c, action, RESULT_FAIL, equipSlot, emptySnapshot(), cashId);
                return;
            }
            final boolean preview = (mode == MODE_PREVIEW);
            // 14..20 为背包类族：消耗/产出由各族方法自行精确处理（含无 equip 场景）。
            final boolean itemFamily = (action >= STONE_PURIFY && action <= SOUL_COLLECTOR);
            // 21 星之力：自身完成材料消耗/装备同步/Profile 刷新，需排除通用消耗与二次同步。
            final boolean starForceFamily = (action == STAR_FORCE);
            // 22 火焰：自身完成消耗/同步，排除通用消耗与二次同步。
            final boolean flameFamily = (action == FLAME);

            final Inventory equipInv = chr.getInventory(InventoryType.EQUIP);
            final Item equipItem = equipSlot != 0 ? equipInv.getItem(equipSlot) : null;
            final Equip equip = equipItem instanceof Equip ? (Equip) equipItem : null;

            // 魔方族、锤、印章需要有效装备；14..20 背包类族允许无装备。
            final boolean needsEquip = (action >= CUBE_RED && action <= ADDITIONAL_STAMP) || starForceFamily || flameFamily;
            if (needsEquip && equip == null) {
                log.info("[Enhance] reject action={} player={}: equip slot {} has no Equip",
                        action & 0xFF, chr.getName(), equipSlot);
                sendResult(c, action, RESULT_FAIL, equipSlot, emptySnapshot(), cashId);
                return;
            }

            log.info("[Enhance] entry action={} mode={} player={} cashSlot={} cashId={} equipSlot={} matSlot={}",
                    action & 0xFF, mode, chr.getName(), cashSlot, cashId, equipSlot, matSlot);

            // 预览值容器：mode=1 时用 preview 快照；mode=0/2 直接改 equip 后从 equip 读回。
            final EquipSnapshot snapshot = equip != null ? EquipSnapshot.of(equip) : new EquipSnapshot();
            byte result = RESULT_FAIL;
            boolean stampMiss = false;
            boolean soulMiss = false;

            if (action >= CUBE_RED && action <= CUBE_10TH) {
                // ---- 魔方族（1..9）：action 与 cashId 双重白名单校验 ----
                CubeKey key = new CubeKey(action, equipSlot, cashSlot, cashId, matSlot);
                if (p.available() == 0 && key.token() > 0) {
                    result = applyCube(key, mode, equipInv, chr.getInventory(InventoryType.CASH), equip,
                            snapshot, c, chr);
                }
            } else if (action == POTENTIAL_STAMP || action == ADDITIONAL_STAMP) {
                if (HighVersionEnhanceItems.action(cashId) == action) {
                    var info = ItemInformationProvider.getInstance();
                    var stats = info.getEquipStats(cashId);
                    int chance = stats == null ? 0 : stats.getOrDefault("success", 0);
                    int req = SoulRules.weaponLevel(equip);
                    byte[] outcome = {0};
                    result = withMaterial(equipInv, equipSlot, equip, chr.getInventory(InventoryType.USE),
                            cashSlot, cashId, stamp -> {
                                outcome[0] = StampUse.apply(equip, cashId, chance, req,
                                        StampUse.eligiblePool(equip, req, action == POTENTIAL_STAMP), new Random());
                                // 已经判定的失败也支付一枚。拒绝的请求不扣道具。
                                return outcome[0] == 0 ? RESULT_FAIL : RESULT_SUCCESS;
                            }, cost -> cost.notifyPlayer(chr));
                    stampMiss = result == RESULT_SUCCESS && outcome[0] == 2;
                }
            } else if (starForceFamily) {
                StarForceHandler.Result sf = StarForceHandler.Result.INVALID;
                equipInv.lockInventory();
                try {
                    if ((matSlot == 0 || matSlot == 2) && equipSlot > 0 && equipInv.getItem(equipSlot) == equip
                            && equip.getPosition() == equipSlot && equip.getQuantity() == 1 && !expired(equip)
                            && SoulRules.weaponLevel(equip) >= 0 && snapshot.starForce == equip.getStarForce()
                            && (matSlot != 2 || StarForceConfig.canSafeguard(snapshot.starForce, snapshot.superior))) {
                        snapshot.safeguard = matSlot == 2;
                        sf = StarForceHandler.apply(c, equip, matSlot);
                    }
                } finally {
                    equipInv.unlockInventory();
                }
                if (sf.protocolType() >= 0) {
                    // 掉星、保星、破坏也已经扣费，均要保存并同步。
                    chr.onEquipMutated(equip);
                    chr.notifyStarForceBalance();
                    chr.forceUpdateItem(equip);
                    persistInventory(chr, action);
                    result = sf == StarForceHandler.Result.FAIL_CURSE ? (byte) 2
                            : sf == StarForceHandler.Result.SUCCESS ? RESULT_SUCCESS : RESULT_FAIL;
                }
                EquipSnapshot starOut = EquipSnapshot.of(equip);
                starOut.safeguard = snapshot.safeguard;
                starOut.attemptStar = snapshot.starForce;
                sendResult(c, action, result, equipSlot, starOut, cashId);
                return;
            } else if (flameFamily) {
                // 火花有消耗栏、现金栏两种，按编号定位栏位，再校验并消耗原槽。
                if (FlameRollHandler.ALLOWED_FLAME_IDS.contains(cashId) && !FlameRollHandler.isChoiceFlame(cashId)) {
                    Inventory items = chr.getInventory(ItemConstants.getInventoryType(cashId));
                    result = withMaterial(equipInv, equipSlot, equip, items, cashSlot, cashId,
                            flame -> FlameRollHandler.roll(equip, cashId) != null ? RESULT_SUCCESS : RESULT_FAIL,
                            cost -> cost.notifyPlayer(chr));
                }
            } else if (itemFamily) {
                // ---- 14..20 真实逻辑族：分发到 7 个私有方法 ----
                // 各族内部先校验全部材料，校验不通过直接 RESULT_FAIL 且不消耗。
                // preview 传入各族，保证预览不消耗、不产出。
                switch (action) {
                    case STONE_PURIFY:
                        result = applyStonePurify(c, chr, cashId, preview);
                        break;
                    case JEWEL_CRAFT:
                        result = applyJewelCraft(c, chr, cashId, matSlot, preview);
                        break;
                    case SYNERGY:
                        result = applySynergy(c, chr, cashId, matSlot, preview);
                        break;
                    case SCROLL_SYNERGY:
                        result = applyScrollSynergy(c, chr, cashId, preview);
                        break;
                    case ITEM_POT:
                        result = applyItemPot(c, chr, cashSlot, cashId, preview);
                        break;
                    case MASTERPIECE:
                        // 铁砧 = cashId，功能件 = equipSlot（equip），外形件 = matSlot（Equip）。
                        result = applyMasterpiece(c, chr, cashId, equip, matSlot, equipSlot, preview);
                        break;
                    case SOUL_COLLECTOR:
                        var soulRequest = SoulRequest.accept(p, c);
                        if (soulRequest != null && soulRequest.matches(equip) && equipSlot > 0 && cashId / 10000 == 259
                                && soulMaterial(cashId) && (matSlot == 0 || matSlot == cashSlot)) {
                            boolean scroll = SoulWeaponService.isSoulScroll(cashId);
                            var template = ItemInformationProvider.getInstance().getEquipStats(cashId);
                            int percent = template == null ? 0 : template.getOrDefault("success", 0);
                            boolean[] miss = {false};
                            result = withMaterial(equipInv, equipSlot, equip, chr.getInventory(InventoryType.USE),
                                    cashSlot, cashId, soul -> {
                                        if (!soulRequest.matches(equip)) return RESULT_FAIL;
                                        if (!scroll) {
                                            if (!ItemInformationProvider.getInstance().itemExists(cashId)) return RESULT_FAIL;
                                            return SoulRules.attach(equip, cashId, RANDOM)
                                                    ? RESULT_SUCCESS : RESULT_FAIL;
                                        }
                                        if (percent < 1 || percent > 100 || equip.getSoulEnchanter() != 0
                                                || !SoulRules.acceptsScroll(cashId, equip.getItemId(),
                                                        SoulRules.weaponLevel(equip), equip.getUpgradeSlots())) return RESULT_FAIL;
                                        miss[0] = RANDOM.nextInt(100) >= percent;
                                        return miss[0] || SoulWeaponService.applyScroll(equip, cashId) == SoulWeaponService.RESULT_OK
                                                ? RESULT_SUCCESS : RESULT_FAIL;
                                    }, cost -> cost.notifyPlayer(chr));
                            soulMiss = result == RESULT_SUCCESS && miss[0];
                            if (result != RESULT_SUCCESS) chr.message(I18nUtil.getMessage(scroll
                                    ? "soul.socket.invalid" : "soul.attach.invalid"));
                        } else {
                            chr.message(I18nUtil.getMessage("soul.apply.invalid"));
                        }
                        break;
                    default:
                        // itemFamily 区间内理论可达不到，防御性处理。
                        log.warn("[Enhance] unhandled item family action={} player={}", action & 0xFF, chr.getName());
                        result = RESULT_FAIL;
                        break;
                }
            } else {
                log.info("[Enhance] reject: unknown action={} player={}", action & 0xFF, chr.getName());
                sendResult(c, action, RESULT_FAIL, equipSlot, snapshot, cashId);
                return;
            }

            // 付费候选也需要保存材料扣减。此时装备尚未变动，不能发重建包改变客户端实例编号。
            if (result == RESULT_SUCCESS) {
                if (!stampMiss && !soulMiss && !preview && equip != null && !starForceFamily && (action <= ADDITIONAL_STAMP
                        || action == SOUL_COLLECTOR || action == FLAME)) {
                    chr.onEquipMutated(equip);
                    chr.forceUpdateItem(equip);
                }
                persistInventory(chr, action);
            }

            // 统一回包：从 equip 读最新值（执行/应用）或用 snapshot（预览）。
            final EquipSnapshot out = (!preview && equip != null) ? EquipSnapshot.of(equip) : snapshot;
            if (action == SOUL_COLLECTOR && result == RESULT_SUCCESS && !soulMiss && equip != null) {
                var opt = SoulRules.option(equip);
                chr.dropMessage(5, opt == null ? I18nUtil.getMessage("soul.socket.success")
                        : I18nUtil.getMessage("soul.attach.success", SoulRequest.describe(opt)));
            }
            if (soulMiss) {
                result = RESULT_FAIL;
                chr.message(I18nUtil.getMessage("soul.socket.miss"));
            }
            if (stampMiss) {
                result = RESULT_FAIL;
                chr.message("刻印失败，已消耗一枚印章，原潜能未变。");
            }
            sendResult(c, action, result, equipSlot, out, cashId);
            log.info("[Enhance] done action={} mode={} result={} player={} equipSlot={}",
                    action & 0xFF, mode, result, chr.getName(), equipSlot);
        } finally {
            c.releaseClient();
            c.enableActions();
        }
    }

    // =========================================================================
    // 14..20 真实逻辑族（CONTRACT-7；所有概率/池/阈值来自 EnhanceConfig7）
    // =========================================================================

    /**
     * 族 14 — 石净化 stonePurify（CONTRACT-7 §族 14）。
     * 输入：cashId=5060023 净化石（CASH 页持有）+ 混沌箱 PURIFY_BOX_ID（背包持有 ≥1）。
     * 校验：两种材料均 ≥1（先校验再动手）；任一不足 → WARN + RESULT_FAIL，不消耗。
     * 逻辑：消耗净化石×1 + 混沌箱×1 → 从 PURIFY_REWARDS 按权重随机 1 件 → gainItem。
     * 一手文本“获得一种”，必出 1 件，故材料足够时恒成功；是否抽到稀有档（PURIFY_RARE_IDS）
     * 仅用于日志语义（回包无独立字段携裁 isRare，客户端按背包刷新体现产出）。
     *
     * @param preview true=预览：只校验材料，不消耗不产出
     */
    private byte applyStonePurify(Client c, Character chr, int cashId, boolean preview) {
        final int stoneId = EnhanceConfig7.PURIFY_STONE_ID;
        final int boxId = EnhanceConfig7.PURIFY_BOX_ID;
        if (cashId != stoneId) {
            log.warn("[Enhance:14] purify reject: cashId={} != stoneId={} player={}", cashId, stoneId, chr.getName());
            return RESULT_FAIL;
        }
        final int stoneCount = chr.getItemQuantity(stoneId, false);
        final int boxCount = chr.getItemQuantity(boxId, false);
        if (stoneCount < 1 || boxCount < 1) {
            log.warn("[Enhance:14] purify reject: insufficient materials stone={} box={} player={}",
                    stoneCount, boxCount, chr.getName());
            return RESULT_FAIL;
        }
        if (preview) {
            return RESULT_SUCCESS;
        }
        // 先扣材料（两种都够，gainItem 负数自带 modifyInventory），再随机产出。
        consumeItem(c, chr, stoneId, 1, (byte) STONE_PURIFY);
        consumeItem(c, chr, boxId, 1, (byte) STONE_PURIFY);
        final int rewardId = rollByWeight(EnhanceConfig7.PURIFY_REWARDS);
        produceItem(c, rewardId, 1, (byte) STONE_PURIFY);
        log.info("[Enhance:14] purify success player={} reward={} rare={}",
                chr.getName(), rewardId, contains(EnhanceConfig7.PURIFY_RARE_IDS, rewardId));
        return RESULT_SUCCESS;
    }

    /**
     * 族 15 — 宝石炼金 jewelCraft（CONTRACT-7 §族 15）。
     * 输入：两枚同级宝石（cashId = 第一枚 itemId；matSlot = 第二枚所在槽，客户端未填时用同种数量兜底）。
     * 校验：JEWEL_ENABLED、cashId 属于 JEWEL_IDS、等级 < S（S 不可再合成）、同种 ≥2。
     * 逻辑：按 JEWEL_RATE[lv] 判定；成功消耗 2 产 1 个高一级；失败消耗 2 返 1 个原级。
     * 概率为社区整理值（C→B 70% / B→A 50% / A→S 30%），非 CMS192 官方。
     */
    private byte applyJewelCraft(Client c, Character chr, int cashId, short matSlot, boolean preview) {
        if (!EnhanceConfig7.JEWEL_ENABLED) {
            log.warn("[Enhance:15] jewel reject: disabled by config player={}", chr.getName());
            return RESULT_FAIL;
        }
        final Integer lv = EnhanceConfig7.JEWEL_LEVEL.get(cashId);
        if (lv == null) {
            log.warn("[Enhance:15] jewel reject: cashId={} not a jewel player={}", cashId, chr.getName());
            return RESULT_FAIL;
        }
        if (lv >= EnhanceConfig7.JEWEL_IDS.length - 1) {
            log.warn("[Enhance:15] jewel reject: top tier (S) cannot craft player={} itemId={}", chr.getName(), cashId);
            return RESULT_FAIL;
        }
        // 校验第二枚：优先 matSlot 指向的 USE/CASH 道具须为同种宝石；否则按同种数量兜底。
        if (!hasSecondMaterial(c, chr, matSlot, cashId, 2)) {
            log.warn("[Enhance:15] jewel reject: need 2 same jewels itemId={} player={}", cashId, chr.getName());
            return RESULT_FAIL;
        }
        if (preview) {
            return RESULT_SUCCESS;
        }
        consumeItem(c, chr, cashId, 2, (byte) JEWEL_CRAFT);
        final boolean success = RANDOM.nextDouble() < EnhanceConfig7.JEWEL_RATE[lv];
        final int resultId = success ? EnhanceConfig7.JEWEL_IDS[lv + 1] : cashId;
        produceItem(c, resultId, 1, (byte) JEWEL_CRAFT);
        log.info("[Enhance:15] jewel {} player={} from={} to={} rate={}",
                success ? "success" : "fail(refund)", chr.getName(), cashId, resultId,
                EnhanceConfig7.JEWEL_RATE[lv]);
        return RESULT_SUCCESS;
    }

    /**
     * 族 16 — 协同机 SynergyMachine（CONTRACT-7 §族 16）。
     * 输入：两件协同消耗品（cashId + matSlot 对应 itemId）属 SYNERGY_RECIPES；2→1，100% 成功，
     * 产物按配方池随机。2048402 默认关闭（SYNERGY_2048402_ENABLED=false）→ result=0 且不消耗。
     * 排除产物类不可再合成（SYNERGY_RESULT_IDS）。
     */
    private byte applySynergy(Client c, Character chr, int cashId, short matSlot, boolean preview) {
        final int[] pool = EnhanceConfig7.SYNERGY_RECIPES.get(cashId);
        if (pool == null || !contains(EnhanceConfig7.SYNERGY_INPUT_IDS, cashId)) {
            log.warn("[Enhance:16] synergy reject: cashId={} not a recipe input player={}", cashId, chr.getName());
            return RESULT_FAIL;
        }
        if (cashId == EnhanceConfig7.SYNERGY_2048402_ID && !EnhanceConfig7.SYNERGY_2048402_ENABLED) {
            log.warn("[Enhance:16] synergy reject: machine {} disabled by config player={}",
                    EnhanceConfig7.SYNERGY_2048402_ID, chr.getName());
            return RESULT_FAIL;
        }
        if (contains(EnhanceConfig7.SYNERGY_RESULT_IDS, cashId)) {
            log.warn("[Enhance:16] synergy reject: result item cannot be re-synthesized player={}", chr.getName());
            return RESULT_FAIL;
        }
        // 两件输入：同种机器道具需持有 ≥2（matSlot 为第二件槽位提示）。
        if (chr.getItemQuantity(cashId, false) < 2 || !hasSecondMaterial(c, chr, matSlot, cashId, 2)) {
            log.warn("[Enhance:16] synergy reject: need 2 of machine itemId={} player={}", cashId, chr.getName());
            return RESULT_FAIL;
        }
        if (preview) {
            return RESULT_SUCCESS;
        }
        consumeItem(c, chr, cashId, 2, (byte) SYNERGY);
        final int rewardId = pool[RANDOM.nextInt(pool.length)];
        produceItem(c, rewardId, 1, (byte) SYNERGY);
        log.info("[Enhance:16] synergy success player={} machine={} reward={}", chr.getName(), cashId, rewardId);
        return RESULT_SUCCESS;
    }

    /**
     * 族 17 — 卷轴协同 ScrollSynergyMachine（CONTRACT-7 §族 17）。
     * 输入：2 张 204 前缀卷轴（USE 页，itemId/100==SCROLL_SYNERGY_PREFIX，且非产物 SCROLL_SYNERGY_RESULT）。
     * 逻辑：消耗 2 → 产出 1 本神秘卷轴书（SCROLL_SYNERGY_RESULT 池随机，100%），产物 untradeable。
     * 产物需设置不可交易 flag，故用 InventoryManipulator.addFromDrop（同样自带 modifyInventory 发包），
     * 而非无法设置 flag 的 gainItem；删除仍统一用 gainItem 负数。
     * 注意：这是“卷轴合成”不是“砸卷”，砸卷走既有 ScrollEquip，不动。
     */
    private byte applyScrollSynergy(Client c, Character chr, int cashId, boolean preview) {
        if (!isScrollInput(cashId)) {
            log.warn("[Enhance:17] scroll synergy reject: cashId={} not a 204 scroll player={}", cashId, chr.getName());
            return RESULT_FAIL;
        }
        // 收集 USE 页所有符合条件的卷轴（含 cashId 本身），总量须 ≥2。
        final List<Item> scrolls = new ArrayList<>();
        for (Item it : chr.getInventory(InventoryType.USE).list()) {
            if (it != null && isScrollInput(it.getItemId())) {
                scrolls.add(it);
            }
        }
        int total = 0;
        for (Item it : scrolls) {
            total += it.getQuantity();
        }
        if (total < 2) {
            log.warn("[Enhance:17] scroll synergy reject: total 204 scrolls={} <2 player={}", total, chr.getName());
            return RESULT_FAIL;
        }
        if (preview) {
            return RESULT_SUCCESS;
        }
        // 先扣 2 张（可能跨槽/跨 itemId，按槽逐个扣，removeFromSlot 自带 modifyInventory）。
        int need = 2;
        for (Item it : scrolls) {
            if (need <= 0) break;
            final int take = Math.min(need, it.getQuantity());
            InventoryManipulator.removeFromSlot(c, InventoryType.USE, it.getPosition(), (short) take, false);
            need -= take;
        }
        log.info("[Enhance:17] scroll synergy consumed player={} scrolls=2 cashId={}", chr.getName(), cashId);
        final int[] pool = EnhanceConfig7.SCROLL_SYNERGY_RESULT;
        final int bookId = pool[RANDOM.nextInt(pool.length)];
        final Item book = new Item(bookId, (short) 0, (short) 1);
        book.setFlag(EnhanceConfig7.SCROLL_SYNERGY_FLAG); // untradeable（CONTRACT-7 §族 17）
        InventoryManipulator.addFromDrop(c, book, true);
        log.info("[Enhance:17] scroll synergy success player={} book={} untradeable=true", chr.getName(), bookId);
        return RESULT_SUCCESS;
    }

    /**
     * 族 18 — 物品罐 itemPot（CONTRACT-7 §族 18）。
     * 输入：cashId 为 HP/MP 药水（POTION_PREFIX=200，200xxxx，USE/CASH 页）。
     * 逻辑：按 POT_HEAL_FACTOR=1.2 折算 StatEffect 的基础 HP/MP 值 → chr.addMPHP 恢复 → 消耗药水×1。
     * 显式预留（诚实边界）：药剂罐容量 / 自动填充 / 时效属客户端 UI 持久状态，s9 玩家无 potionPot
     * 容量字段 → 本版仅落地“拖入药水→回血回蓝 120%”核心效果，容量/填充/时效不实现、不臆造字段。
     */
    private byte applyItemPot(Client c, Character chr, short cashSlot, int cashId, boolean preview) {
        if (!isPotion(cashId)) {
            log.warn("[Enhance:18] itemPot reject: cashId={} not a 200xxxx potion player={}", cashId, chr.getName());
            return RESULT_FAIL;
        }
        final Inventory inv = chr.getInventory(ItemConstants.getInventoryType(cashId));
        // 优先用 cashSlot 精确定位用户拖入的那格药水，找不到再退化为按 itemId 查第一格。
        Item potion = (inv != null && cashSlot > 0) ? inv.getItem(cashSlot) : null;
        if (potion == null || potion.getItemId() != cashId) {
            potion = inv != null ? inv.findById(cashId) : null;
        }
        if (potion == null || potion.getQuantity() < 1) {
            log.warn("[Enhance:18] itemPot reject: potion itemId={} not found player={}", cashId, chr.getName());
            return RESULT_FAIL;
        }
        // 读出药水基础恢复量（StatEffect：固定值 + 最大 HP/MP 百分比）；无 WZ 效果数据时按 0 处理，不崩。
        final StatEffect eff = ItemInformationProvider.getInstance().getItemEffect(cashId);
        final int fixedHp = eff == null ? 0 : eff.getHp();
        final int fixedMp = eff == null ? 0 : eff.getMp();
        final double hpRate = eff == null ? 0 : eff.getHpRate();
        final double mpRate = eff == null ? 0 : eff.getMpRate();
        final int baseHp = fixedHp + (int) (chr.getCurrentMaxHp() * hpRate);
        final int baseMp = fixedMp + (int) (chr.getCurrentMaxMp() * mpRate);
        if (preview) {
            return RESULT_SUCCESS;
        }
        final int healHp = (int) Math.round(baseHp * EnhanceConfig7.POT_HEAL_FACTOR);
        final int healMp = (int) Math.round(baseMp * EnhanceConfig7.POT_HEAL_FACTOR);
        chr.addMPHP(healHp, healMp); // 内部 updateHpMp 会按 0..当前最大 HP/MP 夹取
        consumeItem(c, chr, cashId, 1, (byte) ITEM_POT);
        log.info("[Enhance:18] itemPot success player={} potion={} baseHp={} baseMp={} healHp={} healMp={} factor={}",
                chr.getName(), cashId, baseHp, baseMp, healHp, healMp, EnhanceConfig7.POT_HEAL_FACTOR);
        // 容量/自动填充/时效：s9 无字段 → 显式预留（见方法注释诚实边界）。
        return RESULT_SUCCESS;
    }

    /**
     * 族 19 — 大师作品/神奇铁砧 MasterPiece（CONTRACT-7 §族 19）。
     * 输入：cashId=5062400 铁砧 + equipSlot 功能件（equip）+ matSlot 外形件（Equip）。
     * 校验：铁砧背包 ≥1；功能件/外形件均为 Equip、两件不同槽、同部位白名单
     *       （MASTERPIECE_ALLOWED_PARTS）、同性别或通用、非 Zero 武器。
     *       （s9 的 Equip/ItemInformationProvider 无性别/Zero 标记 API → 这两项按诚实边界显式预留，
     *        仅以“同部位白名单 + 不同槽 + 均为 Equip”校验，不臆造字段/接口。）
     * 逻辑：100% 成功 → 消耗外形件（matSlot）+ 铁砧×1 → 保留功能件全部属性、产出功能件本体。
     * 显式预留（诚实边界）：s9 Equip 无外观/skin 字段，无法把外形件 itemid 同步为外观；
     *      本版实现“保留功能件属性、消耗外形件与铁砧、产出功能件本体”，外观同步留待有字段版本。
     *
     * @param functionalEquip equipSlot 上的功能件（输出本体，属性全部保留）
     * @param appearanceSlot  外形件所在的 EQUIP 槽位（matSlot）
     * @param functionalSlot  功能件槽位（equipSlot），用于确保两件不同
     */
    private byte applyMasterpiece(Client c, Character chr, int cashId, Equip functionalEquip,
                                  short appearanceSlot, short functionalSlot, boolean preview) {
        if (cashId != EnhanceConfig7.MASTERPIECE_ANVIL_ID) {
            log.warn("[Enhance:19] masterpiece reject: cashId={} != anvil={} player={}",
                    cashId, EnhanceConfig7.MASTERPIECE_ANVIL_ID, chr.getName());
            return RESULT_FAIL;
        }
        if (chr.getItemQuantity(EnhanceConfig7.MASTERPIECE_ANVIL_ID, false) < 1) {
            log.warn("[Enhance:19] masterpiece reject: no anvil player={}", chr.getName());
            return RESULT_FAIL;
        }
        final Item appearanceItem = appearanceSlot > 0 ? chr.getInventory(InventoryType.EQUIP).getItem(appearanceSlot) : null;
        if (functionalEquip == null || !(appearanceItem instanceof Equip)) {
            log.warn("[Enhance:19] masterpiece reject: need 2 equips (functionalSlot={} appearanceSlot={}) player={}",
                    functionalSlot, appearanceSlot, chr.getName());
            return RESULT_FAIL;
        }
        if (appearanceSlot == functionalSlot) {
            log.warn("[Enhance:19] masterpiece reject: same slot={} player={}", functionalSlot, chr.getName());
            return RESULT_FAIL;
        }
        final Equip appearanceEquip = (Equip) appearanceItem;
        final int funcId = functionalEquip.getItemId();
        final int appId = appearanceEquip.getItemId();
        if (!isAllowedPart(funcId) || !isAllowedPart(appId) || (funcId / 10000) != (appId / 10000)) {
            log.warn("[Enhance:19] masterpiece reject: part mismatch func={} app={} player={}",
                    funcId, appId, chr.getName());
            return RESULT_FAIL;
        }
        // 同性别或通用 / 非 Zero 武器：s9 无对应 API → 显式预留（见方法注释诚实边界）。
        if (preview) {
            return RESULT_SUCCESS;
        }
        // 先扣外形件（按槽精确删除，避免误删同 itemid 的其它 Equip）+ 铁砧×1。
        InventoryManipulator.removeFromSlot(c, InventoryType.EQUIP, appearanceSlot, (short) 1, false);
        consumeItem(c, chr, EnhanceConfig7.MASTERPIECE_ANVIL_ID, 1, (byte) MASTERPIECE);
        // 产 = 功能件本体（属性零改动，仍留在原槽；外层 modifyInventory+forceUpdateItem 做一次标准同步）。
        // 外观同步：s9 Equip 无 skin 字段 → 显式预留，不编造。
        log.info("[Enhance:19] masterpiece success player={} funcId={} appearanceConsumed={} anvilConsumed=1 "
                + "(appearance sync reserved: s9 Equip has no skin field)",
                chr.getName(), funcId, appId);
        return RESULT_SUCCESS;
    }

    // -------------------------------------------------------------------------
    // 14..20 公共小工具（材料定位 / 权重随机 / 消耗产出）
    // -------------------------------------------------------------------------

    /** 消耗 qty 个 itemId（gainItem 负数删除自带 modifyInventory，见类注释核实记录）。 */
    private void consumeItem(Client c, Character chr, int itemId, int qty, byte action) {
        c.getAbstractPlayerInteraction().gainItem(itemId, (short) -qty, false);
        log.info("[Enhance:{}] consume player={} itemId={} qty={}", action & 0xFF, chr.getName(), itemId, qty);
    }

    /** 产出 qty 个 itemId（gainItem 正数 addFromDrop 自带 modifyInventory）。 */
    private void produceItem(Client c, int itemId, int qty, byte action) {
        c.getAbstractPlayerInteraction().gainItem(itemId, (short) qty, false);
        log.info("[Enhance:{}] produce player={} itemId={} qty={}", action & 0xFF,
                c.getPlayer() == null ? "?" : c.getPlayer().getName(), itemId, qty);
    }

    /**
     * 第二材料校验：优先检查 matSlot 指向的 USE/CASH 道具是否为 itemId（且不超持有量），
     * 客户端未填 matSlot（=0）时退化为“同种 itemId 持有 ≥need”的数量校验。
     */
    private boolean hasSecondMaterial(Client c, Character chr, short matSlot, int itemId, int need) {
        if (chr.getItemQuantity(itemId, false) < need) {
            return false;
        }
        if (matSlot > 0) {
            Item atSlot = null;
            for (InventoryType t : new InventoryType[]{InventoryType.USE, InventoryType.CASH}) {
                Item it = chr.getInventory(t).getItem(matSlot);
                if (it != null && it.getItemId() == itemId) {
                    atSlot = it;
                    break;
                }
            }
            // matSlot 指向了别的东西时不可盲信槽位；只要同种数量足够即放行（槽位仅为提示）。
            if (atSlot == null) {
                log.info("[Enhance] second material slot hint mismatch (matSlot={} itemId={} player={}), "
                        + "fallback to quantity check", matSlot, itemId, chr.getName());
            }
        }
        return true;
    }

    /** 按 (itemId, weight) 整数权重池随机一个 itemId。 */
    private int rollByWeight(int[][] pool) {
        int total = 0;
        for (int[] e : pool) total += e[1];
        int roll = RANDOM.nextInt(Math.max(1, total));
        for (int[] e : pool) {
            roll -= e[1];
            if (roll < 0) return e[0];
        }
        return pool[pool.length - 1][0];
    }

    /** int 数组包含判定。 */
    private boolean contains(int[] arr, int v) {
        for (int x : arr) {
            if (x == v) return true;
        }
        return false;
    }

    /** 204 前缀卷轴输入判定（USE 页 204xxx，且非卷轴协同产物）。 */
    private boolean isScrollInput(int itemId) {
        return itemId / 100 == EnhanceConfig7.SCROLL_SYNERGY_PREFIX
                && !contains(EnhanceConfig7.SCROLL_SYNERGY_RESULT, itemId);
    }

    /** HP/MP 药水判定（200xxxx）。 */
    private boolean isPotion(int itemId) {
        return itemId / 10000 == EnhanceConfig7.POTION_PREFIX;
    }

    /** 铁砧部位白名单判定（itemId / 10000 前缀）。 */
    private boolean isAllowedPart(int itemId) {
        return contains(EnhanceConfig7.MASTERPIECE_ALLOWED_PARTS, itemId / 10000);
    }

    static boolean soulMaterial(int id) {
        return id == 5062113 || (id >= 2590000 && id <= 2590018) || (id >= 2591000 && id <= 2591999);
    }

    static boolean modeAllowed(byte action, byte mode) {
        return switch (action) {
            case CUBE_BLACK, CUBE_WHITE -> mode == MODE_PREVIEW || mode == MODE_APPLY_PREVIEW;
            case CUBE_RED, CUBE_ADDITIONAL, POTENTIAL_STAMP, ADDITIONAL_STAMP,
                    SOUL_COLLECTOR, STAR_FORCE, FLAME -> mode == MODE_EXECUTE;
            // 14..19 待指定材料、真实产出与失败回滚同时就绪再开启。10/11 改走实物金锤 0x4F。
            default -> false;
        };
    }

    private static boolean expired(Item item) {
        return item.getExpiration() != -1 && item.getExpiration() <= System.currentTimeMillis();
    }

    static byte cubeRequest(CubeKey key, byte mode, Inventory equips, Inventory cash, Equip target,
                            EquipSnapshot snapshot, Runnable roll, Runnable write, Consumer<InventoryTransfer> notify) {
        return tryCube(key, mode, equips, cash, target, snapshot, () -> {
            roll.run();
            return true;
        }, write, notify);
    }

    private static byte tryCube(CubeKey key, byte mode, Inventory equips, Inventory cash, Equip target,
                                EquipSnapshot snapshot, java.util.function.BooleanSupplier roll,
                                Runnable write, Consumer<InventoryTransfer> notify) {
        if (!modeAllowed(key.action(), mode) || cubeTier(key.action(), key.cashId()) == null
                || target == null || key.equipSlot() <= 0 || key.cashSlot() <= 0
                || (mode != MODE_EXECUTE && key.token() <= 0)) return RESULT_FAIL;
        if (mode == MODE_APPLY_PREVIEW) {
            // 材料可能已经用完或被移动，只验付款凭据和原装备。拒绝后绝不补抽。
            equips.lockInventory();
            try {
                CubePreview saved = PREVIEW_CACHE.get(equips);
                if (saved == null || !saved.key().equals(key)) return RESULT_FAIL;
                PREVIEW_CACHE.remove(equips);
                if (saved.target() != target || equips.getItem(key.equipSlot()) != target
                        || target.getPosition() != key.equipSlot() || target.getQuantity() != 1 || expired(target)
                        || (target.getFlag() & ItemConstants.LOCK) != 0
                        || !saved.before().equals(CubeState.of(target))) return RESULT_FAIL;
                snapshot.copyFrom(saved.candidate());
                write.run();
                return RESULT_SUCCESS;
            } finally {
                equips.unlockInventory();
            }
        }
        return withMaterial(equips, key.equipSlot(), target, cash, key.cashSlot(), key.cashId(), cube -> {
            var paid = PAID_CUBES.get(equips);
            if (mode == MODE_PREVIEW && paid != null && paid.contains(key)) return RESULT_FAIL;
            if (!roll.getAsBoolean()) return RESULT_FAIL;
            if (mode == MODE_EXECUTE) write.run();
            return RESULT_SUCCESS;
        }, () -> {
            // 只在 InventoryTransfer 已成功扣除一枚、仍持有装备锁时发布候选。
            if (mode == MODE_PREVIEW) {
                var paid = PAID_CUBES.computeIfAbsent(equips, ignored -> new java.util.ArrayDeque<>());
                if (paid.size() >= 64) paid.removeFirst();
                paid.addLast(key);
                PREVIEW_CACHE.put(equips, new CubePreview(key, target, CubeState.of(target), snapshot.copy()));
            } else {
                PREVIEW_CACHE.remove(equips);
            }
        }, notify);
    }

    static byte withMaterial(Inventory equips, short equipSlot, Equip target, Inventory items,
                             short slot, int id, Function<Item, Byte> apply, Consumer<InventoryTransfer> notify) {
        return withMaterial(equips, equipSlot, target, items, slot, id, apply, () -> {}, notify);
    }

    // 装备栏先锁，材料背包由 InventoryTransfer.tryLock 校验原物与数量。在同一临界区生效，出锁后回包。
    static byte withMaterial(Inventory equips, short equipSlot, Equip target, Inventory items,
                                     short slot, int id, Function<Item, Byte> apply, Runnable paid,
                                     Consumer<InventoryTransfer> notify) {
        if (target == null || equipSlot <= 0 || equipSlot > equips.getSlotLimit()
                || slot <= 0 || slot > items.getSlotLimit() || ItemConstants.getInventoryType(id) != items.getType()) {
            return RESULT_FAIL;
        }
        Item material = items.getItem(slot);
        if (material == null || material.getItemId() != id || material.getPosition() != slot
                || (material.getExpiration() != -1 && material.getExpiration() <= System.currentTimeMillis())
                || material.getQuantity() <= 0 || material.getItemType() != 2) return RESULT_FAIL;
        InventoryTransfer cost = InventoryTransfer.remove(items, material, (short) 1);
        if (cost == null) return RESULT_FAIL;
        equips.lockInventory();
        try {
            if (equips.getItem(equipSlot) != target || target.getPosition() != equipSlot
                    || target.getQuantity() != 1 || expired(target)
                    || (target.getFlag() & ItemConstants.LOCK) != 0) return RESULT_FAIL;
            if (!cost.apply(() -> items.getItem(slot) == material && material.getPosition() == slot
                    && (material.getFlag() & ItemConstants.LOCK) == 0
                    && !expired(material) && apply.apply(material) == RESULT_SUCCESS)) return RESULT_FAIL;
            paid.run();
        } finally {
            equips.unlockInventory();
        }
        notify.accept(cost);
        return RESULT_SUCCESS;
    }

    // =========================================================================
    // 魔方族（1..9）：严格隔离主/附加潜能 + 道具白名单 + BWiki 升阶规则
    // =========================================================================

    static String cubeTier(byte action, int cashId) {
        if (HighVersionEnhanceItems.action(cashId) != action) return null;
        return switch (action) {
            case CUBE_RED -> PotentialCubeConfig.RED;
            case CUBE_BLACK -> PotentialCubeConfig.BLACK;
            case CUBE_ADDITIONAL -> PotentialCubeConfig.ADDITIONAL;
            case CUBE_WHITE -> PotentialCubeConfig.WHITE;
            default -> null;
        };
    }

    static boolean canReroll(Equip e, int id) {
        if (e == null || (e.getFlag() & ItemConstants.LOCK) != 0) return false;
        int action = HighVersionEnhanceItems.action(id);
        if (action != CUBE_RED && action != CUBE_BLACK && action != CUBE_ADDITIONAL && action != CUBE_WHITE) return false;
        boolean main = action == CUBE_RED || action == CUBE_BLACK;
        int state = main ? e.getPotState() : e.getAddState();
        if (state >= 17 && state <= 20) state -= 16;
        int first = main ? e.getPotential1() : e.getBonusPotential1();
        int second = main ? e.getPotential2() : e.getBonusPotential2();
        int third = main ? e.getPotential3() : e.getBonusPotential3();
        return state >= 1 && state <= HighVersionEnhanceItems.maxCubeRank(id)
                && first > 0 && second >= 0 && third >= 0 && (third == 0 || second != 0);
    }

    /**
     * 魔方族（1..9）：校验 action 与 cashId 白名单，然后按主/附加严格隔离重洗。
     * mode=1 预览不写装备、mode=2 应用预览缓存（校验 action 一致）、mode=0 即时重随机。
     */
    private byte applyCube(CubeKey key, byte mode, Inventory equipInv, Inventory cash, Equip equip,
                           EquipSnapshot snapshot, Client client, Character chr) {
        byte action = key.action();
        int cashId = key.cashId();
        final String tier = cubeTier(action, cashId);
        if (tier == null || !canReroll(equip, cashId)) {
            log.warn("[Enhance] cube reject: cashId={} not allowed for action={} player={}",
                    cashId, action & 0xFF, chr.getName());
            return RESULT_FAIL;
        }
        final boolean main = MAIN_CUBE_ACTIONS.contains(action);
        CubeBilling.Receipt[] payment = new CubeBilling.Receipt[1];
        // tryCube 的 mode2 只写已付的原候选，不再查报价、魔方、精髓或钱包。
        byte result = tryCube(key, mode, equipInv, cash, equip, snapshot, () -> {
            payment[0] = CubeBilling.session(client).pay(key, equip, cash.getItem(key.cashSlot()),
                    SoulRules.weaponLevel(equip), chr.getInventory(InventoryType.ETC),
                    () -> rollPotential(equip, snapshot, cashId, main), chr::trySpendForEnhancement);
            return payment[0] != null;
        }, () -> writeCube(equip, snapshot, main), cost -> cost.notifyPlayer(chr));
        if (result == RESULT_SUCCESS && payment[0] != null) payment[0].notifyPlayer(chr);
        return result;
    }

    private static void writeCube(Equip equip, EquipSnapshot snapshot, boolean main) {
        // 严格隔离：普通魔方只写主潜能 3 槽 + potState + potOptionLevel；
        // 附加魔方只写 bonus 3 槽 + addState + addOptionLevel。
        if (main) {
            equip.setPotential1(snapshot.potential1);
            equip.setPotential2(snapshot.potential2);
            equip.setPotential3(snapshot.potential3);
            equip.setPotState(PotentialCubeConfig.normalizeState(snapshot.potState));
            equip.setPotOptionLevel(snapshot.potOptionLevel);
        } else {
            equip.setBonusPotential1(snapshot.bonusPotential1);
            equip.setBonusPotential2(snapshot.bonusPotential2);
            equip.setBonusPotential3(snapshot.bonusPotential3);
            equip.setAddState(PotentialCubeConfig.normalizeState(snapshot.addState));
            equip.setAddOptionLevel(snapshot.addOptionLevel);
        }
    }

    static boolean rollPotential(Equip equip, EquipSnapshot snapshot, int cashId, boolean main) {
        var roll = CubeUse.roll(equip, cashId, new Random());
        if (roll == null) return false;
        if (main) {
            snapshot.potential1 = roll.first();
            snapshot.potential2 = roll.second();
            snapshot.potential3 = roll.third();
            snapshot.potState = roll.rank();
            snapshot.potOptionLevel = roll.level();
        } else {
            snapshot.bonusPotential1 = roll.first();
            snapshot.bonusPotential2 = roll.second();
            snapshot.bonusPotential3 = roll.third();
            snapshot.addState = roll.rank();
            snapshot.addOptionLevel = roll.level();
        }
        return true;
    }

    /**
     * 金锤/白金锤（10/11）：参考 UseCashItemHandler 557 金锤逻辑。
     * vicious < 2 时 setVicious(+1)、setUpgradeSlots(+1)。白金锤必成功；
     * 金锤按 EnhanceConfig.HAMMER_SUCCESS_GOLD 判定，失败 result=0、不改装备。
     */
    private byte applyHammer(byte action, Equip equip, EquipSnapshot snapshot, byte mode, String playerName) {
        if (mode == MODE_PREVIEW) {
            // 预览：不改装备，回包展示“+1 槽”的预期值。
            snapshot.slots = equip.getUpgradeSlots() + 1;
            snapshot.vicious = equip.getVicious() + 1;
            return RESULT_SUCCESS;
        }
        if (equip.getVicious() >= 2) {
            log.info("[Enhance] hammer rejected: vicious>=2 player={}", playerName);
            return RESULT_FAIL;
        }
        final double rate = (action == HAMMER_WHITE)
                ? EnhanceConfig.HAMMER_SUCCESS_WHITE : EnhanceConfig.HAMMER_SUCCESS_GOLD;
        if (new Random().nextDouble() >= rate) {
            log.info("[Enhance] hammer failed by rate={} player={}", rate, playerName);
            return RESULT_FAIL;
        }
        // 执行/应用：与 UseCashItemHandler 635-649 一致。
        equip.setVicious(equip.getVicious() + 1);
        equip.setUpgradeSlots(equip.getUpgradeSlots() + 1);
        log.info("[Enhance] hammer success action={} player={} vicious={} slots={}",
                action, playerName, equip.getVicious(), equip.getUpgradeSlots());
        return RESULT_SUCCESS;
    }

    // -------------------------------------------------------------------------
    // 公共：消耗 / 持久化 / 回包
    // -------------------------------------------------------------------------

    /**
     * 消耗道具：cashSlot>0 且 cashId 有效（在 CASH 容器存在）时移除 1 个。
     * 参考 CashOperationHandler / UseCashItemHandler 的 removeById 消耗模式。
     * 仅用于魔方/锤/印章族；14..20 各族用自己的精确消耗逻辑。
     */
    private void consumeCashItem(Client c, Character chr, short cashSlot, int cashId, byte action) {
        if (cashSlot <= 0 || cashId <= 0) {
            return;
        }
        final Item cashItem = chr.getInventory(InventoryType.CASH).getItem(cashSlot);
        if (cashItem == null || (cashItem.getItemId() != cashId && cashItem.getCashId() != cashId)) {
            log.info("[Enhance] consume skipped: cashSlot={} cashId={} mismatch action={} player={}",
                    cashSlot, cashId, action & 0xFF, chr.getName());
            return;
        }
        InventoryManipulator.removeById(c, InventoryType.CASH, cashId, 1, false, true);
        log.info("[Enhance] consumed cash item action={} itemId={} player={}", action & 0xFF, cashId, chr.getName());
    }

    // 所有背包锁都已释放。余额与装备通过角色的同一存档事务保存，不另借连接重复写全背包。
    static void persistInventory(Character chr, byte action) {
        try {
            if (!chr.saveCharToDB(true, null)) {
                log.error("[Enhance] save not confirmed action={} player={}", action & 0xFF, chr.getId());
            }
        } catch (RuntimeException e) {
            log.error("[Enhance] persist failed action={} player={}", action & 0xFF, chr.getId(), e);
        }
    }

    /** 统一回包：委托 PacketCreator.sendEnhanceResult 构造 0x371E。 */
    private void sendResult(Client c, byte action, byte result, short equipSlot, EquipSnapshot s, int cashId) {
        // [TMS282 2026-12-06] 动画/概率/消耗：按族给出真实语义值（不臆造）。
        // animType: 1=魔方族潜能升阶(GradeUp) 2=星力 3=卷轴结果；失败/未知族 0。
        byte animType = 0;
        int successRate = 0, cost = 0;
        byte bonus = 0;
        if (result == RESULT_SUCCESS) {
            if (action == POTENTIAL_STAMP || action == ADDITIONAL_STAMP) {
                animType = 1;
                successRate = HighVersionEnhanceItems.stampSuccessPercent(cashId) * 10;
            } else if (action >= CUBE_RED && action <= CUBE_10TH) {
                animType = 1;  // 潜能升阶帧 UIWindow2Enh/Effect/GradeUp
                int state = MAIN_CUBE_ACTIONS.contains(action) ? s.potState : s.addState;
                successRate = (CubeUse.per100k(cashId, PotentialCubeConfig.normalizeState(state)) + 50) / 100;
            } else if (action == STAR_FORCE) {
                animType = 2;
                int stars = s.attemptStar >= 0 ? s.attemptStar : s.starForce;
                boolean superior = s.superior;
                successRate = StarForceConfig.successRatePerMil(stars, superior);
                cost = (int) Math.min(Integer.MAX_VALUE,
                        StarForceConfig.mesoCost(s.reqLevel, stars, superior, s.safeguard));
            } else if (action >= 10 && action <= 11) {
                animType = 3;  // 锤子类结果演出
            } else if (action == FLAME) {
                animType = 6;  // 火焰/火花族：客户端播绽放帧（替代素材）
            }
        }
        c.sendPacket(PacketCreator.sendEnhanceResult(
                action, result, equipSlot,
                s.potential1, s.potential2, s.potential3,
                s.bonusPotential1, s.bonusPotential2,
                s.spark, s.soul, s.starForce, s.vicious, s.slots,
                animType, successRate, cost, bonus,
                s.bonusPotential3, PotentialCubeConfig.normalizeState(s.potState),
                PotentialCubeConfig.normalizeState(s.addState)));
    }

    /**
     * 装备增强字段快照（与回包 5×short + spark/soul/starForce/vicious/slots 一一对应）。
     * 预览模式用独立快照，避免污染真实 Equip。
     */
    static final class EquipSnapshot {
        int potential1, potential2, potential3, bonusPotential1, bonusPotential2, bonusPotential3;
        int potOptionLevel, addOptionLevel;
        int spark, soul, starForce, vicious, slots;
        int potState, addState;  // 统一品级 1..4（预览不改 Equip，随快照走）
        int reqLevel;            // WZ info/reqLevel，供星力概率/消耗预览计算
        boolean superior, safeguard;
        int attemptStar = -1;

        static EquipSnapshot of(Equip e) {
            EquipSnapshot s = new EquipSnapshot();
            s.potential1 = e.getPotential1();
            s.potential2 = e.getPotential2();
            s.potential3 = e.getPotential3();
            s.bonusPotential1 = e.getBonusPotential1();
            s.bonusPotential2 = e.getBonusPotential2();
            s.bonusPotential3 = e.getBonusPotential3();
            s.potOptionLevel = e.getPotOptionLevel();
            s.addOptionLevel = e.getAddOptionLevel();
            s.potState = PotentialCubeConfig.normalizeState(e.getPotState());
            s.addState = PotentialCubeConfig.normalizeState(e.getAddState());
            s.spark = e.getSpark();
            s.soul = SoulRules.wire(e);
            s.starForce = e.getStarForce();
            s.vicious = e.getVicious();
            s.slots = e.getUpgradeSlots();
            s.reqLevel = ItemInformationProvider.getInstance().getReqLevel(e.getItemId());
            s.superior = ItemInformationProvider.getInstance().isSuperiorEquip(e.getItemId());
            return s;
        }

        /** 空快照（无装备/失败时回全 0）。 */
        EquipSnapshot() {
        }

        /** 便于失败的空快照复用。 */
        static EquipSnapshot empty() {
            return new EquipSnapshot();
        }

        /** 复制一份，用于预览暂存（避免后续被复用修改）。 */
        EquipSnapshot copy() {
            EquipSnapshot c = new EquipSnapshot();
            c.copyFrom(this);
            return c;
        }

        /** 用另一份快照覆盖本对象（应用预览结果）。 */
        void copyFrom(EquipSnapshot o) {
            this.potential1 = o.potential1;
            this.potential2 = o.potential2;
            this.potential3 = o.potential3;
            this.bonusPotential1 = o.bonusPotential1;
            this.bonusPotential2 = o.bonusPotential2;
            this.bonusPotential3 = o.bonusPotential3;
            this.potOptionLevel = o.potOptionLevel;
            this.addOptionLevel = o.addOptionLevel;
            this.potState = o.potState;
            this.addState = o.addState;
            this.reqLevel = o.reqLevel;
            this.superior = o.superior;
            this.safeguard = o.safeguard;
            this.spark = o.spark;
            this.soul = o.soul;
            this.starForce = o.starForce;
            this.vicious = o.vicious;
            this.slots = o.slots;
        }
    }

    /** 空快照快捷方法（类内部 sendResult 使用）。 */
    private EquipSnapshot emptySnapshot() {
        return EquipSnapshot.empty();
    }
}
