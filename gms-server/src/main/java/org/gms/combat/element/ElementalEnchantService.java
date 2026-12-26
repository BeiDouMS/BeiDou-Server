package org.gms.combat.element;

import com.mybatisflex.core.query.QueryWrapper;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.gms.client.BuffStat;
import org.gms.client.Character;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.constants.skills.Paladin;
import org.gms.constants.skills.WhiteKnight;
import org.gms.dao.entity.CharacterElementStateDO;
import org.gms.dao.entity.EquipElementEnchantDO;
import org.gms.dao.mapper.CharacterElementStateMapper;
import org.gms.dao.mapper.EquipElementEnchantMapper;
import org.gms.dao.mapper.ItemStoreMapper;
import org.gms.manager.ServerManager;
import org.gms.net.packet.Packet;
import org.gms.server.maps.MapleMap;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.gms.dao.entity.table.CharacterElementStateDOTableDef.CHARACTER_ELEMENT_STATE_D_O;
import static org.gms.dao.entity.table.EquipElementEnchantDOTableDef.EQUIP_ELEMENT_ENCHANT_D_O;

/**
 * 元素附魔与左轮状态权威服务：登录加载/缓存、装备穿脱重算、切弹 CD 与解锁校验、
 * 附魔/解锁持久化、0x374B/0x374D/0x374E 同步下发，以及圣骑士 WK_CHARGE 联动。
 *
 * <p>遗留代码经 {@code ServerManager.getApplicationContext().getBean(ElementalEnchantService.class)}
 * 获取本 Bean，所有调用点均做 null 安全保护。
 */
@Service
@Slf4j
public class ElementalEnchantService {

    public static final byte MODE_FULL = 0;
    public static final byte MODE_SINGLE = 1;
    public static final byte MODE_REMOVE = 2;

    private final EquipElementEnchantMapper enchantMapper;
    private final CharacterElementStateMapper stateMapper;
    private final ItemStoreMapper instances;
    private final TransactionTemplate transactions;

    /** characterId -> 该角色全部附魔记录（按 inventoryItemId 索引，内存缓存）。 */
    private final Map<Integer, Map<Long, EquipElementEnchantDO>> enchantCache = new ConcurrentHashMap<>();
    /** characterId -> 左轮状态（activeElement / unlockedMask / 上次切弹时间）。 */
    private final Map<Integer, CharacterRuntimeState> stateCache = new ConcurrentHashMap<>();

    @Getter
    private static final class CharacterRuntimeState {
        private byte activeElement;
        private byte unlockedMask;
        private long lastSwitchNanos;

        private CharacterRuntimeState(byte activeElement, byte unlockedMask) {
            this.activeElement = activeElement;
            this.unlockedMask = unlockedMask;
        }
    }

    public ElementalEnchantService(EquipElementEnchantMapper enchantMapper,
                                   CharacterElementStateMapper stateMapper, ItemStoreMapper instances,
                                   PlatformTransactionManager transactionManager) {
        this.instances = instances;
        this.transactions = new TransactionTemplate(transactionManager);
        this.enchantMapper = enchantMapper;
        this.stateMapper = stateMapper;
    }

    /** 遗留代码安全获取 Bean（无 Spring 上下文时返回 null）。 */
    public static ElementalEnchantService getInstance() {
        ApplicationContext ctx = ServerManager.getApplicationContext();
        if (ctx == null) {
            return null;
        }
        try {
            return ctx.getBean(ElementalEnchantService.class);
        } catch (Exception e) {
            return null;
        }
    }

    /** 登录时加载角色元素状态与附魔缓存，并下发 0x374E（全量）+ 0x374B（状态）。 */
    public void onLogin(Character chr) {
        if (chr == null) {
            return;
        }
        int cid = chr.getId();
        try {
            CharacterElementStateDO state = stateMapper.selectOneByQuery(
                    QueryWrapper.create().where(CHARACTER_ELEMENT_STATE_D_O.CHARACTER_ID.eq(cid)));
            byte active = state == null || state.getActiveElement() == null ? 0 : state.getActiveElement();
            byte unlocked = state == null || state.getUnlockedMask() == null ? 0 : state.getUnlockedMask();
            stateCache.put(cid, new CharacterRuntimeState(active, unlocked));

            List<EquipElementEnchantDO> rows = enchantMapper.selectListByQuery(
                    QueryWrapper.create().where(EQUIP_ELEMENT_ENCHANT_D_O.CHARACTER_ID.eq(cid)));
            Map<Long, EquipElementEnchantDO> byItem = new ConcurrentHashMap<>();
            for (EquipElementEnchantDO row : rows) {
                if (row.getInventoryItemId() != null) {
                    byItem.put(row.getInventoryItemId(), row);
                }
            }
            enchantCache.put(cid, byItem);
            sendLoginSync(chr);
        } catch (Exception e) {
            log.warn(I18nUtil.getLogMessage("elemental.load.failed"), cid, e);
        }
    }

