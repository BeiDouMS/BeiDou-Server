/*
 * 强化卷轴品质列表 / 应用处理器（197 TMS280 → s9 移植，服务端数据层 + 协议骨架）。
 *
 * 来自197（只读参考，均已逐行实读，未改动 197 目录）：
 *   src/client/inventory/EnchantScrollEntry.java（97 行，43 枚举）：品质条目数据。
 *   src/client/inventory/EnchantScrollFlag.java（33 行）：mask 位（物攻1/魔攻2/力量4/敏捷8/智力16/运气32/Hp256...）。
 *   src/handling/channel/handler/EnchantHandler.java:13-205  getScrollList(Equip)：按 reqJob + isWeapon 分支给列表。
 *   src/handling/channel/handler/ItemScrollHandler.java:476-528  UseEquipEnchanting case 0：查询/应用入口 + 概率判定 + 消耗。
 *   src/handling/channel/handler/ItemScrollHandler.java:713-773  enchantScrollEquip：按 mask 逐位写属性 + 还原/纯白特例。
 *   src/handling/channel/handler/EnchantHandler.java:540-604  toEnchantScrollHandler：reduceEnhance 时降星（s9 映到 starForce）。
 *   src/tools/packet/InventoryPacket.java:582-609  enchantingOperation case 50：列表字段顺序参考。
 *
 * <p><b>请求包（C→S，RecvOpcode.SCROLL_QUALITY_ACTION=0x3794）</b>：
 * <pre>
 *   int mode                 // 0=查询卷轴列表 / 1=应用品质
 *   mode=0: int equipSlot    // 目标装备槽位（负=EQUIPPED，非负=EQUIP）；据此取 reqJob/isWeapon
 *   mode=1: int entryIndex   // EnchantScrollEntry.getScrollList(...) 真实稳定下标
 *           byte viewType    // 条目类型（4=还原 / 5=纯白），用于 0 槽位防错配
 *           int  equipSlot   // 目标装备槽位
 * </pre>
 *
 * <p><b>回包布局（S→C，供客户端 lead 解析；严格按此顺序写）</b>：
 * <pre>
 * SCROLL_QUALITY_LIST (SendOpcode 0x3795)：
 *   int   count
 *   ×count {
 *     byte   entryIndex   // 稳定下标（EnchantScrollEntry.getScrollList 的 0 基下标，过滤后不重编号）
 *     byte   viewType     // EnchantScrollEntry.getViewType()（4=还原 / 5=纯白）
 *     string name         // EnchantScrollEntry.getName()，如 "100%攻击(力量)卷轴"
 *     int    successRate  // 成功率百分数（197 getSucess()：100/70/30/15/5）
 *     int    need         // 咒语痕迹需求数量（197 getNeed()，未乘 getNeedRate，见简化清单）
 *     int    mask         // 197 EnchantScrollFlag 位或：物攻1 魔攻2 力量4 敏捷8 智力16 运气32 Hp256
 *     int    valuesCount  // values 数组长度
 *     int[]  values       // ×valuesCount：按 mask 位序分配（见下方“values 分配规则”）
 *   }
 *
 * SCROLL_QUALITY_RESULT (SendOpcode 0x3796)：
 *   int mode       // 回显请求 mode（0/1）
 *   int code       // 0=成功 / 1=概率失败(已降星) / 2=装备不存在 / 3=卷轴下标越界 /
 *                  // 4=咒语痕迹不足 / 5=无剩余UpgradeSlots / 6=非法mode / 7=处理异常
 *   int equipSlot  // 回显装备槽位
 * </pre>
 *
 * <p><b>values 分配规则（来自197 ItemScrollHandler.java:731-762，逐位照搬）</b>：
 * 对每个 value，按固定优先级 物攻 → 魔攻 → 力量 → 敏捷 → 智力 → 运气 → Hp
 * 检查 mask，命中即从 mask 中减掉该位并把 value 加到对应属性。故 values[0] 给第一个命中的位，
 * 例如 攻击_力量_100(mask=5=物攻|力量, values={3,1}) → Watk+3、Str+1（不是 Str+3/Watk+1）。
 *
 * <p><b>诚实边界 / 简化清单（未做真机验证）</b>：
 * 1) 197 列表还有类型标记 / need*getNeedRate / 100%标志；本协议仅下发 viewType 用于 0 槽位防错配，
 *    其余字段按任务书精简（见上布局）。
 * 2) 197 getNeedRate(reqLevel) 未在 s9 移植，need 原样下发并原样扣材料。
 * 3) 197 还原卷轴走 ii.resetEquipStats()（s9 无此方法），本端用 ii.getEquipStats(itemId) 基础值覆盖同名属性近似。
 * 4) 197 reduceEnhance 会按 enchantMap 降多项属性 + setEnhance(-1)；s9 仅有 starForce，失败时仅 starForce-1（不低于0）。
 * 5) 197 幸运卷轴/回归/防爆 flag、GM 必成、动画包 enchantingOperation 均未移植；本端回 RESULT + ModifyInventory 同步。
 * 6) 材料固定为 4001832（咒语痕迹，来自197 ItemScrollHandler.java:769），不足则 code=4 且不改装备。
 */
