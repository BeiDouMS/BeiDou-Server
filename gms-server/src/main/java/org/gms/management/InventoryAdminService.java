package org.gms.management;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.gms.constants.inventory.ItemConstants;
import org.gms.dao.mapper.InventoryAdminMapper;
import org.gms.dao.mapper.InventoryAdminMapper.CharacterRow;
import org.gms.dao.mapper.InventoryAdminMapper.Member;
import org.gms.exception.BizException;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.stream.Collectors;

/** 只维护持久化的角色背包。在线查询可见最后一次保存的快照，不覆盖游戏内存。 */
@Service
public class InventoryAdminService {
    public record CharacterInfo(int characterId, String characterName, int world, boolean online) {}
    public record Page(List<CharacterInfo> records, long total) {}
    public record Inventory(boolean online, List<Item> items) {}
    public record Item(String id, int characterId, int itemId, String itemName, int inventoryType, int position,
                       int quantity, String owner, int petId, int flag, long expiration, String expirationRaw,
                       String giftFrom, String revision, boolean editable, boolean removable,
                       Map<String, Integer> equipment) {}
    public record Change(Integer characterId, String id, String revision, Integer quantity, Long expiration,
                         Map<String, Integer> equipment) {}
    enum Operation { EDIT, EQUIPMENT, REMOVE }

    private static final Set<Integer> TABS = Set.of(-1, 1, 2, 3, 4, 5);
    private static final long MAX_SAFE_INTEGER = 9_007_199_254_740_991L;
    private static final String INVALID = "adminweb.invalid", CONFLICT = "adminweb.conflict";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> ATTRIBUTES = List.of("upgradeSlots", "level", "str", "dex", "int", "luk",
            "hp", "mp", "pAtk", "mAtk", "pDef", "mDef", "acc", "avoid", "hands", "speed", "jump",
            "vicious", "itemLevel", "itemExp");
    private static final Map<String, String> COLUMNS = Map.of("pAtk", "watk", "mAtk", "matk", "pDef", "wdef", "mDef", "mdef");

    private final InventoryAdminMapper mapper;
    private final InventoryAdminRuntime runtime;
    private final TransactionTemplate writes;

    public InventoryAdminService(InventoryAdminMapper mapper, InventoryAdminRuntime runtime, PlatformTransactionManager tx) {
        this.mapper = mapper;
        this.runtime = runtime;
        writes = new TransactionTemplate(tx);
        writes.setTimeout(5);
    }

    public Page characters(Integer characterId, String characterName, int page, int pageSize) {
        String name = characterName == null ? "" : characterName.strip();
        require((characterId == null || characterId > 0) && name.length() <= 32 &&
                page > 0 && pageSize >= 1 && pageSize <= 100 && (long) (page - 1) * pageSize <= Integer.MAX_VALUE, INVALID);
        long total = mapper.count(characterId, name);
        int offset = (page - 1) * pageSize;
        if (total <= offset) return new Page(List.of(), total);
        List<CharacterRow> rows = mapper.search(characterId, name, offset, pageSize);
        if (rows.isEmpty()) return new Page(List.of(), total);
        Map<Integer, List<Integer>> members = members(rows.stream().map(CharacterRow::ownerId).distinct().toList());
        Map<Integer, Boolean> active = new HashMap<>();
        return new Page(rows.stream().map(row -> new CharacterInfo(row.characterId(), row.characterName(), row.world(),
                row.loggedIn() != 0 || active.computeIfAbsent(row.ownerId(),
                        owner -> runtime.active(owner, members.getOrDefault(owner, List.of()))))).toList(), total);
    }

    private Map<Integer, List<Integer>> members(List<Integer> owners) {
        return mapper.members(owners).stream().collect(Collectors.groupingBy(Member::ownerId,
                Collectors.mapping(Member::characterId, Collectors.toList())));
    }

