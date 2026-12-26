package org.gms.server.artisan;

import com.mybatisflex.core.query.QueryWrapper;
import org.gms.client.Character;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.combat.element.ElementCode;
import org.gms.combat.element.ElementalConfig;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.element.ElementalSnapshot;
import org.gms.dao.entity.CharacterElementStateDO;
import org.gms.dao.entity.EquipElementEnchantDO;
import org.gms.dao.mapper.CharacterElementStateMapper;
import org.gms.dao.mapper.EquipElementEnchantMapper;
import org.gms.dao.mapper.ItemStoreMapper;
import org.gms.manager.ServerManager;
import org.gms.server.ItemInformationProvider;
import org.gms.util.I18nUtil;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.gms.dao.entity.table.CharacterElementStateDOTableDef.CHARACTER_ELEMENT_STATE_D_O;
import static org.gms.dao.entity.table.EquipElementEnchantDOTableDef.EQUIP_ELEMENT_ENCHANT_D_O;
import static org.gms.server.artisan.ArtisanLedger.*;

/** 仅供匠人街玩家入口。每次确认都用角色、当前装备实例和数据库旧值重新计价，不接收外部价格或实例 ID。 */
@Service
public final class ArtisanElements {
    private final ArtisanStore store;
    private final ArtisanPayouts payouts;
    private final CharacterElementStateMapper states;
    private final EquipElementEnchantMapper enchants;
    private final ItemStoreMapper items;
    private final ElementalEnchantService service;

    public ArtisanElements(ArtisanStore store, ArtisanPayouts payouts, CharacterElementStateMapper states, EquipElementEnchantMapper enchants,
                           ItemStoreMapper items, ElementalEnchantService service) {
        this.store = store;
        this.payouts = payouts;
        this.states = states;
        this.enchants = enchants;
        this.items = items;
        this.service = service;
    }

    public record Cost(int energy, int fee, int stars, int seals) {
        static Cost balance(ArtisanLedger ledger) {
            return new Cost(ledger.get(ENERGY), ledger.get(CREDIT), ledger.get(STAR), ledger.get(SEAL));
        }
    }
    public record Stats(int tier, int power, int pen, int bonus, int weak) {}
    public record Piece(short slot, int item, int code, Stats stats) {}
    public record View(Cost wallet, int permanent, ElementalSnapshot status, List<Piece> pieces) {}
    public record Quote(int code, int item, Stats before, Stats after, Cost price) {}
    private record Selection(Piece piece, long uid, Long rowId) {}

    // 工费单位为万，不扣背包金币。0 为永久解锁，1..5 为同元素附魔等级。
    private static final Cost[] COSTS = {new Cost(20,50,0,0), new Cost(20,20,0,0),
            new Cost(30,40,0,0), new Cost(50,80,0,1), new Cost(80,140,1,2), new Cost(100,220,2,3)};
    private static final Stats[] TIERS = {new Stats(0,0,0,0,0), new Stats(1,4,50,30,20),
            new Stats(2,9,100,65,40), new Stats(3,15,150,100,60),
            new Stats(4,22,225,140,80), new Stats(5,30,300,200,100)};

    static Stats next(Stats old) {
        if (old.tier < 0 || old.tier >= TIERS.length - 1) return null;
        var target = TIERS[old.tier + 1];
        if (old.power >= target.power && old.pen >= target.pen && old.bonus >= target.bonus
                && old.weak >= target.weak) return null;
        return new Stats(target.tier, Math.max(old.power, target.power), Math.max(old.pen, target.pen),
                Math.max(old.bonus, target.bonus), Math.max(old.weak, target.weak));
    }

    public static Session open(Character player) {
        if (!available(player)) return null;
        return ServerManager.getApplicationContext().getBean(ArtisanElements.class).session(player);
    }

    static boolean normalSlot(short slot) {
        return switch (slot) {
            case -1,-2,-3,-4,-5,-6,-7,-8,-9,-10,-11,-12,-13,-15,-16,-17,-20,-49,-50,-51,-52,-53 -> true;
            default -> false;
        };
    }

    private static boolean eligible(Equip item) {
        return normalSlot(item.getPosition()) && item.getEquipmentInstanceId() > 0
                && !ItemInformationProvider.getInstance().isCash(item.getItemId());
    }

