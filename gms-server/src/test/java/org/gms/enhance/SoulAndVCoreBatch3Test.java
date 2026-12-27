package org.gms.enhance;

import org.gms.client.Character;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.VCoreSkillEntry;
import org.gms.combat.provider.CombatProfileService;
import org.gms.combat.provider.SoulStatProvider;
import org.gms.combat.stat.CombatStatModifier;
import org.gms.combat.stat.CombatStatProfile;
import org.gms.combat.stat.CombatStatType;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.server.channel.handlers.EnhanceConfig7;
import org.gms.net.server.channel.handlers.VCoreHandler;
import org.gms.net.packet.Packet;
import org.gms.server.SoulWeaponService;
import org.gms.service.VCoreService;
import org.gms.dao.VCoreDAO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.mockStatic;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 高版本装备强化全链路重构第三批纯 JUnit 5 单测（不依赖 MySQL）。
 * 覆盖灵魂武器卷轴/宝珠/冲突消除/属性生效，以及 V 矩阵 vcoreid 合法性、技能等级、
 * 强化核心终伤与无视、制作/锁定/批量分解/栏位点数的真实数值链路。
 */
class SoulAndVCoreBatch3Test {

    private static final int TEST_WEAPON = 1302248;
    private static final int TEST_SKILL = 400011001;

    private MockedStatic<VCoreDAO> dao;

    @BeforeEach
    void offlineVCoreStorage() {
        dao = mockStatic(VCoreDAO.class);
        dao.when(() -> VCoreDAO.loadAll(anyInt(), anyInt(), any(), any(), any(), any())).thenAnswer(inv -> {
            Consumer<List<VCoreSkillEntry>> cores = inv.getArgument(2);
            IntConsumer fragments = inv.getArgument(3);
            Consumer<int[]> slots = inv.getArgument(4);
            IntConsumer points = inv.getArgument(5);
            cores.accept(List.of());
            fragments.accept(0);
            slots.accept(new int[VCoreService.SLOT_MAX]);
            points.accept(0);
            return true;
        });
        dao.when(() -> VCoreDAO.saveAll(anyInt(), anyList(), anyInt(), any(int[].class))).thenReturn(true);
    }

    @AfterEach
    void clearOfflineVCoreStorage() {
        VCoreService.clear(90001, 91001, 91002, 91003);
        dao.close();
    }

    // -------------------------------------------------------------------------
    // 1. 灵魂武器
    // -------------------------------------------------------------------------

    @Test
    void soulScrollUnlocksWeaponSlotAndOrbRollsOptionAndSkill() {
        OfflineSpringContext.ensure();
        Equip weapon = new Equip(TEST_WEAPON, (short) -1);
        assertEquals(0, weapon.getSoulEnchanter());
        assertEquals(0, weapon.getSoulOption());
        assertEquals(0, weapon.getSoulSkill());

        // 宝珠在灵魂槽未解锁时必须失败
        assertEquals(SoulWeaponService.RESULT_NOT_UNLOCKED,
                SoulWeaponService.applyOrb(weapon, 2591000, new Random(1)));

        // 卷轴仅武器可用
        Equip armor = new Equip(1000000, (short) -1);
        assertEquals(SoulWeaponService.RESULT_NOT_WEAPON,
                SoulWeaponService.applyScroll(armor, 2590007));
        assertEquals(SoulWeaponService.RESULT_INVALID_ITEM,
                SoulWeaponService.applyScroll(weapon, 5062102));

        int scrollId = 2590007;
        assertEquals(SoulWeaponService.RESULT_OK, SoulWeaponService.applyScroll(weapon, scrollId));
        assertEquals(scrollId, weapon.getSoulEnchanter());

        // 宝珠按词条池抽取：soulOption / soulSkill / soul 同步写入
        int orbId = 2591234;
        assertEquals(SoulWeaponService.RESULT_OK,
                SoulWeaponService.applyOrb(weapon, orbId, new Random(3)));
        assertTrue(weapon.getSoulOption() >= 1 && weapon.getSoulOption() <= SoulWeaponService.SOUL_OPTIONS.size());
        SoulWeaponService.SoulOption opt = SoulWeaponService.getOption(weapon.getSoulOption());
        assertNotNull(opt);
        assertEquals(opt.skillId(), weapon.getSoulSkill());
        assertEquals(opt, SoulWeaponService.getOptionBySkill(weapon.getSoulSkill()));

        // copy() / inherit() 必须保留 3 列
        Equip copied = (Equip) weapon.copy();
        assertEquals(scrollId, copied.getSoulEnchanter());
        assertEquals(weapon.getSoulOption(), copied.getSoulOption());
        assertEquals(weapon.getSoulSkill(), copied.getSoulSkill());
        Equip inherited = new Equip(TEST_WEAPON, (short) -1);
        inherited.inherit(weapon);
        assertEquals(scrollId, inherited.getSoulEnchanter());
        assertEquals(weapon.getSoulOption(), inherited.getSoulOption());
        assertEquals(weapon.getSoulSkill(), inherited.getSoulSkill());
    }