    /** 退出登录/换频道时清理内存缓存（DB 状态已落盘，无需删除 DB 记录）。 */
    public void onLogout(int characterId) {
        stateCache.remove(characterId);
        enchantCache.remove(characterId);
    }

    /** 下发登录同步包：0x374E 全量装备附魔 + 0x374B 状态。 */
    public void sendLoginSync(Character chr) {
        if (chr == null) {
            return;
        }
        List<EquipEnchantPacketEntry> entries = collectEquippedEntries(chr);
        chr.sendPacket(PacketCreator.elementEquipSync(MODE_FULL, entries));
        chr.sendPacket(PacketCreator.elementStateSync(computeSnapshot(chr), cdRemainMs(chr.getId())));
    }

    /** 根据当前穿戴装备与左轮状态计算最新快照。 */
    public ElementalSnapshot computeSnapshot(Character chr) {
        if (chr == null) {
            return ElementalSnapshot.EMPTY;
        }
        int cid = chr.getId();
        CharacterRuntimeState st = stateCache.get(cid);
        if (st == null) {
            st = new CharacterRuntimeState((byte) 0, (byte) 0);
            stateCache.put(cid, st);
        }
        Map<Long, EquipElementEnchantDO> enchants = enchantCache.getOrDefault(cid, Collections.emptyMap());
        int[] powerByElem = new int[ElementalSnapshot.ELEM_COUNT];
        int[] countByElem = new int[ElementalSnapshot.ELEM_COUNT];
        int[] penByElem = new int[ElementalSnapshot.ELEM_COUNT];
        int[] bonusRatioByElem = new int[ElementalSnapshot.ELEM_COUNT];
        int[] weakBonusByElem = new int[ElementalSnapshot.ELEM_COUNT];
        byte equippedMask = 0;

        Inventory equipped = chr.getInventory(InventoryType.EQUIPPED);
        if (equipped != null) {
            for (Item item : equipped.list()) {
                if (item == null) {
                    continue;
                }
                EquipElementEnchantDO e = enchants.get(item.getEquipmentInstanceId());
                if (e == null || e.getElementCode() == null) {
                    continue;
                }
                int code = e.getElementCode();
                if (code < 1 || code > 6) {
                    continue;
                }
                equippedMask |= (byte) (1 << (code - 1));
                countByElem[code]++;
                powerByElem[code] += nvl(e.getElemPower());
                penByElem[code] += Math.min(5000, nvl(e.getElemPenetration()));
                bonusRatioByElem[code] += nvl(e.getBonusDmgRatio());
                weakBonusByElem[code] += nvl(e.getWeakMultBonus());
            }
        }

        byte effectiveUnlockedMask = (byte) (st.getUnlockedMask() | equippedMask);
        byte active = st.getActiveElement();
        if (active < 0 || active > 6) {
            active = 0;
        }
        if (active != 0 && (effectiveUnlockedMask & (1 << (active - 1))) == 0) {
            // 战斗读取时装备与附魔缓存可能正在切换。只影响当前快照，不在热路径改写状态。
            active = 0;
        }

        ElementalConfig cfg = ElementalConfig.load();
        int resCount = active == 0 ? 0 : countByElem[active];
        byte tier = (byte) (resCount >= 9 ? 3 : resCount >= 6 ? 2 : resCount >= 3 ? 1 : 0);

        int mainPower = active == 0 ? 0 : powerByElem[active];
        int offPower = 0;
        for (int i = 1; i <= 6; i++) {
            if (i != active) {
                offPower += powerByElem[i];
            }
        }
        int effectivePower = (int) Math.round(mainPower + offPower * cfg.getOffElementRatio());

        int penBp = active == 0 ? 0 : penByElem[active];
        if (tier >= 2) {
            penBp += 1000; // 6 件共鸣 +10% 穿透
        }
        penBp = Math.min(10000, Math.max(0, penBp));

        int bonusRatioBp = active == 0 ? 0 : bonusRatioByElem[active];
        if (tier >= 1) {
            bonusRatioBp += 1000; // 3 件共鸣 +10% 追伤转化率
        }
        bonusRatioBp = Math.min(12000, Math.max(0, bonusRatioBp));

        int weakBonusBp = active == 0 ? 0 : weakBonusByElem[active];
        if (tier >= 3) {
            weakBonusBp += 1500; // 9 件共鸣 +15% 克制倍率
        }
        weakBonusBp = Math.min(3500, Math.max(0, weakBonusBp));

        return ElementalSnapshot.builder()
                .activeElem(active)
                .unlockedMask(st.getUnlockedMask())
                .equippedMask(equippedMask)
                .effectiveUnlockedMask(effectiveUnlockedMask)
                .resonanceCount(resCount)
                .resonanceTier(tier)
                .effectivePower(effectivePower)
                .effectivePenBp(penBp)
                .effectiveBonusRatioBp(bonusRatioBp)
                .effectiveWeakBonusBp(weakBonusBp)
                .powerByElem(powerByElem)
                .countByElem(countByElem)
                .cdRemainMs(cdRemainMs(cid))
                .build();
    }

