package org.gms.enhance;

import com.alibaba.fastjson2.JSONObject;
import org.gms.client.inventory.EnchantScrollEntry;
import org.gms.client.inventory.Equip;
import org.gms.config.GameConfig;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.server.channel.handlers.ScrollQualityHandler;
import org.gms.server.ItemInformationProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 高版本装备强化全链路重构第二批纯 JUnit 5 单测（不依赖 MySQL）：
 * 0 槽位卷轴品质下标一致性、纯白卷上限、保护卷/安全盾卷判定。
 */
class ScrollBatch2Test {

    /** 1302248：reqJob=1 武器，tuc=8，WZ 已存在（与 EnhanceBatch1FormulaTest 同款测试装备）。 */
    private static final int TEST_WEAPON = 1302248;
    /** 2049101：success=100 / cursed=100 的诅咒卷，配合 scroll_chance_rolls=0 确定性走失败+销毁分支。 */
    private static final int CURSED_SCROLL = 2049101;
    /** 2040000：success=100 / cursed=0 的普通卷，确定性走失败但不销毁分支。 */
    private static final int SAFE_SCROLL = 2040000;

    @BeforeEach
    void setUpScrollRolls() {
        // 单例 Config 在离线测试下为空，显式写 0 使 rollSuccessChance 恒为 false，确定性覆盖失败分支。
        setServerConfig("scroll_chance_rolls", 0);
    }

    @AfterEach
    void clearScrollRolls() {
        GameConfig.getConfig().remove("server");
    }

    @Test
    void zeroSlotsListAndApplyKeepStableEntryIndex() {
        Equip equip = new Equip(TEST_WEAPON, (short) -1);
        equip.setUpgradeSlots((byte) 0);

        List<ScrollQualityHandler.ScrollListEntry> visible = ScrollQualityHandler.scrollListEntries(equip);
        assertEquals(2, visible.size(), "0 槽位只应保留还原卷/纯白卷");
        // 1302248 是战士武器：前 8 条为普通强化卷，稳定下标 8=还原(viewType4) / 9=纯白(viewType5)
        assertEquals(8, visible.get(0).entryIndex());
        assertEquals(4, visible.get(0).viewType());
        assertEquals(9, visible.get(1).entryIndex());
        assertEquals(5, visible.get(1).viewType());
        for (ScrollQualityHandler.ScrollListEntry e : visible) {
            assertEquals(ScrollQualityHandler.CODE_OK,
                    ScrollQualityHandler.validateApplyEntry(equip, e.entryIndex(), e.viewType()),
                    "list 下发的稳定下标 + viewType 必须被 apply 接受");
        }

        // P0 回归：旧实现 0 槽位把可见列表从 0 重新编号，点还原(可见第 0 条)回填 0 会误执行下标 0 的 100% 攻击卷。
        assertEquals(ScrollQualityHandler.CODE_BAD_INDEX,
                ScrollQualityHandler.validateApplyEntry(equip, 0, (byte) 4),
                "还原卷 viewType=4 不得命中下标 0 的普通强化卷");
        assertEquals(ScrollQualityHandler.CODE_BAD_INDEX,
                ScrollQualityHandler.validateApplyEntry(equip, 1, (byte) 4),
                "纯白卷 viewType=5 不得命中下标 1 的普通强化卷");
        assertEquals(ScrollQualityHandler.CODE_NO_SLOTS,
                ScrollQualityHandler.validateApplyEntry(equip, 0, (byte) 0),
                "普通强化卷在 0 槽位必须被拒绝");
        assertEquals(ScrollQualityHandler.CODE_BAD_INDEX,
                ScrollQualityHandler.validateApplyEntry(equip, 8, (byte) 0),
                "回填 viewType 与条目不符必须拒绝");
        assertEquals(ScrollQualityHandler.CODE_BAD_INDEX,
                ScrollQualityHandler.validateApplyEntry(equip, -1, (byte) 4));
        assertEquals(ScrollQualityHandler.CODE_BAD_INDEX,
                ScrollQualityHandler.validateApplyEntry(equip, 99, (byte) 4));

        // 有槽位时全列表可见，下标 0 的普通强化卷与下标 8 的还原卷各自都能通过，错配仍被拒绝。
        equip.setUpgradeSlots((byte) 1);
        assertEquals(10, ScrollQualityHandler.scrollListEntries(equip).size());
        assertEquals(ScrollQualityHandler.CODE_OK,
                ScrollQualityHandler.validateApplyEntry(equip, 0, (byte) 0));
        assertEquals(ScrollQualityHandler.CODE_OK,
                ScrollQualityHandler.validateApplyEntry(equip, 8, (byte) 4));
        assertEquals(ScrollQualityHandler.CODE_BAD_INDEX,
                ScrollQualityHandler.validateApplyEntry(equip, 0, (byte) 4));
    }