    public Inventory items(int characterId, int inventoryType) {
        require(characterId > 0 && TABS.contains(inventoryType), INVALID);
        CharacterRow character = mapper.character(characterId);
        require(character != null, "commerce.owner");
        int owner = character.ownerId();
        boolean online = character.loggedIn() != 0 ||
                runtime.active(owner, members(List.of(owner)).getOrDefault(owner, List.of()));
        var rows = mapper.items(owner, characterId, inventoryType);
        require(rows.size() <= 1000, CONFLICT);
        Map<Long, Map<String, Object>> unique = new LinkedHashMap<>();
        Set<Long> duplicates = new HashSet<>();
        for (var raw : rows) {
            var row = normalized(raw);
            long id = number(row, "bagid");
            if (unique.putIfAbsent(id, row) != null) duplicates.add(id);
        }
        Map<Integer, String> names = new HashMap<>();
        List<Item> items = new ArrayList<>(unique.size());
        unique.forEach((id, row) -> items.add(snapshot(owner, row, !online && !duplicates.contains(id),
                names.computeIfAbsent(integer(row, "itemid"), runtime::itemName))));
        return new Inventory(online, items);
    }

    private static Item snapshot(int owner, Map<String, Object> row, boolean available, String name) {
        int tab = integer(row, "inventorytype"), itemId = integer(row, "itemid"), position = integer(row, "position");
        int petId = integer(row, "petid"), quantity = integer(row, "quantity"), flag = integer(row, "flag");
        long expiration = number(row, "expiration");
        boolean hasGear = row.get("inventoryequipmentid") != null;
        boolean gearTab = tab == 1 || tab == -1;
        Map<String, Integer> gear = null;
        if (hasGear) {
            gear = new LinkedHashMap<>();
            for (String key : ATTRIBUTES) {
                gear.put(key, integer(row, COLUMNS.getOrDefault(key, key.toLowerCase(Locale.ROOT))));
            }
            // ItemFactory 保存时把 equipment.locked 写为 0，实际锁定依据是基础行的 flag。
            gear.put("locked", flag & 1);
            gear.put("ringId", integer(row, "ringid"));
        }
        boolean valid = TABS.contains(tab) && itemId / 1_000_000 == Math.abs(tab)
                && (tab == -1 ? position < 0 : position > 0) && quantity >= 0 && quantity <= Short.MAX_VALUE
                && gearTab == hasGear && (!hasGear || (quantity == 1 && gear.get("ringId") == -1))
                && petId == -1 && !ItemConstants.isPet(itemId)
                && (expiration == Long.MAX_VALUE || expiration >= -1 && expiration <= MAX_SAFE_INTEGER);
        return new Item(Long.toString(number(row, "bagid")), integer(row, "characterid"), itemId, name, tab,
                position, quantity, Objects.toString(row.get("owner"), ""), petId, flag,
                expiration > MAX_SAFE_INTEGER ? -1 : expiration, Long.toString(expiration),
                Objects.toString(row.get("giftfrom"), ""), revision(owner, row), available && valid, available && valid, gear);
    }

    void change(Operation operation, Change change) {
        require(change != null && change.characterId() != null && change.characterId() > 0 &&
                change.id() != null && change.id().matches("[1-9][0-9]{0,9}") &&
                change.revision() != null && change.revision().matches("[0-9a-f]{64}"), INVALID);
        long id = Long.parseLong(change.id());
        int cid = change.characterId();
        writes.executeWithoutResult(status -> {
            CharacterRow character = mapper.character(cid);
            require(character != null, "commerce.owner");
            int owner = character.ownerId();
            // 与登录状态变更、商城离线发货共用账号行锁。取锁后重验角色归属和内存中的会话。
            require(Integer.valueOf(0).equals(mapper.lockAccount(owner)), "commerce.offline");
            require(mapper.lockCharacter(owner, cid) != null, "commerce.owner");
            List<Integer> ids = members(List.of(owner)).getOrDefault(owner, List.of());
            require(ids.contains(cid) && !runtime.active(owner, ids), "commerce.offline");
            // 先取得与在线存档相同的容器行锁。后续校验或更新失败时随事务回滚。
            mapper.invalidateInventory(cid);
            var rows = mapper.lockItem(owner, cid, id);
            require(rows.size() == 1, CONFLICT);
            var row = normalized(rows.getFirst());
            Item item = snapshot(owner, row, true, "");
            require(change.revision().equals(item.revision()), CONFLICT);
            require(item.characterId() == cid && item.id().equals(change.id()), CONFLICT);
            if (operation == Operation.REMOVE) {
                require(item.removable() && change.equipment() == null && change.quantity() == null &&
                        change.expiration() == null, INVALID);
                if (item.equipment() != null)
                    require(mapper.removeEquipment(id, number(row, "inventoryequipmentid")) == 1, CONFLICT);
                require(mapper.remove(cid, id, item.inventoryType()) == 1, CONFLICT);
            } else {
                edit(operation, change, item, id, row);
            }
            require(!runtime.active(owner, ids), "commerce.offline");
        });
    }