    /** 切弹请求：校验 CD 与有效解锁掩码，落 DB、发 0x374B 给本人并广播 0x374D 给同图。 */
    public boolean switchElement(Character chr, byte targetElem) {
        if (chr == null || targetElem < 0 || targetElem > 6) {
            return false;
        }
        ElementalConfig cfg = ElementalConfig.load();
        if (!cfg.isEnabled()) {
            return false;
        }
        int cid = chr.getId();
        CharacterRuntimeState st = stateCache.computeIfAbsent(cid, k -> new CharacterRuntimeState((byte) 0, (byte) 0));
        long now = System.nanoTime();
        int cdMs = cfg.getSwitchCooldownMs();
        if (cdMs > 0 && now - st.getLastSwitchNanos() < cdMs * 1_000_000L && st.getActiveElement() != targetElem) {
            return false;
        }
        ElementalSnapshot snapBefore = computeSnapshot(chr);
        if (targetElem != 0 && (snapBefore.getEffectiveUnlockedMask() & (1 << (targetElem - 1))) == 0) {
            return false;
        }
        byte oldActive = snapBefore.getActiveElem();
        st.activeElement = targetElem;
        st.lastSwitchNanos = now;
        saveState(cid, targetElem, st.getUnlockedMask());

        ElementalSnapshot snap = computeSnapshot(chr);
        chr.sendPacket(PacketCreator.elementStateSync(snap, cdMs));
        MapleMap map = chr.getMap();
        if (map != null && oldActive != targetElem) {
            map.broadcastMessage(chr, PacketCreator.elementRemoteVisual(
                    cid, targetElem, snap.getResonanceTier(), (byte) 1), false);
        }
        return true;
    }

    // 先核验游戏内实际持有者，再在同一事务中锁实例。未保存或已移交的装备不得写入。
    private boolean lockOwned(Character chr, Equip equip) {
        Inventory bag = chr.getInventory(equip.getPosition() < 0 ? InventoryType.EQUIPPED : InventoryType.EQUIP);
        return bag != null && bag.getItem(equip.getPosition()) == equip
                && instances.lockOwnedInstance(chr.getId(), equip.getItemId(), equip.getEquipmentInstanceId()) != null;
    }

    /** 对已入库的本角色装备附魔，事务成功后再更新缓存并发包。 */
    public ElementalSnapshot enchantEquip(Character chr, Equip equip, ElementCode elem,
                                          int power, int penBp, int bonusRatioBp, int weakBonusBp, int tier) {
        if (chr == null || equip == null || elem == null) {
            return ElementalSnapshot.EMPTY;
        }
        ElementCode code = elem.getCode() > 6 || elem.getCode() < 0 ? ElementCode.NEUTRAL : elem;
        int cid = chr.getId();
        long invId = equip.getEquipmentInstanceId();
        EquipElementEnchantDO row = EquipElementEnchantDO.builder()
                .inventoryItemId(invId)
                .characterId(cid)
                .elementCode(code.getCode())
                .elemPower(Math.max(0, power))
                .elemPenetration(Math.min(5000, Math.max(0, penBp)))
                .bonusDmgRatio(Math.max(0, bonusRatioBp))
                .weakMultBonus(Math.max(0, weakBonusBp))
                .enchantTier((byte) Math.min(5, Math.max(1, tier)))
                .build();
        Map<Long, EquipElementEnchantDO> cache = enchantCache.computeIfAbsent(cid, k -> new ConcurrentHashMap<>());
        try {
            Boolean saved = transactions.execute(status -> {
                if (!lockOwned(chr, equip)) return false;
                EquipElementEnchantDO existing = enchantMapper.selectOneByQuery(
                        QueryWrapper.create().where(EQUIP_ELEMENT_ENCHANT_D_O.INVENTORY_ITEM_ID.eq(invId)));
                if (existing == null) return enchantMapper.insertSelective(row) == 1;
                if (!Integer.valueOf(cid).equals(existing.getCharacterId())) return false;
                row.setId(existing.getId());
                return enchantMapper.update(row) == 1;
            });
            if (!Boolean.TRUE.equals(saved)) return ElementalSnapshot.EMPTY;
            cache.put(invId, row);
        } catch (Exception e) {
            log.warn(I18nUtil.getLogMessage("elemental.enchant.failed"), cid, invId, e);
            return ElementalSnapshot.EMPTY;
        }
        return afterEnchantChanged(chr, equip, row);
    }