    @Test
    void soulOrbIdRangesAndBlackCube5062102ConflictRemoved() {
        assertTrue(SoulWeaponService.isSoulScroll(2590000));
        assertTrue(SoulWeaponService.isSoulScroll(2590018));
        assertFalse(SoulWeaponService.isSoulScroll(2590019));
        assertTrue(SoulWeaponService.isSoulOrb(2591000));
        assertTrue(SoulWeaponService.isSoulOrb(2591999));
        assertFalse(SoulWeaponService.isSoulOrb(2592000));
        assertTrue(SoulWeaponService.isSoulOrb(5062101));
        assertTrue(SoulWeaponService.isSoulOrb(5062113));
        // 5062102 与黑魔方冲突：服务端判定时必须排除，且魂池/旧魂列表均不得含它
        assertFalse(SoulWeaponService.isSoulOrb(5062102), "5062102 必须与黑魔方解绑，不再属灵魂宝珠");
        assertFalse(SoulWeaponService.LEGACY_ORB_IDS.contains(5062102));
        assertFalse(contains(EnhanceConfig7.SOUL_RESULT_IDS, 5062102));
        assertTrue(SoulWeaponService.SOUL_OPTIONS.size() >= 8);
        assertEquals("attackPercent", SoulWeaponService.SOUL_OPTIONS.get(0).key());
        assertEquals("magicAttackPercent", SoulWeaponService.SOUL_OPTIONS.get(1).key());
        assertEquals("bossDamage", SoulWeaponService.SOUL_OPTIONS.get(2).key());
        assertEquals("ignorePdr", SoulWeaponService.SOUL_OPTIONS.get(3).key());
        assertEquals("critRate", SoulWeaponService.SOUL_OPTIONS.get(4).key());
        assertEquals("allStatPercent", SoulWeaponService.SOUL_OPTIONS.get(5).key());
        assertEquals("watk", SoulWeaponService.SOUL_OPTIONS.get(6).key());
        assertEquals("matk", SoulWeaponService.SOUL_OPTIONS.get(7).key());
    }

    @Test
    void soulStatProviderAndChargeAffectCombatProfile() {
        assertEquals(0, SoulWeaponService.chargeAttackBonus(0));
        assertEquals(20, SoulWeaponService.chargeAttackBonus(1000));
        assertEquals(20, SoulWeaponService.chargeAttackBonus(9999));
        assertEquals(10, SoulWeaponService.chargeAttackBonus(500));

        Equip weapon = new Equip(TEST_WEAPON, (short) -11);
        SoulWeaponService.applyScroll(weapon, 2590001);
        // 固定选 3 号词条 Boss 伤(+10%)，同时验证 SoulStatProvider 生效
        weapon.setSoulOption(3);
        weapon.setSoulSkill(SoulWeaponService.getOption(3).skillId());
        weapon.setSoul(2591000);
        VCoreService.clear(90001, 91001);
        Character chr = offlineCharacter(90001, weapon);
        chr.setSoulCharge(1000);

        List<CombatStatModifier> mods = new SoulStatProvider().provide(chr);
        assertTrue(mods.stream().anyMatch(m -> m.type() == CombatStatType.BOSS_DAM_R && m.value() == 10),
                "灵魂宝珠 Boss 伤词条必须产出 BOSS_DAM_R=10");

        CombatStatProfile profile = CombatProfileService.resolve(chr);
        assertEquals(10, profile.bossDamR);
        assertEquals(1000, chr.getSoulCharge());
        assertEquals(SoulWeaponService.getOption(3).skillId(), SoulWeaponService.castSoulSkill(chr));
        assertEquals(750, chr.getSoulCharge());
        assertEquals(0, SoulWeaponService.castSoulSkill(chr, 999999), "非灵魂技能不得扣充能");
        assertEquals(750, chr.getSoulCharge());
        assertEquals(SoulWeaponService.getOption(3).skillId(), SoulWeaponService.castSoulSkill(chr, SoulWeaponService.getOption(3).skillId()));
        assertEquals(500, chr.getSoulCharge());
    }

    // -------------------------------------------------------------------------
    // 2. V 矩阵
    // -------------------------------------------------------------------------