    private static boolean available(Character chr) {
        return ArtisanWorkshop.enabled() && chr != null && chr.getAccountId() > 0 && chr.getId() > 0
                && chr.isLoggedInWorld() && chr.isAlive() && !chr.isChangingMaps() && chr.getEventInstance() == null
                && chr.getClient() != null && chr.getClient().getPlayer() == chr && ElementalConfig.load().isEnabled();
    }

    private static void failure(Character chr, RuntimeException error) {
        LoggerFactory.getLogger(ArtisanElements.class).error(I18nUtil.getLogMessage("Artisan.failed", chr.getId()), error);
    }

    private CharacterElementStateDO state(int role, boolean lock) {
        var query = QueryWrapper.create().where(CHARACTER_ELEMENT_STATE_D_O.CHARACTER_ID.eq(role));
        return states.selectOneByQuery(lock ? query.forUpdate() : query);
    }

    private static int n(Integer value) { return value == null ? 0 : value; }
    private static int mask(CharacterElementStateDO row) {
        return row == null || row.getUnlockedMask() == null ? 0 : Byte.toUnsignedInt(row.getUnlockedMask());
    }

    private static Selection select(int role, Equip item, EquipElementEnchantDO old) {
        long uid = item.getEquipmentInstanceId();
        if (old == null) return new Selection(new Piece(item.getPosition(), item.getItemId(), 0, TIERS[0]), uid, null);
        if (!Objects.equals(old.getCharacterId(), role) || !Objects.equals(old.getInventoryItemId(), uid)
                || old.getId() == null || old.getElementCode() == null || old.getEnchantTier() == null
                || !ElementCode.fromCode(old.getElementCode()).isElemental() || old.getEnchantTier() < 1) return null;
        var stats = new Stats(old.getEnchantTier(), n(old.getElemPower()), n(old.getElemPenetration()),
                n(old.getBonusDmgRatio()), n(old.getWeakMultBonus()));
        return new Selection(new Piece(item.getPosition(), item.getItemId(), old.getElementCode(), stats), uid, old.getId());
    }

    Session session(Character chr) {
        int account = chr.getAccountId(), role = chr.getId();
        synchronized (ArtisanWorkshop.lock(account)) {
            payouts.recover(account);
            var choices = new ArrayList<Selection>();
            var equipped = chr.getInventory(InventoryType.EQUIPPED).list().stream()
                    .filter(Equip.class::isInstance).map(Equip.class::cast).filter(ArtisanElements::eligible).toList();
            if (!equipped.isEmpty()) {
                var rows = enchants.selectListByQuery(QueryWrapper.create().where(
                        EQUIP_ELEMENT_ENCHANT_D_O.INVENTORY_ITEM_ID.in(equipped.stream().map(Equip::getEquipmentInstanceId).toList())));
                for (var item : equipped) {
                    var old = rows.stream().filter(row -> Objects.equals(item.getEquipmentInstanceId(), row.getInventoryItemId()))
                            .findFirst().orElse(null);
                    var selected = select(role, item, old);
                    if (selected != null) choices.add(selected);
                }
            }
            choices.sort((a,b) -> Short.compare(b.piece.slot, a.piece.slot));
            var balance = Cost.balance(store.load(account, role, Instant.now()));
            var view = new View(balance, mask(state(role, false)), service.getSnapshot(chr),
                    choices.stream().map(Selection::piece).toList());
            return new Session(chr, view, List.copyOf(choices));
        }
    }

    private static final class Refused extends RuntimeException {
        Refused(String reason) { super(reason); }
    }

    private static Quote price(int mask, int code, Selection choice) {
        var element = ElementCode.fromCode(code);
        if (!element.isElemental()) return null;
        boolean permanent = (mask & element.bitMask()) != 0;
        if (choice == null) return permanent ? null : new Quote(code, 0, TIERS[0], TIERS[0], COSTS[0]);
        var piece = choice.piece;
        if (!permanent || piece.code != 0 && piece.code != code) return null;
        var target = next(piece.stats);
        return target == null ? null : new Quote(code, piece.item, piece.stats, target, COSTS[target.tier]);
    }