    /** 清除一件装备的元素附魔（同步 0x374E mode=2 移除条目）。 */
    public ElementalSnapshot clearEnchant(Character chr, Equip equip) {
        if (chr == null || equip == null) {
            return ElementalSnapshot.EMPTY;
        }
        int cid = chr.getId();
        long invId = equip.getEquipmentInstanceId();
        Map<Long, EquipElementEnchantDO> cache = enchantCache.computeIfAbsent(cid, k -> new ConcurrentHashMap<>());
        try {
            Boolean cleared = transactions.execute(status -> lockOwned(chr, equip)
                    && enchantMapper.deleteByQuery(QueryWrapper.create()
                    .where(EQUIP_ELEMENT_ENCHANT_D_O.INVENTORY_ITEM_ID.eq(invId))
                    .and(EQUIP_ELEMENT_ENCHANT_D_O.CHARACTER_ID.eq(cid))) == 1);
            if (!Boolean.TRUE.equals(cleared)) return ElementalSnapshot.EMPTY;
            cache.remove(invId);
        } catch (Exception e) {
            log.warn(I18nUtil.getLogMessage("elemental.clear.failed"), cid, invId, e);
            return ElementalSnapshot.EMPTY;
        }
        ElementalSnapshot snap = computeSnapshot(chr);
        chr.sendPacket(PacketCreator.elementEquipSync(MODE_REMOVE, Collections.singletonList(
                EquipEnchantPacketEntry.builder().invType((byte) -1).slot(equip.getPosition()).build())));
        chr.sendPacket(PacketCreator.elementStateSync(snap, cdRemainMs(cid)));
        return snap;
    }

    /** 匠人街事务提交后仅刷新永久位，不重置当前属性和切换冷却。 */
    public boolean onPermanentUnlock(Character chr, ElementCode element) {
        if (chr == null || element == null || !element.isElemental()) return false;
        var state = stateCache.get(chr.getId());
        if (state == null) {
            onLogin(chr);
            var current = stateCache.get(chr.getId());
            return current != null && (current.getUnlockedMask() & element.bitMask()) != 0;
        }
        state.unlockedMask |= element.bitMask();
        chr.sendPacket(PacketCreator.elementStateSync(computeSnapshot(chr), cdRemainMs(chr.getId())));
        return true;
    }

    /** 永久解锁指定元素弹位（bitmask 更新落 DB，并下发 0x374B）。 */
    public ElementalSnapshot unlockElement(Character chr, ElementCode elem) {
        if (chr == null || elem == null || !elem.isElemental()) {
            return ElementalSnapshot.EMPTY;
        }
        int cid = chr.getId();
        CharacterRuntimeState st = stateCache.computeIfAbsent(cid, k -> new CharacterRuntimeState((byte) 0, (byte) 0));
        byte mask = (byte) (st.getUnlockedMask() | elem.bitMask());
        st.unlockedMask = mask;
        saveState(cid, st.getActiveElement(), mask);
        ElementalSnapshot snap = computeSnapshot(chr);
        chr.sendPacket(PacketCreator.elementStateSync(snap, cdRemainMs(cid)));
        return snap;
    }