    @Test
    void ensureInitialCoresProduceLegalTypeAndNoOverflow() {
        int cid = 91001;
        VCoreService.clear(cid);
        VCoreService.gainFragments(cid, 5000);
        int count = VCoreService.ensureInitialCores(cid, List.of(400011001, 400011047, 400011054));
        assertEquals(3, count);
        for (VCoreSkillEntry e : VCoreService.getCores(cid)) {
            assertEquals(2, e.getSlot());
            assertEquals(VCoreService.INITIAL_CORE_LEVEL, e.getLevel());
            assertTrue(e.getType() == 0 || e.getType() == 1 || e.getType() == 2,
                    "vcoreid=" + e.getVcoreid() + " 不得溢出为 type=" + e.getType());
            assertFalse(e.getType() == 39, "修复 400011xxx 直接当 vcoreid 的 type=39 溢出 Bug");
        }
        assertEquals(0, VCoreService.makeCoreId(VCoreService.TYPE_SKILL, 100) / 10000000 - 1);
        assertEquals(1, VCoreService.makeCoreId(VCoreService.TYPE_ENCHANT, 100) / 10000000 - 1);
        assertEquals(2, VCoreService.makeCoreId(VCoreService.TYPE_SPECIAL, 100) / 10000000 - 1);
        // 幂等：重复调用不再追加
        assertEquals(0, VCoreService.ensureInitialCores(cid, List.of(400011001)));
    }

    @Test
    void equippedCoreBoostsSkillLevelAndEnchantFinalDamageAndIgnorePdr() {
        int cid = 91002;
        // 隔离同测类内其它用例（如 ensureInitialCores 对 400011001 的覆盖核心）
        VCoreService.clear(91002, 91001);
        VCoreService.clear(cid);
        VCoreService.gainFragments(cid, 10000);

        // 技能核心：level=20 + 栏位 extend=5 → +25 技能等级
        VCoreSkillEntry skillCore = new VCoreSkillEntry(
                VCoreService.makeCoreId(VCoreService.TYPE_SKILL, 1), 20, 0,
                TEST_SKILL, 0, 0, -1L, 2, 4, 0);
        // 强化核心：level=60 → +120% 终伤 + 20% 无视（≥40 级）
        VCoreSkillEntry enchantCore = new VCoreSkillEntry(
                VCoreService.makeCoreId(VCoreService.TYPE_ENCHANT, 1), 60, 0,
                TEST_SKILL, 0, 0, -1L, 2, 5, 0);
        VCoreService.addCore(cid, skillCore);
        VCoreService.addCore(cid, enchantCore);
        VCoreService.getSlotExtend(cid)[4] = 5;

        assertEquals(25, VCoreService.getEquippedSkillBonus(cid, TEST_SKILL));
        assertEquals(120, VCoreService.getBoostFinalDamagePercent(cid, TEST_SKILL));
        assertEquals(20, VCoreService.getBoostIgnorePdr(cid, TEST_SKILL));
        assertEquals(0, VCoreService.getBoostFinalDamagePercent(cid, 400011999));

        // Character.getSkillLevel 接入：基础 30 + 25 = 55，上限 60
        Character chr = offlineCharacter(cid, null);
        Skill skill = ensureTestSkill(TEST_SKILL);
        chr.changeSkillLevel(skill, (byte) 30, (byte) 30, -1L);
        assertEquals(55, chr.getSkillLevel(TEST_SKILL));
        assertEquals(55, chr.getSkillLevel(skill));
        chr.changeSkillLevel(skill, (byte) 60, (byte) 60, -1L);
        assertEquals(60, chr.getSkillLevel(TEST_SKILL));

        // CombatProfileService 接入终伤/无视
        CombatStatProfile profile = CombatProfileService.resolve(chr);
        assertTrue(profile.finalDamageSources.contains(120), "强化核心终伤 +120% 应进入 Profile");
        assertEquals(20, profile.ignorePDR);
        Packet list = VCoreHandler.listPacket(chr);
        assertNotNull(list);
    }