    // Java 对话对象保留精确的 long 实例号与一次性报价。JS 仅回传菜单索引，不能更改扣款或结果。
    public final class Session {
        private final Character chr;
        private final int account, role;
        private final View view;
        private final List<Selection> choices;
        private final long opened = System.nanoTime();
        private Quote pending;
        private Selection selected;

        private Session(Character chr, View view, List<Selection> choices) {
            this.chr = chr;
            this.view = view;
            this.choices = choices;
            account = chr.getAccountId();
            role = chr.getId();
        }

        public View view() { return view; }

        public synchronized Quote preview(int code, int index) {
            pending = null;
            if (index < -1 || index >= choices.size()) return null;
            selected = index < 0 ? null : choices.get(index);
            pending = price(view.permanent, code, selected);
            return pending;
        }

        public synchronized String confirm() {
            Quote quote = pending;
            pending = null;
            if (quote == null || !available(chr) || System.nanoTime() - opened > 120_000_000_000L) return "CHANGED";
            boolean committed = false;
            try {
                synchronized (ArtisanWorkshop.lock(account)) {
                    // 对话可能跨过 04:00，须在读取新日账本和锁定装备前先处理未结回执。
                    payouts.recover(account);
                    var bag = chr.getInventory(InventoryType.EQUIPPED);
                    bag.lockInventory();
                    try {
                        var ledger = store.change(account, role, Instant.now(), book -> apply(book, quote));
                        committed = true;
                        chr.getArtisan().load(ledger);
                    } finally {
                        bag.unlockInventory();
                    }
                    if (selected == null) {
                        if (!service.onPermanentUnlock(chr, ElementCode.fromCode(quote.code))) return "REFRESH";
                    } else {
                        if (!service.refreshEquipped(chr)) return "REFRESH";
                        service.broadcastVisual(chr, (byte) 0);
                    }
                }
                return "OK";
            } catch (Refused refusal) {
                return refusal.getMessage();
            } catch (RuntimeException error) {
                failure(chr, error);
                return committed ? "REFRESH" : "FAILED";
            }
        }

        private void apply(ArtisanLedger ledger, Quote quote) {
            if (!available(chr) || chr.getId() != role || chr.getAccountId() != account) throw new Refused("CHANGED");
            var row = state(role, true);
            int permanent = mask(row);
            var cost = quote.price;
            if (!ledger.canSpend(cost.energy, cost.fee, cost.stars, cost.seals)) throw new Refused("SHORT");
            if (selected == null) {
                if (!quote.equals(price(permanent, quote.code, null))) throw new Refused("CHANGED");
                byte active = row == null || row.getActiveElement() == null ? 0 : row.getActiveElement();
                byte updated = (byte) (permanent | ElementCode.fromCode(quote.code).bitMask());
                if (states.upsertState(role, active, updated) != 1) throw new Refused("FAILED");
            } else {
                var item = chr.getInventory(InventoryType.EQUIPPED).getItem(selected.piece.slot);
                if (!(item instanceof Equip equip) || !eligible(equip) || equip.getEquipmentInstanceId() != selected.uid
                        || equip.getItemId() != selected.piece.item
                        || items.lockOwnedInstance(role, equip.getItemId(), selected.uid) == null) throw new Refused("CHANGED");
                var old = enchants.selectOneByQuery(QueryWrapper.create().where(
                        EQUIP_ELEMENT_ENCHANT_D_O.INVENTORY_ITEM_ID.eq(selected.uid)).forUpdate());
                var current = select(role, equip, old);
                if (!selected.equals(current) || !quote.equals(price(permanent, quote.code, current))) throw new Refused("CHANGED");
                var stats = quote.after;
                var changed = EquipElementEnchantDO.builder().inventoryItemId(selected.uid).characterId(role)
                        .elementCode((byte) quote.code).enchantTier((byte) stats.tier).elemPower(stats.power)
                        .elemPenetration(stats.pen).bonusDmgRatio(stats.bonus).weakMultBonus(stats.weak).build();
                changed.setId(selected.rowId);
                int writes = old == null ? enchants.insertSelective(changed) : enchants.update(changed);
                if (writes != 1) throw new Refused("FAILED");
            }
            ledger.spend(cost.energy, cost.fee, cost.stars, cost.seals);
        }
    }
}