    /** 解锁全部 6 元素弹位（GM/NPC 快捷入口）。 */
    public ElementalSnapshot unlockAll(Character chr) {
        if (chr == null) {
            return ElementalSnapshot.EMPTY;
        }
        int cid = chr.getId();
        CharacterRuntimeState st = stateCache.computeIfAbsent(cid, k -> new CharacterRuntimeState((byte) 0, (byte) 0));
        st.unlockedMask = 0x3F;
        saveState(cid, st.getActiveElement(), (byte) 0x3F);
        ElementalSnapshot snap = computeSnapshot(chr);
        chr.sendPacket(PacketCreator.elementStateSync(snap, cdRemainMs(cid)));
        return snap;
    }

    /** 装备穿脱后重算并同步 0x374E + 0x374B，激活元素变化时追加广播 0x374D。 */
    public void onEquipChanged(Character chr) {
        refreshEquipped(chr);
    }

    public boolean refreshEquipped(Character chr) {
        if (chr == null) {
            return false;
        }
        // 切换前只读旧激活值，待新装备的附魔载入后再重算，避免提前清除数据库状态。
        CharacterRuntimeState previous = stateCache.get(chr.getId());
        byte oldActive = previous == null ? 0 : previous.getActiveElement();
        // 同一会话内可能收到其他角色或仓库的装备，在穿脱时按实例批读，战斗热路径仍只查内存。
        var ids = chr.getInventory(InventoryType.EQUIPPED).list().stream()
                .filter(item -> item instanceof Equip).map(Item::getEquipmentInstanceId).distinct().toList();
        if (!ids.isEmpty()) {
            try {
                var refreshed = new ConcurrentHashMap<Long, EquipElementEnchantDO>();
                for (var enchant : enchantMapper.selectListByQuery(QueryWrapper.create()
                        .where(EQUIP_ELEMENT_ENCHANT_D_O.INVENTORY_ITEM_ID.in(ids)))) {
                    refreshed.put(enchant.getInventoryItemId(), enchant);
                }
                enchantCache.put(chr.getId(), refreshed);
            } catch (Exception error) {
                log.warn(I18nUtil.getLogMessage("elemental.load.failed"), chr.getId(), error);
                return false; // 保留激活状态，下次同步时重试。
            }
        }
        List<EquipEnchantPacketEntry> entries = collectEquippedEntries(chr);
        chr.sendPacket(PacketCreator.elementEquipSync(MODE_FULL, entries));
        ElementalSnapshot snap = computeSnapshot(chr);
        // 仅成功刷新且仍是同一批装备时清除已失效的临时元素。
        if (oldActive != 0 && snap.getActiveElem() == 0 && previous != null
                && previous == stateCache.get(chr.getId()) && previous.getActiveElement() == oldActive
                && ids.equals(chr.getInventory(InventoryType.EQUIPPED).list().stream()
                .filter(item -> item instanceof Equip).map(Item::getEquipmentInstanceId).distinct().toList())) {
            previous.activeElement = 0;
            saveState(chr.getId(), (byte) 0, previous.getUnlockedMask());
        }
        chr.sendPacket(PacketCreator.elementStateSync(snap, cdRemainMs(chr.getId())));
        if (oldActive != snap.getActiveElem() && chr.getMap() != null) {
            chr.getMap().broadcastMessage(chr, PacketCreator.elementRemoteVisual(
                    chr.getId(), snap.getActiveElem(), snap.getResonanceTier(), (byte) 0), false);
        }
        return true;
    }

    /** 进图/出生时广播 0x374D（triggerBurst=0），让同图玩家显示元素公转光球。 */
    public void broadcastVisual(Character chr, byte triggerBurst) {
        if (chr == null || chr.getMap() == null) {
            return;
        }
        ElementalSnapshot snap = computeSnapshot(chr);
        chr.getMap().broadcastMessage(chr, PacketCreator.elementRemoteVisual(
                chr.getId(), snap.getActiveElem(), snap.getResonanceTier(), triggerBurst), false);
    }

    /** 圣骑士 WK_CHARGE 充能元素（火/冰/雷/圣）；未激活返回 NEUTRAL。 */
    public static ElementCode wkChargeElement(Character chr) {
        if (chr == null || chr.getBuffEffect(BuffStat.WK_CHARGE) == null) {
            return ElementCode.NEUTRAL;
        }
        int sourceId = chr.getBuffSource(BuffStat.WK_CHARGE);
        if (sourceId == WhiteKnight.BW_FIRE_CHARGE || sourceId == WhiteKnight.SWORD_FIRE_CHARGE) {
            return ElementCode.FIRE;
        }
        if (sourceId == WhiteKnight.BW_ICE_CHARGE || sourceId == WhiteKnight.SWORD_ICE_CHARGE) {
            return ElementCode.ICE;
        }
        if (sourceId == WhiteKnight.BW_LIT_CHARGE || sourceId == WhiteKnight.SWORD_LIT_CHARGE) {
            return ElementCode.LIGHTNING;
        }
        if (sourceId == Paladin.BW_HOLY_CHARGE || sourceId == Paladin.SWORD_HOLY_CHARGE
                || sourceId == Paladin.HEAVENS_HAMMER) {
            return ElementCode.HOLY;
        }
        return ElementCode.NEUTRAL;
    }