    private void edit(Operation operation, Change change, Item item, long id, Map<String, Object> row) {
        require(item.editable() && change.expiration() != null, INVALID);
        long expiration = change.expiration();
        boolean expirationChanged = expiration != item.expiration();
        // 不得把过期时间改为过去，绕过独立删除权限。保留旧的永久标志，避免 JS 大整数精度损失。
        if (expirationChanged) {
            require(expiration == -1 || (expiration > System.currentTimeMillis() && expiration <= MAX_SAFE_INTEGER), INVALID);
        } else {
            expiration = number(row, "expiration");
        }
        int quantity = item.quantity();
        boolean gearChanged = false;
        if (operation == Operation.EDIT) {
            require(item.equipment() == null && change.equipment() == null && change.quantity() != null
                    && change.quantity() >= 1 && change.quantity() <= Short.MAX_VALUE, INVALID);
            quantity = change.quantity();
            if (quantity > item.quantity()) require(quantity <= runtime.stackLimit(item.itemId()), "adminweb.stackLimit");
        } else {
            require(operation == Operation.EQUIPMENT && item.equipment() != null && change.quantity() == null, INVALID);
            Map<String, Integer> attrs = validateGear(change.equipment(), item.equipment());
            gearChanged = ATTRIBUTES.stream().anyMatch(key -> !attrs.get(key).equals(item.equipment().get(key)));
            if (gearChanged) require(mapper.equipment(id, number(row, "inventoryequipmentid"), attrs) == 1, CONFLICT);
        }
        boolean basicChanged = expirationChanged || quantity != item.quantity();
        require(gearChanged || basicChanged, INVALID);
        if (basicChanged) require(mapper.edit(item.characterId(), id, item.inventoryType(), quantity, expiration) == 1, CONFLICT);
    }

    private static Map<String, Integer> validateGear(Map<String, Integer> submitted, Map<String, Integer> original) {
        require(submitted != null, INVALID);
        Map<String, Integer> values = new HashMap<>(submitted);
        if (values.containsKey("locked")) require(original.get("locked").equals(values.remove("locked")), INVALID);
        require(values.size() == ATTRIBUTES.size(), INVALID);
        for (String key : ATTRIBUTES) {
            Integer v = values.get(key);
            require(v != null, INVALID);
            require(switch (key) {
                case "upgradeSlots", "level", "itemLevel" -> v >= 0 && v <= Byte.MAX_VALUE;
                case "vicious" -> v >= 0 && v <= Short.MAX_VALUE;
                case "itemExp" -> v >= 0;
                default -> v >= Short.MIN_VALUE && v <= Short.MAX_VALUE;
            }, INVALID);
        }
        return values;
    }

    private static Map<String, Object> normalized(Map<String, Object> columns) {
        Map<String, Object> row = new TreeMap<>();
        columns.forEach((key, value) -> row.put(key.toLowerCase(Locale.ROOT), value));
        return row;
    }

    // 版本只用于乐观并发检查，不代替身份授权或数据库归属校验。
    private static String revision(int owner, Map<String, Object> row) {
        try {
            byte[] data = JSON.writeValueAsBytes(List.of(owner, row));
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException | JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static long number(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }

    private static int integer(Map<String, Object> row, String key) {
        return Math.toIntExact(number(row, key));
    }

    private static void require(boolean valid, String key) {
        if (!valid) throw new BizException(I18nUtil.getExceptionMessage(key));
    }
}
