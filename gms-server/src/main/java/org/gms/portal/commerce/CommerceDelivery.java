package org.gms.portal.commerce;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.constants.inventory.ItemConstants;
import org.gms.dao.entity.CharacterSponsorDO;
import org.gms.dao.mapper.CommerceGameMapper;
import org.gms.dao.mapper.CommerceMapper;
import org.gms.net.server.Server;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.portal.commerce.Commerce.Parcel;
import org.gms.portal.commerce.Commerce.Trade;
import org.gms.server.ItemInformationProvider;
import org.gms.service.BattlePassService;
import org.gms.service.SponsorService;
import org.gms.util.Pair;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;

import static org.gms.portal.commerce.Commerce.check;
import static org.gms.portal.commerce.Commerce.error;

/** 仅在订单事务中发货，在线角色和内存背包不参与网页写入。 */
@Component
@RequiredArgsConstructor
public class CommerceDelivery {
    static final String MONTH_CARD = "super_monthcard_expire";
    private static final String DAILY = "每日赞助";
    private static final int MAX_PARCELS = 20;
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private final CommerceGameMapper game;
    private final CommerceMapper orders;
    private final SponsorService sponsor;
    private final BattlePassService battlePass;
    private final DataSource dataSource;

    record Stack(int id, short quantity, int period) {}
    record Rewards(int nx, int maple, int meso, List<Stack> items) {}

    void requireOffline(int owner, int loggedin) {
        // 调用方已锁定账号，游戏登录状态更新需要等待当前事务结束。
        check(loggedin == 0 && !SessionCoordinator.getInstance().isAccountOnline(owner), "offline");
        // 仅查询本人角色。切换频道、会话退出过程中仍可能在世界内保留角色实例。
        List<Integer> ids = game.characterIds(owner);
        check(!ids.isEmpty(), "owner");
        check(Server.getInstance().getWorlds().stream()
                .noneMatch(world -> ids.stream().anyMatch(id -> world.getPlayerStorage().getCharacterById(id) != null)), "offline");
    }

    public static void validateRewardJson(String json, boolean allowEmpty) {
        parse(json, allowEmpty);
    }

    static Rewards parse(String json, boolean allowEmpty) {
        if (json == null || json.isBlank()) {
            check(allowEmpty, "bag");
            return new Rewards(0, 0, 0, List.of());
        }
        check(json.length() <= 16384, "bag");
        try {
            JsonNode root = JSON.readTree(json);
            fields(root, Set.of("nx", "maple", "meso", "items"));
            int nx = number(root, "nx", 0);
            int maple = number(root, "maple", 0);
            int meso = number(root, "meso", 0);
            List<Stack> stacks = new ArrayList<>();
            if (root.has("items")) {
                JsonNode items = root.get("items");
                check(items.isArray() && items.size() <= MAX_PARCELS, "bag");
                for (JsonNode item : items) {
                    fields(item, Set.of("id", "qty", "period"));
                    int id = number(item, "id", 0);
                    int quantity = number(item, "qty", 1);
                    int period = number(item, "period", 0);
                    check(id >= 1000000 && id < 5000000 && quantity > 0 && quantity <= Short.MAX_VALUE, "bag");
                    check(id >= 2000000 || quantity == 1, "bag");
                    stacks.add(new Stack(id, (short) quantity, period));
                }
            }
            check(allowEmpty || nx > 0 || maple > 0 || meso > 0 || !stacks.isEmpty(), "bag");
            return new Rewards(nx, maple, meso, List.copyOf(stacks));
        } catch (JsonProcessingException invalid) {
            throw error("bag");
        }
    }

    private static void fields(JsonNode node, Set<String> allowed) {
        check(node != null && node.isObject(), "bag");
        node.fieldNames().forEachRemaining(field -> check(allowed.contains(field), "bag"));
    }