    /** 圣骑士充能联动：无左轮激活元素时按充能元素提供 fallback，有则同步 0x374B 视觉。 */
    public ElementCode effectiveCombatElement(Character chr) {
        ElementalSnapshot snap = computeSnapshot(chr);
        if (snap.getActiveElem() != 0) {
            return ElementCode.fromCode(snap.getActiveElem());
        }
        return wkChargeElement(chr);
    }

    /** 读取指定角色快照（供战斗/统计/命令使用，不触发发包）。 */
    public ElementalSnapshot getSnapshot(Character chr) {
        return computeSnapshot(chr);
    }

    private ElementalSnapshot afterEnchantChanged(Character chr, Equip equip, EquipElementEnchantDO row) {
        int cid = chr.getId();
        ElementalSnapshot snap = computeSnapshot(chr);
        if (equip.getPosition() < 0) {
            EquipEnchantPacketEntry entry = EquipEnchantPacketEntry.builder()
                    .invType((byte) -1)
                    .slot(equip.getPosition())
                    .elemCode(row.getElementCode() == null ? 0 : row.getElementCode())
                    .power(nvl(row.getElemPower()))
                    .penBp(nvl(row.getElemPenetration()))
                    .bonusRatioBp(nvl(row.getBonusDmgRatio()))
                    .weakBonusBp(nvl(row.getWeakMultBonus()))
                    .tier(row.getEnchantTier() == null ? 1 : row.getEnchantTier())
                    .build();
            chr.sendPacket(PacketCreator.elementEquipSync(MODE_SINGLE, Collections.singletonList(entry)));
        } else {
            chr.sendPacket(PacketCreator.elementEquipSync(MODE_FULL, collectEquippedEntries(chr)));
        }
        chr.sendPacket(PacketCreator.elementStateSync(snap, cdRemainMs(cid)));
        return snap;
    }

    private List<EquipEnchantPacketEntry> collectEquippedEntries(Character chr) {
        List<EquipEnchantPacketEntry> entries = new ArrayList<>();
        Inventory equipped = chr.getInventory(InventoryType.EQUIPPED);
        if (equipped == null) {
            return entries;
        }
        Map<Long, EquipElementEnchantDO> cache = enchantCache.getOrDefault(chr.getId(), Collections.emptyMap());
        for (Item item : equipped.list()) {
            if (item == null) {
                continue;
            }
            EquipElementEnchantDO e = cache.get(item.getEquipmentInstanceId());
            if (e == null) {
                continue;
            }
            entries.add(EquipEnchantPacketEntry.builder()
                    .invType((byte) -1)
                    .slot(item.getPosition())
                    .elemCode(e.getElementCode() == null ? 0 : e.getElementCode())
                    .power(nvl(e.getElemPower()))
                    .penBp(nvl(e.getElemPenetration()))
                    .bonusRatioBp(nvl(e.getBonusDmgRatio()))
                    .weakBonusBp(nvl(e.getWeakMultBonus()))
                    .tier(e.getEnchantTier() == null ? 1 : e.getEnchantTier())
                    .build());
        }
        return entries;
    }

    private void saveState(int cid, byte active, byte unlocked) {
        try {
            stateMapper.upsertState(cid, active, unlocked);
        } catch (Exception e) {
            log.warn(I18nUtil.getLogMessage("elemental.state.save.failed"), cid, e);
        }
    }

    private int cdRemainMs(int cid) {
        CharacterRuntimeState st = stateCache.get(cid);
        if (st == null) {
            return 0;
        }
        int cdMs = ElementalConfig.load().getSwitchCooldownMs();
        long elapsedMs = (System.nanoTime() - st.getLastSwitchNanos()) / 1_000_000L;
        return (int) Math.max(0L, Math.min(cdMs, cdMs - elapsedMs));
    }

    private static int nvl(Integer v) {
        return v == null ? 0 : v;
    }
}