package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.EnchantScrollEntry;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;
import org.gms.server.ItemInformationProvider;
import org.gms.util.Randomizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 强化卷轴品质：查询列表（mode 0）/ 应用品质（mode 1）。 */
public final class ScrollQualityHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(ScrollQualityHandler.class);

    private static final int MODE_LIST = 0;
    private static final int MODE_APPLY = 1;

    public static final int CODE_OK = 0;
    public static final int CODE_FAIL = 1;             // 概率未中（已降星）
    public static final int CODE_NO_EQUIP = 2;
    public static final int CODE_BAD_INDEX = 3;
    public static final int CODE_NO_MATERIAL = 4;
    public static final int CODE_NO_SLOTS = 5;
    public static final int CODE_BAD_MODE = 6;
    public static final int CODE_EXCEPTION = 7;

    /** 来自197 ItemScrollHandler.java:769：咒语痕迹 itemId=4001832。 */
    private static final int ITEM_SPELL_TRACE = 4001832;

    @Override
    public void handlePacket(InPacket p, Client c) {
        final Character chr = c == null ? null : c.getPlayer();
        if (chr == null || p.available() < 4) {
            return;
        }
        final int mode = p.readInt();
        if (mode != MODE_LIST && mode != MODE_APPLY) {
            log.warn("[强化品质] 未知 mode={} cid={}", mode, chr.getId());
            c.enableActions();
            return;
        }

        // 读序：mode → [mode=1 时 entryIndex + viewType] → equipSlot。
        // 来自197 ItemScrollHandler.java:554-558 case 50：列表查询同样带一个 int slot（本端 equipSlot）。
        // 契约歧义提示：任务书仅写“应用时 int entryIndex + byte viewType + int equipSlot”；
        // 本实现按 197 case 50 让 mode0 也带 equipSlot。若客户端 mode0 不带载荷，
        // 下行空列表（count=0）保证 UI 不挂起，联调时以 lead 的客户端发包为准调整此处读取。
        if (p.available() < 4) {
            if (mode == MODE_LIST) {
                c.sendPacket(listPacket(null)); // count=0
            }
            c.enableActions();
            return;
        }
        final int entryIndex = (mode == MODE_APPLY) ? p.readInt() : -1;
        final byte viewType = (mode == MODE_APPLY) ? (p.available() > 0 ? p.readByte() : -1) : -1;
        if (mode == MODE_APPLY && p.available() < 4) {
            c.sendPacket(result(MODE_APPLY, CODE_NO_EQUIP, 0));
            c.enableActions();
            return;
        }
        final int equipSlot = p.readInt();
        final InventoryType invType = equipSlot < 0 ? InventoryType.EQUIPPED : InventoryType.EQUIP;
        final Item item = chr.getInventory(invType).getItem((short) equipSlot);
        final Equip equip = item instanceof Equip ? (Equip) item : null;

        if (!c.tryacquireClient()) {
            log.info("[强化品质] 客户端忙，丢弃 mode={} cid={} slot={}", mode, chr.getId(), equipSlot);
            return;
        }
        try {
            if (mode == MODE_LIST) {
                // mode0：查询列表（来自197 ItemScrollHandler.java:554-558 case 50）
                c.sendPacket(listPacket(equip));
                return;
            }
            apply(c, chr, equip, equipSlot, entryIndex, viewType);
        } finally {
            c.releaseClient();
            // 客户端强化壳在收到明确回包前会锁背包；异常分支统一解锁。
            c.enableActions();
        }
    }

    /**
     * 校验客户端回填的 entryIndex / viewType 与当前装备槽位是否一致（apply 与单测共用）。
     * 0 槽位过滤后列表不重编号，客户端回填的是 getScrollList 的真实稳定下标；
     * viewType 必须与条目一致，且 slots==0 时只允许 viewType &gt;= 4（还原/纯白）通过。
     */
    public static int validateApplyEntry(Equip equip, int entryIndex, byte viewType) {
        if (equip == null) {
            return CODE_NO_EQUIP;
        }
        final List<EnchantScrollEntry> list = scrollList(equip);
        if (entryIndex < 0 || entryIndex >= list.size()) {
            return CODE_BAD_INDEX;
        }
        final EnchantScrollEntry entry = list.get(entryIndex);
        if (viewType != entry.getViewType()) {
            return CODE_BAD_INDEX;
        }
        if (entry.getViewType() < 4 && equip.getUpgradeSlots() <= 0) {
            return CODE_NO_SLOTS;
        }
        // 纯白卷上限与 ItemInformationProvider.canUseCleanSlate 对齐，禁止超槽。
        if (entry.getViewType() == 5 && !ItemInformationProvider.getInstance().canUseCleanSlate(equip)) {
            return CODE_NO_SLOTS;
        }
        return CODE_OK;
    }

    /** mode1：概率判定 + 按 mask 写属性 + 结果回包。 */
    private static void apply(Client c, Character chr, Equip equip, int equipSlot, int entryIndex, byte viewType) {
        final int validation = validateApplyEntry(equip, entryIndex, viewType);
        if (validation != CODE_OK) {
            c.sendPacket(result(MODE_APPLY, validation, equipSlot));
            return;
        }
        final EnchantScrollEntry entry = scrollList(equip).get(entryIndex);
        // 来自197 ItemScrollHandler.java:494 / :769：先校验咒语痕迹数量，再扣。
        final Inventory useInv = chr.getInventory(InventoryType.USE);
        if (useInv.countById(ITEM_SPELL_TRACE) < entry.getNeed()) {
            c.sendPacket(result(MODE_APPLY, CODE_NO_MATERIAL, equipSlot));
            return;
        }

        try {
            // 来自197 ItemScrollHandler.java:503-509：successRate + 幸运状态(本端未移植) + Randomizer.isSuccess。
            final boolean success = Randomizer.nextInt(100) < entry.getSucess();
            int code = applyAttributes(equip, entry, success);

            InventoryManipulator.removeById(c, InventoryType.USE, ITEM_SPELL_TRACE,
                    entry.getNeed(), false, true);

            // 公共装备变更即时刷新（穿戴属性 + Profile + 装备栏 + 战斗面板，不重复发 modifyInventory）。
            chr.onEquipMutated(equip);

            log.info("[强化品质] player={} item={} index={} name={} rate={} success={} code={} star={}",
                    chr.getName(), equip.getItemId(), entryIndex, entry.getName(),
                    entry.getSucess(), success, code, equip.getStarForce());
            c.sendPacket(result(MODE_APPLY, code, equipSlot));
        } catch (Exception e) {
            log.error("[强化品质] 应用失败 player={} item={} index={}", chr.getName(), equip.getItemId(), entryIndex, e);
            c.sendPacket(result(MODE_APPLY, CODE_EXCEPTION, equipSlot));
        }
    }

    /**
     * 来自197 ItemScrollHandler.java:713-766 的 s9 简化实现。
     * @return 0=成功 / 1=概率失败（已降星）
     */
    public static int applyAttributes(Equip equip, EnchantScrollEntry entry, boolean success) {
        final int viewType = entry.getViewType();
        if (viewType == 4) {
            // 还原卷轴：197 mode==1 时 ii.resetEquipStats(equip)；s9 用 base stats 覆盖近似（见简化清单 3）。
            if (success) {
                resetToBaseStats(equip);
            }
            return success ? CODE_OK : CODE_FAIL;
        }
        if (viewType == 5) {
            // 纯白卷轴：197 :725-729 成功时 upgradeSlots+1（上限 tuc + vicious，与 canUseCleanSlate 对齐）。
            if (success && ItemInformationProvider.getInstance().canUseCleanSlate(equip)) {
                equip.setUpgradeSlots((byte) (equip.getUpgradeSlots() + 1));
            }
            return success ? CODE_OK : CODE_FAIL;
        }

        // 197 :765：普通品质无论成败都消耗 1 次 upgradeSlots。
        equip.setUpgradeSlots((byte) Math.max(0, equip.getUpgradeSlots() - 1));
        if (success) {
            // 197 :731-763：逐 value 按 mask 位序写属性；成功后 level+1。
            int mask = entry.getMask();
            for (int value : entry.getValues()) {
                if ((mask & EnchantScrollEntry.Flag.物攻.getValue()) != 0) {
                    mask -= EnchantScrollEntry.Flag.物攻.getValue();
                    equip.setWatk((short) (equip.getWatk() + value));
                } else if ((mask & EnchantScrollEntry.Flag.魔攻.getValue()) != 0) {
                    mask -= EnchantScrollEntry.Flag.魔攻.getValue();
                    equip.setMatk((short) (equip.getMatk() + value));
                } else if ((mask & EnchantScrollEntry.Flag.力量.getValue()) != 0) {
                    mask -= EnchantScrollEntry.Flag.力量.getValue();
                    equip.setStr((short) (equip.getStr() + value));
                } else if ((mask & EnchantScrollEntry.Flag.敏捷.getValue()) != 0) {
                    mask -= EnchantScrollEntry.Flag.敏捷.getValue();
                    equip.setDex((short) (equip.getDex() + value));
                } else if ((mask & EnchantScrollEntry.Flag.智力.getValue()) != 0) {
                    mask -= EnchantScrollEntry.Flag.智力.getValue();
                    equip.setInt((short) (equip.getInt() + value));
                } else if ((mask & EnchantScrollEntry.Flag.运气.getValue()) != 0) {
                    mask -= EnchantScrollEntry.Flag.运气.getValue();
                    equip.setLuk((short) (equip.getLuk() + value));
                } else if ((mask & EnchantScrollEntry.Flag.Hp.getValue()) != 0) {
                    mask -= EnchantScrollEntry.Flag.Hp.getValue();
                    equip.setHp((short) (equip.getHp() + value));
                }
            }
            equip.setLevel((byte) (equip.getLevel() + 1));
            return CODE_OK;
        }

        // 197 toEnchantScrollHandler(reduceEnhance=true) → s9 仅 starForce 降 1（见简化清单 4）。
        equip.setStarForce(Math.max(0, equip.getStarForce() - 1));
        return CODE_FAIL;
    }

    /** s9 无 ii.resetEquipStats()：以基础 inc* 值覆盖当前属性，保留 starForce / 槽位 / 潜能等身份字段。 */
    private static void resetToBaseStats(Equip equip) {
        Map<String, Integer> stats = ItemInformationProvider.getInstance().getEquipStats(equip.getItemId());
        if (stats == null) {
            return;
        }
        equip.setStr((short) val(stats.get("Str")));
        equip.setDex((short) val(stats.get("Dex")));
        equip.setInt((short) val(stats.get("Int")));
        equip.setLuk((short) val(stats.get("Luk")));
        equip.setHp((short) val(stats.get("Hp")));
        equip.setMp((short) val(stats.get("Mp")));
        equip.setWatk((short) val(stats.get("Watk")));
        equip.setMatk((short) val(stats.get("Matk")));
        equip.setWdef((short) val(stats.get("Wdef")));
        equip.setMdef((short) val(stats.get("Mdef")));
        equip.setAcc((short) val(stats.get("Acc")));
        equip.setAvoid((short) val(stats.get("Avoid")));
        equip.setSpeed((short) val(stats.get("Speed")));
        equip.setJump((short) val(stats.get("Jump")));
    }

    private static int val(Integer v) {
        return v == null ? 0 : v;
    }

    private static int reqJobOf(int itemId) {
        Map<String, Integer> stats = ItemInformationProvider.getInstance().getEquipStats(itemId);
        return stats == null ? 0 : val(stats.get("reqJob"));
    }

    // ========================================================================
    // 封包构造（字段布局见类注释，严格按契约顺序写）
    // ========================================================================

    /** 列表条目：真实稳定下标 + viewType + 展示数据（0 槽位过滤不重编号）。 */
    public record ScrollListEntry(int entryIndex, byte viewType, String name,
                                  int successRate, int need, int mask, int[] values) {
    }

    /** 按装备职业/武器分支与剩余槽位生成列表数据；过滤后 entryIndex 保持 getScrollList 的真实下标。 */
    public static List<ScrollListEntry> scrollListEntries(Equip equip) {
        List<ScrollListEntry> entries = new ArrayList<>();
        if (equip == null) {
            return entries;
        }
        final List<EnchantScrollEntry> list = scrollList(equip);
        final boolean noSlots = equip.getUpgradeSlots() <= 0;
        for (int entryIndex = 0; entryIndex < list.size(); entryIndex++) {
            EnchantScrollEntry e = list.get(entryIndex);
            if (noSlots && e.getViewType() < 4) {
                continue;
            }
            entries.add(new ScrollListEntry(entryIndex, (byte) e.getViewType(), e.getName(),
                    e.getSucess(), e.getNeed(), e.getMask(), e.getValues()));
        }
        return entries;
    }

    private static List<EnchantScrollEntry> scrollList(Equip equip) {
        final int reqJob = reqJobOf(equip.getItemId());
        final boolean isWeapon = ItemConstants.isWeapon(equip.getItemId());
        return EnchantScrollEntry.getScrollList(reqJob, isWeapon);
    }

    /** SCROLL_QUALITY_LIST：int count + ×{byte entryIndex, byte viewType, string name, int successRate, int need, int mask, int valuesCount, int[] values}。 */
    private static Packet listPacket(Equip equip) {
        OutPacket out = OutPacket.create(SendOpcode.SCROLL_QUALITY_LIST);
        final List<ScrollListEntry> entries = scrollListEntries(equip);
        out.writeInt(entries.size());
        for (ScrollListEntry e : entries) {
            out.writeByte((byte) e.entryIndex());
            out.writeByte(e.viewType());
            out.writeString(e.name());
            out.writeInt(e.successRate());
            out.writeInt(e.need());
            out.writeInt(e.mask());
            int[] values = e.values();
            out.writeInt(values.length);
            for (int v : values) {
                out.writeInt(v);
            }
        }
        return out;
    }

    /** SCROLL_QUALITY_RESULT：int mode + int code + int equipSlot。 */
    private static Packet result(int mode, int code, int equipSlot) {
        OutPacket out = OutPacket.create(SendOpcode.SCROLL_QUALITY_RESULT);
        out.writeInt(mode);
        out.writeInt(code);
        out.writeInt(equipSlot);
        return out;
    }
}