    @Test
    void cleanSlateCapNeverExceedsTucPlusVicious() {
        Equip equip = new Equip(TEST_WEAPON, (short) -1);
        int tuc = ItemInformationProvider.getInstance().getEquipStats(TEST_WEAPON).get("tuc");
        int cap = tuc + equip.getVicious();
        EnchantScrollEntry cleanSlate = EnchantScrollEntry.纯白卷轴;
        assertEquals(5, cleanSlate.getViewType());
        int cleanSlateIndex = EnchantScrollEntry.getScrollList(1, true).indexOf(cleanSlate);
        assertTrue(cleanSlateIndex >= 0);

        // freeUpgradeCount + appliedScrollCount < tuc + vicious，达到上限必须拒绝且不再加槽
        equip.setUpgradeSlots((byte) cap);
        equip.setLevel((byte) 0);
        assertFalse(ItemInformationProvider.getInstance().canUseCleanSlate(equip));
        assertEquals(ScrollQualityHandler.CODE_NO_SLOTS,
                ScrollQualityHandler.validateApplyEntry(equip, cleanSlateIndex, (byte) 5));
        ScrollQualityHandler.applyAttributes(equip, cleanSlate, true);
        assertEquals(cap, equip.getUpgradeSlots(), "纯白卷不得突破 tuc + vicious");

        equip.setUpgradeSlots((byte) (cap - 1));
        assertTrue(ItemInformationProvider.getInstance().canUseCleanSlate(equip));
        assertEquals(ScrollQualityHandler.CODE_OK,
                ScrollQualityHandler.validateApplyEntry(equip, cleanSlateIndex, (byte) 5));
        ScrollQualityHandler.applyAttributes(equip, cleanSlate, true);
        assertEquals(cap, equip.getUpgradeSlots(), "成功一次后恰好到上限");
        assertFalse(ItemInformationProvider.getInstance().canUseCleanSlate(equip));
        ScrollQualityHandler.applyAttributes(equip, cleanSlate, true);
        assertEquals(cap, equip.getUpgradeSlots(), "到上限后再次成功也不得超槽");

        // 已砸卷次数 level 同样计入上限：3 + (cap-3) == cap 已达上限，3 + (cap-4) < cap 仍可用
        equip.setLevel((byte) 3);
        equip.setUpgradeSlots((byte) (cap - 3));
        assertFalse(ItemInformationProvider.getInstance().canUseCleanSlate(equip), "level + slots 已达上限");
        equip.setUpgradeSlots((byte) (cap - 4));
        assertTrue(ItemInformationProvider.getInstance().canUseCleanSlate(equip));
    }

    @Test
    void shieldScrollClassificationAndEquipFlags() {
        assertTrue(ItemConstants.isProtectionScroll(ItemConstants.PROTECTION_SCROLL));
        assertFalse(ItemConstants.isProtectionScroll(ItemConstants.SAFETY_SHIELD_SCROLL));
        assertTrue(ItemConstants.isSafetyShieldScroll(ItemConstants.SAFETY_SHIELD_SCROLL));
        assertFalse(ItemConstants.isSafetyShieldScroll(ItemConstants.PROTECTION_SCROLL));
        assertTrue(ItemConstants.isShieldScroll(2531000));
        assertTrue(ItemConstants.isShieldScroll(2532000));
        assertFalse(ItemConstants.isShieldScroll(2040000));

        assertTrue(ItemConstants.isWhiteScrollEquivalent(2340000));
        assertTrue(ItemConstants.isWhiteScrollEquivalent(2532000));
        assertFalse(ItemConstants.isWhiteScrollEquivalent(2531000));

        assertEquals(ItemConstants.SCROLL_PROTECTION, ItemConstants.shieldFlagOf(2531000));
        assertEquals(ItemConstants.WHITE_SCROLL_PROTECTION, ItemConstants.shieldFlagOf(2532000));
        assertEquals(0, ItemConstants.shieldFlagOf(2040000));

        Equip equip = new Equip(TEST_WEAPON, (short) -1);
        equip.setFlag(ItemConstants.UNTRADEABLE);
        assertFalse(ItemConstants.hasScrollProtection(equip.getFlag()));
        assertFalse(ItemConstants.hasWhiteScrollProtection(equip.getFlag()));
        assertTrue(ItemInformationProvider.applyShieldScroll(equip, 2531000));
        assertFalse(ItemInformationProvider.applyShieldScroll(equip, 2531000), "同级标记不得重复叠加");
        assertTrue(ItemConstants.hasScrollProtection(equip.getFlag()));
        assertTrue(ItemInformationProvider.applyShieldScroll(equip, 2532000));
        assertTrue(ItemConstants.hasWhiteScrollProtection(equip.getFlag()));
        assertFalse(ItemInformationProvider.applyShieldScroll(equip, 2040000));
        ItemInformationProvider.clearShieldFlags(equip);
        assertFalse(ItemConstants.hasScrollProtection(equip.getFlag()));
        assertFalse(ItemConstants.hasWhiteScrollProtection(equip.getFlag()));
        assertEquals(ItemConstants.UNTRADEABLE, equip.getFlag(), "清除护盾标记不得影响其他装备 flag");
    }