    @Test
    void craftLockDecomposeBatchAndSlotEnhancePointsValidation() {
        int cid = 91003;
        VCoreService.clear(cid);
        VCoreService.gainFragments(cid, 2000);

        // 制作技能核心 140 碎片
        int skillCoreId = VCoreService.makeCoreId(VCoreService.TYPE_SKILL, 7);
        assertEquals(VCoreService.CODE_OK, VCoreService.craft(cid, skillCoreId, 2, TEST_SKILL));
        assertEquals(2000 - 2 * VCoreService.CRAFT_SKILL_CORE_COST, VCoreService.getFragments(cid));
        assertEquals(2, VCoreService.getCores(cid).size());
        assertEquals(VCoreService.CODE_NO_MATERIAL, VCoreService.craft(cid, skillCoreId, 100, TEST_SKILL));

        // 锁定：锁定核心不可分解
        VCoreSkillEntry first = VCoreService.getCores(cid).get(0);
        int oid = first.getInstanceId();
        assertEquals(VCoreService.CODE_OK, VCoreService.setLock(cid, oid, true));
        assertEquals(1, VCoreService.findById(cid, oid).getLock());
        assertEquals(-1, VCoreService.decompose(cid, oid), "锁定核心不得分解");
        assertEquals(VCoreService.CODE_OK, VCoreService.setLock(cid, oid, false));

        // 批量分解 2 枚：未锁定核心产出碎片
        int before = VCoreService.getFragments(cid);
        int other = VCoreService.getCores(cid).get(1).getInstanceId();
        assertEquals(-1, VCoreService.decomposeBatch(cid, List.of(oid, oid)));
        assertEquals(2, VCoreService.getCores(cid).size());
        assertEquals(before, VCoreService.getFragments(cid));
        int pieces = VCoreService.decomposeBatch(cid, List.of(oid, other));
        assertTrue(pieces > 0);
        assertEquals(before + pieces, VCoreService.getFragments(cid));
        assertTrue(VCoreService.getCores(cid).isEmpty());

        // 栏位强化点数 = max(0, level - 200)：199 级 0 点拒绝，201 级 1 点通过，再强化 1 次拒绝
        Character chr = offlineCharacter(cid, null);
        chr.setLevel(199);
        assertEquals(0, VCoreService.availableMatrixPoints(chr));
        assertEquals(VCoreService.CODE_NO_POINTS, VCoreService.enhanceSlot(chr, 4));
        chr.setLevel(201);
        assertEquals(1, VCoreService.availableMatrixPoints(chr));
        assertEquals(VCoreService.CODE_OK, VCoreService.enhanceSlot(chr, 4));
        assertEquals(1, VCoreService.getSlotExtend(cid)[4]);
        assertEquals(VCoreService.CODE_NO_POINTS, VCoreService.enhanceSlot(chr, 4));

        // 旧版扩栏未开放，不得占用强化点。action=9 依角色剩余点数强化。
        assertEquals(VCoreService.CODE_INVALID_STATE, VCoreService.unlockSlot(cid, 6));
        assertEquals(VCoreService.CODE_NO_POINTS, VCoreService.enhanceSlot(chr, 6));
        chr.setLevel(202);
        assertEquals(VCoreService.CODE_OK, VCoreService.enhanceSlot(chr, 6));
        assertEquals(1, VCoreService.getSlotExtend(cid)[6]);
        assertEquals(0, VCoreService.remainingMatrixPoints(chr));
        assertEquals(VCoreService.CODE_OK, VCoreService.craft(cid, skillCoreId, 1, TEST_SKILL));
        VCoreSkillEntry fresh = VCoreService.getCores(cid).get(0);
        assertEquals(VCoreService.CODE_OK, VCoreService.equip(cid, fresh.getInstanceId(), -1, 4));
        assertEquals(VCoreService.CODE_OK, VCoreService.moveCore(cid, fresh.getInstanceId(), 6));
        assertEquals(6, VCoreService.findById(cid, fresh.getInstanceId()).getIndex());
        assertEquals(VCoreService.CODE_OK, VCoreService.resetSlot(cid, 6));
        assertEquals(1, VCoreService.findById(cid, fresh.getInstanceId()).getSlot());
        assertEquals(0, VCoreService.getSlotExtend(cid)[6]);
        assertEquals(1, VCoreService.remainingMatrixPoints(chr));

        // 经验/碎片分档表（BWiki 高版本分档，非线性占位）
        assertTrue(VCoreService.nextExpForLevel(0, 40) > VCoreService.nextExpForLevel(0, 9));
        assertTrue(VCoreService.extractForLevel(0, 60) > VCoreService.extractForLevel(0, 10));
    }

    private static boolean contains(int[] arr, int v) {
        for (int x : arr) {
            if (x == v) {
                return true;
            }
        }
        return false;
    }

    /** 离线环境无 Skill.wz 时向 SkillFactory 注入测试用 Skill 实例，保证 getSkillLevel/Skill 重载同路径可测。 */
    @SuppressWarnings("unchecked")
    private static Skill ensureTestSkill(int skillId) {
        Skill skill = SkillFactory.getSkill(skillId);
        if (skill != null) {
            return skill;
        }
        skill = new Skill(skillId);
        try {
            Field field = SkillFactory.class.getDeclaredField("skills");
            field.setAccessible(true);
            ((Map<Integer, Skill>) field.get(null)).put(skillId, skill);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return skill;
    }

    /** 通过反射构造离线 Character（私有无参构造 + 注入 id）+ 放置穿戴武器。 */
    private static Character offlineCharacter(int cid, Equip weapon) {
        OfflineSpringContext.ensure();
        try {
            var ctor = Character.class.getDeclaredConstructor();
            ctor.setAccessible(true);
            Character chr = ctor.newInstance();
            chr.setId(cid);
            if (weapon != null) {
                chr.getInventory(InventoryType.EQUIPPED).addItemFromDB(weapon);
            }
            return chr;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
