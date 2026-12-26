package org.gms.reincarnation;

import org.gms.client.BuffStat;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.client.keybind.KeyBinding;
import org.gms.constants.game.GameConstants;
import org.gms.constants.skills.Beginner;
import org.gms.constants.skills.Evan;
import org.gms.constants.skills.Legend;
import org.gms.constants.skills.Noblesse;
import org.gms.server.maps.MapleMap;
import org.gms.util.PacketCreator;
import org.gms.server.TimerManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 轮回碑石/石碑：拥有指定装备或消耗品即获得「轮回」技能（专用 ID 1021 系），
 * 施放时在允许地图调用 {@link MapleMap#setDbg} 开启刷怪加成。
 */
public final class ReincarnationSupport {
    private static final Logger log = LoggerFactory.getLogger(ReincarnationSupport.class);

    public static final int EQUIP_BELT = 1132300;
    public static final int EQUIP_TOTEM = 1202193;
    public static final int EQUIP_ALT = 1602008;
    public static final int CONSUME_ITEM = 2430023;

    public static final Set<Integer> EQUIP_IDS = Set.of(EQUIP_BELT, EQUIP_TOTEM, EQUIP_ALT);

    /**
     * A2：消耗品石碑 buff 的生效到期时间（charId → 到期毫秒）。
     * 权限来源之一；buff 到期后不再算有权限。静态 map 按时间自愈（过期条目判定为无权限）。
     */
    private static final ConcurrentHashMap<Integer, Long> BUFF_UNTIL = new ConcurrentHashMap<>();

    private static final Set<Integer> RELEVANT_ITEMS;

    static {
        RELEVANT_ITEMS = Set.of(EQUIP_BELT, EQUIP_TOTEM, EQUIP_ALT, CONSUME_ITEM);
    }

    /** 英雄之回声（1005 系）：键位/宏若仍引用会在进图时 E_POINTER。 */
    private static final int[] LEGACY_ECHO_SKILL_IDS = {
            Beginner.ECHO_OF_HERO, Noblesse.ECHO_OF_HERO, Legend.ECHO_OF_HERO, Evan.ECHO_OF_HERO
    };

    private ReincarnationSupport() {}

    public static boolean isReincarnationEquip(int itemId) {
        return EQUIP_IDS.contains(itemId);
    }

    public static boolean isRelevantItem(int itemId) {
        return RELEVANT_ITEMS.contains(itemId);
    }

    public static boolean isReincarnationSkill(int skillId) {
        return ReincarnationSkills.isReincarnationSkill(skillId);
    }

    public static boolean isMapAllowed(int mapId) {
        return ReincarnationMapRules.isMapAllowed(mapId);
    }

    /**
     * A2 权限口径：只有「真正穿戴轮回装备」或「消耗品石碑 buff 生效中」才算有权限。
     * 背包里持有装备、持有消耗品但 buff 未生效/已过期，均不算——与 tooltip「穿戴后获得」一致，
     * 且保证卸下/到期/buff结束能回收技能与地图效果。
     */
    public static boolean hasReincarnationAccess(Character chr) {
        if (chr == null) {
            return false;
        }
        // 来源1：真正穿戴（EQUIPPED 容器负槽），不是背包持有
        for (int equipId : EQUIP_IDS) {
            if (chr.haveItemEquipped(equipId)) {
                return true;
            }
        }
        // 来源2：消耗品 buff 生效中
        Long until = BUFF_UNTIL.get(chr.getId());
        return until != null && until > System.currentTimeMillis();
    }

    public static void onInventoryChanged(Character chr) {
        if (chr == null) {
            return;
        }
        reconcile(chr);
    }

    public static void onInventoryChanged(Character chr, int itemId) {
        if (chr == null || !isRelevantItem(itemId)) {
            return;
        }
        reconcile(chr);
    }

    public static void onEquipped(Character chr, int itemId) {
        if (chr == null || !isRelevantItem(itemId)) {
            return;
        }
        syncSkill(chr, Announce.GRANTED, true);
    }

    public static void onUnequipped(Character chr, int itemId) {
        if (chr == null || !isRelevantItem(itemId)) {
            return;
        }
        reconcile(chr);
    }

    public static void onEquipChanged(Character chr) {
        if (chr == null) {
            return;
        }
        reconcile(chr);
    }

    /**
     * A2 统一对账：按当前权限刷新技能，并在彻底失去权限时移除该玩家的地图轮回效果。
     * 穿戴/卸下/背包变动/周期兜底/buff到期都走这里，保证技能与地图特效同步收放。
     */
    public static void reconcile(Character chr) {
        if (chr == null) {
            return;
        }
        syncSkill(chr, Announce.SILENT, true);
        if (!hasReincarnationAccess(chr)) {
            removeMapEffect(chr);
        }
    }

    /** 移除该玩家 owns 的地图轮回效果（owner 校验由 closeDbg 负责，不会误删他人）。 */
    private static void removeMapEffect(Character chr) {
        try {
            if (chr.getMap() != null && chr.getMap().isDbgActive()) {
                chr.getMap().closeDbg(chr);
            }
        } catch (Exception e) {
            log.warn("[Reincarnation] remove map effect failed char={}", chr.getId(), e);
        }
    }

    /** buff 到期或权限变化时调用：无权限则回收技能 + 移除地图效果。 */
    private static void revokeIfNoAccess(Character chr) {
        if (chr == null || hasReincarnationAccess(chr)) {
            return;
        }
        boolean hasSkill = false;
        for (int id : ReincarnationSkills.ALL_SKILL_IDS) {
            Skill s = SkillFactory.getSkill(id);
            if (s != null && chr.getSkillLevel(s) > 0) { hasSkill = true; break; }
        }
        if (hasSkill) {
            syncSkill(chr, Announce.REVOKED, true);
        }
        // 地图效果无论技能是否存在都要移除（购买 buff 期间可能未授予技能但仍召唤了 mob）
        removeMapEffect(chr);
    }

    public static void onLogin(Character chr) {
        if (chr == null) {
            return;
        }
        // 2026-12-11：清理 DB 残留键位/宏后**立即按装备权限授予轮回技能**。
        // 旧实现把授予延到 afterLoginPackets（getCharInfo 之后），导致登录技能表
        // (addSkillInfo) 不含 1021，客户端技能栏从登录起就没有该技能；
        // 之后再发 updateSkill 也依赖客户端 UISkillBook 重建，实测不稳定 → 玩家看不到技能。
        // 现在 1021 的 WZ（Skill/String/icon）两端都已部署，无需再延迟，
        // 授予提前到 getCharInfo 之前，让技能随登录技能表一次下发。
        boolean dirty = sanitizeCharacterBindings(chr);
        if (dirty) {
            persistSanitizedBindings(chr);
        }
        syncSkill(chr, Announce.SILENT, false);
    }

    /**
     * 周期权限刷新（挂 CharacterAutosaverTask）：装备/消耗品到期后玩家不下线也能回收技能。
     * 只在"当前无权限但仍有轮回技能"时回收，正常状态零发包、零抖动。
     */
    public static void refresh(Character chr) {
        if (chr == null || !chr.isLoggedIn()) {
            return;
        }
        // A2：无权限时连技能带地图效果一起回收（到期兜底）
        revokeIfNoAccess(chr);
    }

    /** getCharInfo / sendKeymap / sendMacros 之后调用：按装备授予轮回并必要时刷新键位。 */
    public static void afterLoginPackets(Character chr) {
        if (chr == null) {
            return;
        }
        syncSkill(chr, Announce.SILENT, true);
    }

    /**
     * 角色从 DB 载入内存后立刻清理（早于任何进图封包）。
     * 轮回技能 1021 系在客户端 WZ 未部署前不得出现在键位/宏里，否则 KeyConfig 绘制 E_POINTER。
     */
    public static void sanitizeOnCharacterLoad(Character chr) {
        if (chr == null) {
            return;
        }
        if (sanitizeCharacterBindings(chr)) {
            persistSanitizedBindings(chr);
        }
    }

    private enum Announce {
        SILENT, GRANTED, REVOKED
    }

    private static boolean sanitizeCharacterBindings(Character chr) {
        boolean changed = sanitizeUnsafeSkillGrants(chr);
        changed |= sanitizeLegacyEchoBindings(chr);
        changed |= sanitizeReincarnationBindings(chr);
        if (changed) {
            logKeymapDiagnostics(chr, "sanitize");
        }
        return changed;
    }

    /**
     * 回收轮回技能：绝不发 level=-1 的 UPDATE_SKILLS 包。
     * 旧实现 changeSkillLevel(s,-1,0,-1) 让客户端 skillbook 留下 level=-1 空壳，
     * 技能栏/键位据此施放 → get_stats(-1) 全 0 → 双击/按键闪退（2026-12-09 真机实证）。
     * 改为：内存直接 remove + DB 删 + 发 level=0 包。
     * level=0 在客户端无论新旧 exe 都会隐藏技能（新 exe erase/旧 exe invisible&&masterlevel==0），
     * 且不产生 -1 空壳，从服务端源头杜绝闪退。
     */
    private static void revokeReincarnationSkill(Character chr, Skill s) {
        if (s == null || chr == null) {
            return;
        }
        chr.revokeReincarnationSkill(s);
    }

    /** 从 DB/内存剥离回声与轮回技能行；轮回在 onLogin/sync 时按权限仅在内存重授。 */
    private static boolean sanitizeUnsafeSkillGrants(Character chr) {
        boolean changed = false;
        for (int id : LEGACY_ECHO_SKILL_IDS) {
            Skill s = SkillFactory.getSkill(id);
            if (s != null && chr.getSkillLevel(s) > 0) {
                chr.changeSkillLevel(s, (byte) -1, 0, -1);
                changed = true;
            }
        }
        for (int id : ReincarnationSkills.ALL_SKILL_IDS) {
            Skill s = SkillFactory.getSkill(id);
            if (s != null && chr.getSkillLevel(s) > 0) {
                revokeReincarnationSkill(chr, s);
                changed = true;
            }
        }
        return changed;
    }

    private static void persistSanitizedBindings(Character chr) {
        try {
            chr.saveCharToDB();
            log.info("Persisted sanitized keymap/macros for char id={} name={}", chr.getId(), chr.getName());
        } catch (Exception e) {
            log.warn("Failed to persist sanitized bindings for char id={}", chr.getId(), e);
        }
    }

    private static void syncSkill(Character chr, Announce announce, boolean pushKeymap) {
        stripLegacyPqAndEchoGrants(chr);

        final boolean hasAccess = hasReincarnationAccess(chr);
        final int skillId = ReincarnationSkills.skillIdFor(chr);
        final Skill skill = SkillFactory.getSkill(skillId);
        if (skill == null) {
            sanitizeCharacterBindings(chr);
            return;
        }

        boolean keymapChanged = sanitizeCharacterBindings(chr);

        if (hasAccess) {
            final boolean newlyGranted = chr.getSkillLevel(skill) <= 0;
            if (newlyGranted) {
                chr.changeSkillLevel(skill, (byte) 1, 1, -1);
            }
            removeOtherLineReincarnationSkills(chr, skillId);
            keymapChanged |= sanitizeReincarnationKeybindings(chr, skillId);
            if (announce == Announce.GRANTED && newlyGranted) {
                chr.dropMessage(5, "已获得「轮回」技能（新手栏）。请打开技能栏或键盘设置自行绑定。请在野外/训练场施放。");
            }
        } else {
            removeAllReincarnationSkills(chr);
            keymapChanged |= clearReincarnationKeybindings(chr);
            if (announce == Announce.REVOKED) {
                chr.dropMessage(6, "已失去「轮回」技能（需持有轮回碑石或轮回石碑）。");
            }
        }

        if (pushKeymap && keymapChanged) {
            chr.sendKeymap();
        }
    }

    private static void removeAllReincarnationSkills(Character chr) {
        for (int id : ReincarnationSkills.ALL_SKILL_IDS) {
            Skill s = SkillFactory.getSkill(id);
            if (s != null && chr.getSkillLevel(s) > 0) {
                revokeReincarnationSkill(chr, s);
            }
        }
    }

    private static void removeOtherLineReincarnationSkills(Character chr, int keepSkillId) {
        for (int id : ReincarnationSkills.ALL_SKILL_IDS) {
            if (id == keepSkillId) {
                continue;
            }
            Skill s = SkillFactory.getSkill(id);
            if (s != null && chr.getSkillLevel(s) > 0) {
                revokeReincarnationSkill(chr, s);
            }
        }
    }

    /** 清键位/宏里残留的英雄之回声（1005 系），避免进图绘制快捷键时 E_POINTER。 */
    private static boolean sanitizeLegacyEchoBindings(Character chr) {
        boolean changed = false;
        // 遍历中 changeKeybinding 会改同一 keymap → ConcurrentModificationException。先收集后改。
        java.util.List<Integer> toClear = new ArrayList<>();
        for (var entry : chr.getKeymap().entrySet()) {
            KeyBinding kb = entry.getValue();
            if (kb != null && kb.getType() == 1 && GameConstants.isLegacyEchoSkill(kb.getAction())) {
                toClear.add(entry.getKey());
            }
        }
        for (Integer k : toClear) { chr.changeKeybinding(k, new KeyBinding(0, 0)); changed = true; }
        for (int i = 0; i < 5; i++) {
            var macro = chr.getSkillMacro(i);
            if (macro == null) {
                continue;
            }
            if (GameConstants.isLegacyEchoSkill(macro.getSkill1())) {
                macro.setSkill1(0);
                changed = true;
            }
            if (GameConstants.isLegacyEchoSkill(macro.getSkill2())) {
                macro.setSkill2(0);
                changed = true;
            }
            if (GameConstants.isLegacyEchoSkill(macro.getSkill3())) {
                macro.setSkill3(0);
                changed = true;
            }
        }
        return changed;
    }

    /** 清键位/宏里残留的轮回技能；客户端 WZ 未部署时绘制会 E_POINTER。 */
    private static boolean sanitizeReincarnationBindings(Character chr) {
        boolean changed = false;
        // 2026-12-12 选角崩溃真因：遍历 keymap 时 changeKeybinding 修改同一 map → CME。先收集后改。
        java.util.List<Integer> toClear = new ArrayList<>();
        for (var entry : chr.getKeymap().entrySet()) {
            KeyBinding kb = entry.getValue();
            if (kb != null && kb.getType() == 1 && isReincarnationSkill(kb.getAction())) {
                toClear.add(entry.getKey());
            }
        }
        for (Integer k : toClear) { chr.changeKeybinding(k, new KeyBinding(0, 0)); changed = true; }
        for (int i = 0; i < 5; i++) {
            var macro = chr.getSkillMacro(i);
            if (macro == null) {
                continue;
            }
            if (isReincarnationSkill(macro.getSkill1())) {
                macro.setSkill1(0);
                changed = true;
            }
            if (isReincarnationSkill(macro.getSkill2())) {
                macro.setSkill2(0);
                changed = true;
            }
            if (isReincarnationSkill(macro.getSkill3())) {
                macro.setSkill3(0);
                changed = true;
            }
        }
        return changed;
    }

    private static void logKeymapDiagnostics(Character chr, String phase) {
        List<Integer> keymapSkills = new ArrayList<>();
        List<Integer> macroSkills = new ArrayList<>();
        List<Integer> issues = new ArrayList<>();
        for (var entry : chr.getKeymap().entrySet()) {
            KeyBinding kb = entry.getValue();
            if (kb == null || kb.getType() != 1 || kb.getAction() <= 0) {
                continue;
            }
            keymapSkills.add(kb.getAction());
            if (GameConstants.isLegacyEchoSkill(kb.getAction()) || isReincarnationSkill(kb.getAction())) {
                issues.add(kb.getAction());
            }
        }
        for (int i = 0; i < 5; i++) {
            var macro = chr.getSkillMacro(i);
            if (macro == null) {
                continue;
            }
            for (int sid : new int[]{macro.getSkill1(), macro.getSkill2(), macro.getSkill3()}) {
                if (sid <= 0) {
                    continue;
                }
                macroSkills.add(sid);
                if (GameConstants.isLegacyEchoSkill(sid) || isReincarnationSkill(sid)) {
                    issues.add(sid);
                }
            }
        }
        List<Integer> heldSkills = new ArrayList<>();
        for (var entry : chr.getSkills().entrySet()) {
            if (entry.getValue().skillLevel > 0) {
                int sid = entry.getKey().getId();
                heldSkills.add(sid);
                if (GameConstants.isLegacyEchoSkill(sid) || isReincarnationSkill(sid)) {
                    issues.add(sid);
                }
            }
        }
        log.info("Keymap diag [{}] char id={} name={} keymapSkills={} macroSkills={} heldSkills={} issues={}",
                phase, chr.getId(), chr.getName(), keymapSkills, macroSkills, heldSkills, issues);
    }

    /** 已有轮回绑定时对齐职业线技能 ID；不自动占 F11。 */
    private static boolean sanitizeReincarnationKeybindings(Character chr, int skillId) {
        boolean changed = false;
        java.util.List<Integer> toAlign = new ArrayList<>();
        for (var entry : chr.getKeymap().entrySet()) {
            KeyBinding kb = entry.getValue();
            if (kb != null && kb.getType() == 1 && isReincarnationSkill(kb.getAction())
                    && kb.getAction() != skillId) {
                toAlign.add(entry.getKey());
            }
        }
        for (Integer k : toAlign) { chr.changeKeybinding(k, new KeyBinding(1, skillId)); changed = true; }
        return changed;
    }

    private static boolean clearReincarnationKeybindings(Character chr) {
        boolean changed = false;
        java.util.List<Integer> toClear = new ArrayList<>();
        for (var entry : chr.getKeymap().entrySet()) {
            KeyBinding kb = entry.getValue();
            if (kb != null && kb.getType() == 1 && isReincarnationSkill(kb.getAction())) {
                toClear.add(entry.getKey());
            }
        }
        for (Integer k : toClear) { chr.changeKeybinding(k, new KeyBinding(0, 0)); changed = true; }
        return changed;
    }

    /** 清掉历史上误发的 PQ 技能、宇宙船，以及旧版劫持的英雄之回声。 */
    private static void stripLegacyPqAndEchoGrants(Character chr) {
        for (int id : new int[]{
                Beginner.BAMBOO_RAIN, Noblesse.BAMBOO_RAIN, Legend.BAMBOO_THRUST, Evan.BAMBOO_THRUST,
                Beginner.INVINCIBLE_BARRIER, 10001010, 20001010, 20011010,
                Beginner.POWER_EXPLOSION, 10001011, 20001011, 20011011,
                Beginner.SPACESHIP, 10001013, 20001013, 20011013,
                Beginner.ECHO_OF_HERO, Noblesse.ECHO_OF_HERO, Legend.ECHO_OF_HERO, Evan.ECHO_OF_HERO
        }) {
            Skill s = SkillFactory.getSkill(id);
            // 仅清 level=1 且 master=1 的误发副本，避免误删玩家任务获得的回声
            if (s != null && chr.getSkillLevel(s) == 1 && chr.getMasterLevel(s) == 1) {
                chr.changeSkillLevel(s, (byte) -1, 0, -1);
            }
        }
    }

    public static boolean tryHandleSkill(Client c, Character chr, int skillId) {
        if (chr == null || !isReincarnationSkill(skillId)) {
            return false;
        }
        if (!hasReincarnationAccess(chr)) {
            chr.dropMessage(5, "需要持有轮回碑石或轮回石碑才能使用「轮回」技能。");
            c.sendPacket(PacketCreator.enableActions());
            return true;
        }
        return tryActivate(c, chr);
    }

    /** 脚本/技能共用：地图校验 + 召唤轮回。 */
    public static boolean tryActivate(Character chr) {
        if (chr == null || chr.getClient() == null) {
            return false;
        }
        return tryActivate(chr.getClient(), chr);
    }

    public static boolean tryActivate(Client c, Character chr) {
        final int mapId = chr.getMapId();
        if (!isMapAllowed(mapId)) {
            chr.dropMessage(5, "您当前所在的地图无法使用此功能。（地图ID:" + mapId + "）");
            c.sendPacket(PacketCreator.enableActions());
            return false;
        }
        if (chr.getMap() == null) {
            c.sendPacket(PacketCreator.enableActions());
            return false;
        }
        boolean ok = chr.getMap().setDbg(chr);
        c.sendPacket(PacketCreator.enableActions());
        return ok;
    }

    /** 消耗品石碑：成功激活后才扣道具。 */
    public static boolean tryActivateConsume(Character chr, int itemId) {
        if (chr == null || itemId != CONSUME_ITEM) {
            return false;
        }
        // A2：消耗品石碑本身就是权限来源，使用后给 buff；不再要求"已有权限"才能用。
        // 道具是否存在由 UseItemHandler 保证，这里只校验背包数量兜底。
        if (chr.getItemQuantity(CONSUME_ITEM, false) <= 0) {
            chr.dropMessage(5, "需要持有轮回石碑才能使用。");
            return false;
        }
        final int mapId = chr.getMapId();
        if (!isMapAllowed(mapId)) {
            chr.dropMessage(5, "您当前所在的地图无法使用此功能。（地图ID:" + mapId + "）");
            return false;
        }
        if (chr.getMap() == null) {
            return false;
        }
        if (!chr.getMap().setDbg(chr)) {
            return false;
        }
        InventoryManipulator.removeById(chr.getClient(), org.gms.client.inventory.InventoryType.USE,
                itemId, 1, false, true);

        // 2026-12-11 B：消耗品轮回 = 玩家 buff（图标=消耗道具图标，时长=药品效果时间）。
        // giveBuff(-itemid, durationMs, statups)：客户端 UIBuffList.cpp:58-63 对负数 buffid
        // 走 ItemData::get(-buffid).get_icon(true)，即石碑图标 + 倒计时；无实际属性加成，
        // 用 WATK=0 占位 statup（对齐 StatEffect.java:1417 范式）。
        final long durationMs = MapleMap.getReincarnationDurationMs();
        chr.sendPacket(PacketCreator.giveBuff(-itemId, (int) durationMs,
                Collections.singletonList(new org.gms.util.Pair<>(BuffStat.WATK, 0))));

        // A2：记录 buff 生效到期时间（权限来源之一），并立即授予技能。
        BUFF_UNTIL.put(chr.getId(), System.currentTimeMillis() + durationMs);
        syncSkill(chr, Announce.GRANTED, true);

        // A2：buff 到期时统一对账——无权限则回收技能 + 移除地图轮回效果。
        TimerManager.getInstance().schedule(() -> {
            try {
                BUFF_UNTIL.remove(chr.getId());
                revokeIfNoAccess(chr);
            } catch (Exception e) {
                log.warn("[Reincarnation] expire revoke failed char={}", chr.getId(), e);
            }
        }, durationMs);
        return true;
    }
}