    @Test
    void scrollEquipWithIdHonorsProtectionAndSafetyShieldAndClearsFlags() {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        assertEquals(0, GameConfig.getServerInt("scroll_chance_rolls"), "离线单测须确定性走失败分支");

        // 无保护 + 必失败必诅咒 → 装备销毁（返回 null）
        Equip destroyed = new Equip(TEST_WEAPON, (short) -1);
        destroyed.setUpgradeSlots((byte) 3);
        assertNull(ii.scrollEquipWithId(destroyed, CURSED_SCROLL, false, 0, false));
        assertEquals(2, destroyed.getUpgradeSlots());

        // 保护卷 2531000：失败不销毁，但仍正常扣 1 升级槽；标记在一次砸卷后清除
        Equip protectedEquip = new Equip(TEST_WEAPON, (short) -1);
        protectedEquip.setUpgradeSlots((byte) 3);
        assertTrue(ItemInformationProvider.applyShieldScroll(protectedEquip, 2531000));
        assertSame(protectedEquip, ii.scrollEquipWithId(protectedEquip, CURSED_SCROLL, false, 0, false));
        assertEquals(2, protectedEquip.getUpgradeSlots());
        assertFalse(ItemConstants.hasScrollProtection(protectedEquip.getFlag()), "一次砸卷后清除保护卷标记");

        // 安全盾卷 2532000：失败不扣升级槽（与白卷同级）；标记在一次砸卷后清除
        Equip shielded = new Equip(TEST_WEAPON, (short) -1);
        shielded.setUpgradeSlots((byte) 3);
        assertTrue(ItemInformationProvider.applyShieldScroll(shielded, 2532000));
        assertSame(shielded, ii.scrollEquipWithId(shielded, SAFE_SCROLL, false, 0, false));
        assertEquals(3, shielded.getUpgradeSlots());
        assertFalse(ItemConstants.hasWhiteScrollProtection(shielded.getFlag()), "一次砸卷后清除安全盾标记");
        // 标记清除后，下一次失败正常扣槽
        assertSame(shielded, ii.scrollEquipWithId(shielded, SAFE_SCROLL, false, 0, false));
        assertEquals(2, shielded.getUpgradeSlots());

        // 两张护盾同时贴：失败既不销毁也不扣槽，两张标记一起清除
        Equip both = new Equip(TEST_WEAPON, (short) -1);
        both.setUpgradeSlots((byte) 3);
        assertTrue(ItemInformationProvider.applyShieldScroll(both, 2531000));
        assertTrue(ItemInformationProvider.applyShieldScroll(both, 2532000));
        assertSame(both, ii.scrollEquipWithId(both, CURSED_SCROLL, false, 0, false));
        assertEquals(3, both.getUpgradeSlots());
        assertFalse(ItemConstants.hasScrollProtection(both.getFlag()));
        assertFalse(ItemConstants.hasWhiteScrollProtection(both.getFlag()));

        // 客户端白卷标记（ws&2 → usingWhiteScroll=true）与 2532000 同级保护
        Equip white = new Equip(TEST_WEAPON, (short) -1);
        white.setUpgradeSlots((byte) 3);
        assertSame(white, ii.scrollEquipWithId(white, SAFE_SCROLL, true, 0, false));
        assertEquals(3, white.getUpgradeSlots());
    }

    @Test
    void spellTraceWzNodesExist() {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        assertTrue(ii.itemExists(4001832), "Item.wz/Etc/0400.img.xml 应有 04001832 节点");
        String name = ii.getName(4001832);
        assertNotNull(name, "String.wz/Etc.img.xml 应有 4001832 名称节点");
        assertTrue("咒语痕迹".equals(name) || "Spell Trace".equals(name), "4001832 名称应为咒语痕迹/Spell Trace，实际=" + name);
    }

    private static void setServerConfig(String key, int value) {
        JSONObject server = GameConfig.getConfig().getJSONObject("server");
        if (server == null) {
            server = new JSONObject();
            GameConfig.getConfig().put("server", server);
        }
        JSONObject global = server.getJSONObject("global");
        if (global == null) {
            global = new JSONObject();
            server.put("global", global);
        }
        JSONObject prop = global.getJSONObject(key);
        if (prop == null) {
            prop = new JSONObject();
            global.put(key, prop);
        }
        prop.put("value", value);
        prop.put("clazz", "java.lang.Integer");
    }
}