    private static int number(JsonNode node, String field, int fallback) {
        JsonNode value = node.get(field);
        if (value == null) return fallback;
        check(value.isIntegralNumber() && value.canConvertToInt() && value.intValue() >= 0, "bag");
        return value.intValue();
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void apply(Trade trade, String json, String actor) {
        int cid = trade.getCharacterId();
        int owner = trade.getAccountId();
        boolean member = "MEMBER".equals(trade.getKind());
        Rewards rewards = parse(json, member || trade.getAmount() > 0 && trade.getGiftBagId() == null);
        List<Pair<Item, InventoryType>> items = prepare(rewards.items());
        int change = switch (trade.getKind()) {
            case "EXCHANGE", "MEMBER" -> -trade.getPrice();
            case "TOPUP", "CDK" -> trade.getAmount();
            case "GIFT" -> 0;
            default -> throw error("invalid");
        };

        game.ensureSponsor(cid);
        CharacterSponsorDO wallet = game.lockSponsor(cid);
        int before = wallet.getSpendableSponsor();
        int total = wallet.getTotalSponsor();
        check((long) before + change >= 0, "balance");
        check((long) before + change <= Integer.MAX_VALUE && (long) total + Math.max(change, 0) <= Integer.MAX_VALUE, "overflow");
        if (change > 0) {
            sponsor.recharge(cid, change);
            // 既有赞助榜按流水合计充值；消费仅写入赞助审计，不冲减榜单。
            check(game.recordSponsor(owner, cid, change, total + change, trade.getKind(), trade.getOrderNo()) == 1, "failed");
            battlePass.onSponsorRecharge(cid, change);
            long daily = extension(cid, 22, DAILY);
            check(daily <= Integer.MAX_VALUE - change, "overflow");
            game.extension(cid, 22, DAILY, Long.toString(daily + change));
        } else if (change < 0) {
            sponsor.spend(cid, -change);
        }
        CharacterSponsorDO after = game.lockSponsor(cid);
        check(after.getSpendableSponsor() == before + change && after.getTotalSponsor() == total + Math.max(change, 0), "failed");
        Long until = null;
        if (member) {
            until = renew(extension(cid, 21, MONTH_CARD), System.currentTimeMillis(), trade.getDurationDays());
            game.extension(cid, 21, MONTH_CARD, until.toString());
        }
        if (rewards.nx() > 0 || rewards.maple() > 0) {
            check(game.addCash(owner, rewards.nx(), rewards.maple()) == 1, "overflow");
        }
        String packageIds = send(trade, items, rewards.meso());
        check(game.sponsorAudit(owner, cid, trade.getKind(), change, trade.getOrderNo(), actor) == 1, "failed");
        check(orders.receipt(trade.getOrderNo(), json, packageIds, after.getSpendableSponsor(), until) == 1, "failed");
    }

    static long renew(long previous, long now, int days) {
        check(days > 0 && days <= 3660 && previous >= 0 && previous <= Long.MAX_VALUE - 86400000L * days, "invalid");
        return Math.max(previous, now) + 86400000L * days;
    }

    private long extension(int cid, int type, String key) {
        return extensionNumber(game.lockExtension(cid, type, key));
    }

    static long extensionNumber(String value) {
        if (value == null || value.isBlank()) return 0;
        try {
            long parsed = Long.parseLong(value);
            check(parsed >= 0, "invalid");
            return parsed;
        } catch (NumberFormatException invalid) {
            throw error("invalid");
        }
    }

    /** 上架与批次生成只查模板和限额，不创建道具或调用发货。 */
    public static void validateDeliverable(String json, boolean allowEmpty) {
        for (Stack stack : parse(json, allowEmpty).items()) {
            verifyTemplate(ItemInformationProvider.getInstance(), stack);
        }
    }

    private static InventoryType verifyTemplate(ItemInformationProvider provider, Stack stack) {
        int id = stack.id();
        InventoryType type = ItemConstants.getInventoryType(id);
        check(provider.itemExists(id) && !provider.isCash(id) && !ItemConstants.isPet(id) && !ItemConstants.isRechargeable(id)
                && !provider.isPickupRestricted(id), "bag");
        if (type != InventoryType.EQUIP) {
            check((type == InventoryType.USE || type == InventoryType.SETUP || type == InventoryType.ETC)
                    && stack.quantity() <= provider.getSlotMax(null, id), "bag");
        }
        return type;
    }

    private static List<Pair<Item, InventoryType>> prepare(List<Stack> stacks) {
        List<Pair<Item, InventoryType>> items = new ArrayList<>();
        for (Stack stack : stacks) {
            ItemInformationProvider provider = ItemInformationProvider.getInstance();
            int id = stack.id();
            InventoryType type = verifyTemplate(provider, stack);
            Item item;
            if (type == InventoryType.EQUIP) {
                item = provider.getEquipById(id);
                check(item instanceof Equip && item.getQuantity() == 1, "bag");
                item.setPosition((short) 1);
            } else {
                item = new Item(id, (short) 1, stack.quantity());
            }
            if (stack.period() > 0) item.setExpiration(System.currentTimeMillis() + stack.period() * 1000L);
            items.add(new Pair<>(item, type));
        }
        return items;
    }

    /** Duey 领取一份包裹只读取首个堆叠，金币随第一个包裹发送。 */
    private String send(Trade trade, List<Pair<Item, InventoryType>> items, int mesos) {
        StringJoiner sent = new StringJoiner(",");
        if (items.isEmpty() && mesos == 0) return "";
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try {
            check(DataSourceUtils.isConnectionTransactional(connection, dataSource) && !connection.getAutoCommit(), "failed");
            for (int i = 0; i < Math.max(1, items.size()); i++) {
                Parcel parcel = new Parcel();
                parcel.setCharacterId(trade.getCharacterId());
                parcel.setOrderNo(trade.getOrderNo());
                parcel.setMesos(i == 0 ? mesos : 0);
                check(game.parcel(parcel) == 1 && parcel.getId() > 0, "failed");
                if (!items.isEmpty()) {
                    Pair<Item, InventoryType> entry = items.get(i);
                    ItemFactory.DUEY.saveItems(List.of(entry), parcel.getId(), connection);
                    Item item = entry.getLeft();
                    check(game.parcelItem(parcel.getId(), item.getItemId(), item.getQuantity()) == 1, "failed");
                }
                sent.add(Integer.toString(parcel.getId()));
            }
        } catch (SQLException problem) {
            throw error("failed");
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
        return sent.toString();
    }
}
