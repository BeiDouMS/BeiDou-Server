package org.gms.server;

import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.service.ItemContainerVersion;
import org.gms.constants.inventory.ItemConstants;
import org.gms.util.Pair;
import org.gms.util.DatabaseConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Storage Bag (收纳背包) — 2026-11-30 低风险实现 + 2026-12-01 P0 并发修复 & 独立槽位上限。
 *
 * 5 个分类 = 装备/消耗/设置/其他/特殊，对应 InventoryType EQUIP/USE/SETUP/ETC/CASH，
 * 独立额外储物空间（与主背包/仓库隔离），per-character。
 *
 * 设计原则：不动 Character.load/save 主链。道具完全复用 ItemFactory 的
 * loadItems/saveItems 序列化（装备属性不丢），每个分类用独立 ItemFactory type（10..14）区分，
 * storage key = characterid。
 *
 * === 2026-12-01 P0 并发覆盖修复（底层逻辑）===
 * 旧实现 load() 每次 new StorageBag() + new ReentrantLock()：锁是实例私有的。
 * 并发请求（同一个角色快速点两次）拿到两个不同实例、两把不同的锁、两个独立的内存 list，
 * 各自 load→mod→save，后 save 的整包 DELETE+INSERT 直接覆盖前 save 的结果 → 丢道具。
 * 修复：改为按 charId+kind 的共享单例缓存 + 静态共享锁数组（仿 ItemFactory.java:74-80/:333），
 * 同一角色同一标签全服共用一份实例和一把锁；handler 把 load→mod→save 包进同一个 lock，
 * 保证并发请求串行化，杜绝覆盖。
 *
 * === 2026-12-01 独立槽位上限 ===
 * 每角色每标签独立 slotLimit，默认 5 格，与主背包 slotmax 解耦；持久化见 StorageBagSlotDAO。
 */
public final class StorageBag {
    private static final Logger log = LoggerFactory.getLogger(StorageBag.class);

    public static final int KINDS = 5;

    /** 分类 kind → ItemFactory（type 10..14，account=false → keyed by characterid）。 */
    private static final ItemFactory[] FACTORY = {
        ItemFactory.BAG_EQUIP,   // 0 装备
        ItemFactory.BAG_USE,     // 1 消耗
        ItemFactory.BAG_SETUP,   // 2 设置
        ItemFactory.BAG_ETC,     // 3 其他
        ItemFactory.BAG_CASH     // 4 特殊(cash)
    };

    // === P0 修复：静态共享锁数组 + 单例缓存 ===
    /** 锁桶数量（仿 ItemFactory lockCount=400），按 (charId*KINDS+kind) % LOCK_COUNT 取锁。 */
    private static final int LOCK_COUNT = 400;
    private static final Lock[] LOCKS = new Lock[LOCK_COUNT];
    /** 每角色每标签唯一实例，key = charId*KINDS+kind；避免并发下多实例互相覆盖。 */
    private static final ConcurrentHashMap<Integer, StorageBag> CACHE = new ConcurrentHashMap<>();

    /**
     * 2026-12-04：从扩展背包取出并穿戴的装备，卸下时自动归还原槽。
     * key = System.identityHashCode(item)（同一 Item 对象 WITHDRAW→equip→unequip 全程同一引用），
     * value = 来源(charId, kind, slot)。内存态：服务端重启后映射丢失，属已知边界。
     */
    private static final ConcurrentHashMap<Integer, UnequipReturn> UNEQUIP_RETURN = new ConcurrentHashMap<>();

    private static final class UnequipReturn {
        final int charId; final int kind; final int slot;
        UnequipReturn(int charId, int kind, int slot) { this.charId = charId; this.kind = kind; this.slot = slot; }
    }

    /** WITHDRAW 成功后记录来源（供 unequip 归还）。 */
    public static void recordUnequipReturn(Item item, int charId, int kind, int slot) {
        if (item != null) UNEQUIP_RETURN.put(System.identityHashCode(item), new UnequipReturn(charId, kind, slot));
    }

    /**
     * unequip 时消费来源并归还到扩展背包原槽。
     * @return true=已归还（调用方须跳过角色背包落位）；false=无来源/归还失败（走原 EQUIP 落位）
     */
    public static boolean returnToBagOnUnequip(Item item, int charId) {
        if (item == null) return false;
        UnequipReturn ref = UNEQUIP_RETURN.remove(System.identityHashCode(item));
        if (ref == null || ref.charId != charId) return false;
        try {
            StorageBag bag = load(charId, ref.kind);
            Lock l = lockFor(charId, ref.kind); l.lock();
            try {
                short equippedSlot = item.getPosition();
                if (!bag.restore(ref.slot, item)) return false;
                try {
                    bag.save();
                } catch (RuntimeException failure) {
                    bag.takeOut(item.getPosition());
                    ItemFactory.INVENTORY.receive(item, charId);
                    item.setPosition(equippedSlot);
                    throw failure;
                }
            }
            finally { l.unlock(); }
            log.info("[StorageBag] unequip returned char={} kind={} slot={} item={}", charId, ref.kind, ref.slot, item.getItemId());
            return true;
        } catch (Exception e) {
            log.error("[StorageBag] unequip return failed char={} kind={} slot={}", charId, ref.kind, ref.slot, e);
            return false;
        }
    }

    static {
        for (int i = 0; i < LOCK_COUNT; ++i) {
            LOCKS[i] = new ReentrantLock(true); // 公平锁，避免高并发下某个角色请求饥饿
        }
    }

    private final int characterId;
    private final int kind;
    private final int cacheKey;
    private final ItemFactory factory;
    private ItemContainerVersion storeVersion = new ItemContainerVersion();
    /**
     * 2026-12-05 稀疏定长存储（SPARSE-STORAGE-PLAN §2）：key=真实 slot，value=Item；
     * 空洞即未放入 key。按 key 有序遍历利于快照（wire 零改，无需定长占位）。
     * 仅在持有共享锁时读写。不变量（§2.2）：
     *   ① slots.get(k).getPosition()==k；② slots.size()<=slotLimit；
     *   ③ 所有 key ∈ [0,slotLimit)；④ 除 SORT 紧凑化外不得改变未涉及 slot 的 position。
     */
    private final TreeMap<Integer, Item> slots = new TreeMap<>();
    /** 独立槽位上限（默认 5），由 DAO 读库初始化，EXPAND 后更新并持久化。 */
    private int slotLimit;

    private StorageBag(int characterId, int kind) {
        this.characterId = characterId;
        this.kind = kind;
        this.cacheKey = characterId * KINDS + kind;
        this.factory = FACTORY[kind];
        this.slotLimit = StorageBagSlotDAO.DEFAULT_SLOT_LIMIT;
    }

    /** 取共享锁（包住整个 load→mod→save 操作，供 handler 使用）。 */
    public static Lock lockFor(int characterId, int kind) {
        return LOCKS[Math.floorMod(characterId * KINDS + kind, LOCK_COUNT)];
    }

    /**
     * 角色下线时回收该角色的全部标签缓存（顶层设计：防 CACHE 无界增长）。
     * 本版预留接口、未接入 Character 登出链（零回归约束：不动主链）；
     * 接入方须在持有对应锁后调用，避免与在途操作竞态。
     */
    public static void evict(int characterId) {
        for (int kind = 0; kind < KINDS; ++kind) {
            Lock lock = lockFor(characterId, kind);
            lock.lock();
            try {
                CACHE.remove(characterId * KINDS + kind);
            } finally {
                lock.unlock();
            }
        }
        log.info("[StorageBag] evicted cache char={}", characterId);
    }

    /**
     * 加载（或复用）该角色该标签的共享 StorageBag 实例，并从 DB 刷新独立槽位上限。
     * 调用方必须先获取 {@link #lockFor(int, int)}，否则 load 与 save 之间仍可能被并发插入。
     *
     * @return 全局唯一的共享实例（同一 charId+kind 恒为同一对象）
     */
    public static StorageBag load(int characterId, int kind) {
        if (kind < 0 || kind >= KINDS) {
            throw new IllegalArgumentException("bag kind out of range: " + kind);
        }
        final int key = characterId * KINDS + kind;
        // computeIfAbsent 保证并发下也只有一个实例被创建（原子）。
        StorageBag bag = CACHE.computeIfAbsent(key, k -> new StorageBag(characterId, kind));
        bag.slotLimit = StorageBagSlotDAO.loadSlotLimit(characterId, kind);
        try (Connection con = DatabaseConnection.getConnection()) {
            // 复用 ItemFactory：type=FACTORY.value，id=characterid（account=false）。
            // 数据一致性：先 load 到临时 list，全部成功后整体替换内存，
            // 避免 loadItems 中途异常把共享实例清空（旧数据是调用方回滚的唯一依据）。
            List<Item> loaded = new ArrayList<>();
            var loadedVersion = new ItemContainerVersion();
            for (Pair<Item, InventoryType> p : bag.factory.loadItems(con, characterId, false, loadedVersion)) {
                Item it = p.getLeft();
                // 2026-12-04 P0：历史脏数据 quantity=0（V1.0.17 DEFAULT 0 + 入库未赋值），
                // 快照下发0→客户端上轮"隐藏0"做成-1不显示数量。非装备补1。
                // 装备 quantity 原生也应为1（仅 UI 不显示数量），一并归一化。
                if (it != null && it.getQuantity() <= 0) it.setQuantity((short) 1);
                loaded.add(it);
            }
            // 2026-12-05 稀疏化（SPARSE-STORAGE-PLAN §5.2 脏数据防御）：
            // 按 DB position 直接放 slot，不重新编号——老数据 0..n 紧凑 → 天然视为前 n 槽占用；
            // 新空洞数据 0/5/10 → 原样采纳。越界/负数/重复 position 顺延到 [0,bound) 最小空槽，
            // 绝不丢件（bound=max(slotLimit,loaded.size()) 保证空槽数足以容纳全部道具）。
            TreeMap<Integer, Item> rebuilt = new TreeMap<>();
            final int bound = Math.max(bag.slotLimit, loaded.size());
            for (Item it : loaded) {
                int pos = it.getPosition();
                // 脏数据判定上界=slotLimit（不变量③）；合法 slot 内的老数据原样采纳。
                if (pos < 0 || pos >= bag.slotLimit || rebuilt.containsKey(pos)) {
                    int free = firstFreeSlot(rebuilt, bag.slotLimit);
                    if (free < 0) free = firstFreeSlot(rebuilt, bound); // 件数超上限：保件兜底
                    pos = (free >= 0) ? free : rebuilt.size();
                }
                it.setPosition((short) pos);
                rebuilt.put(pos, it);
            }
            bag.slots.clear();
            bag.slots.putAll(rebuilt);
            bag.storeVersion = loadedVersion;
        } catch (SQLException e) {
            log.error("[StorageBag] load failed char={} kind={}", characterId, kind, e);
            throw new RuntimeException("StorageBag load failed kind=" + kind, e);
        }
        return bag;
    }

    /** [0, bound) 内最小空槽；无空槽返回 -1。供 load 脏数据顺延与 store 分配共用。 */
    private static int firstFreeSlot(TreeMap<Integer, Item> slots, int bound) {
        for (int i = 0; i < bound; ++i) {
            if (!slots.containsKey(i)) return i;
        }
        return -1;
    }

    /** 落库（道具），调用方须已持有共享锁。 */
    public void save() {
        var expected = storeVersion.snapshot();
        try (Connection con = DatabaseConnection.getConnection()) {
            List<Pair<Item, InventoryType>> rows = new ArrayList<>();
            // 2026-12-05 稀疏化（S3）：按 slot 升序（TreeMap）遍历；保存前把 item.position
            // 与 map key 强制对齐（不变量①），DB position 原样落库，无 DDL/迁移。
            for (Map.Entry<Integer, Item> e : slots.entrySet()) {
                Item item = e.getValue();
                item.setPosition((short) (int) e.getKey());
                rows.add(new Pair<>(item, item.getInventoryType()));
            }
            factory.saveItems(rows, characterId, con, expected, null);
            log.info("[StorageBag] saved char={} kind={} items={} slotLimit={}",
                    characterId, kind, slots.size(), slotLimit);
        } catch (SQLException e) {
            log.error("[StorageBag] save failed char={} kind={}", characterId, kind, e);
            throw new RuntimeException("StorageBag save failed kind=" + kind, e);
        }
    }

    public int getKind() { return kind; }
    public int getCharacterId() { return characterId; }
    /** 稀疏视图：按 slot 升序的非空道具集合（wire 快照直接遍历，count=该项数）。 */
    public Collection<Item> getItems() { return slots.values(); }
    public int getSlotLimit() { return slotLimit; }
    public boolean isAtLimit() { return slots.size() >= slotLimit; }
    /** 占用槽数（供 handler 容量判断，与 getItems().size() 等价但语义更明确）。 */
    public int size() { return slots.size(); }

    /** 取指定 slot 的道具（真实网格序号，slot 可跳跃，空槽返回 null）。 */
    public Item getItem(int slot) {
        return slots.get(slot);
    }

    /**
     * 存入道具并分配到 [0,slotLimit) 第一个空 slot（稀疏 firstFreeSlot）。
     * 调用方须已持有共享锁。
     */
    public boolean store(Item item) {
        return store(item, -1);
    }

    /**
     * 2026-12-05 ② 同道具未达上限不叠加：slotMax>0 时先在袋内找同类未满栈合并，
     * 合并成功不占新槽（也不重复入袋）；无同类栈/合并失败再走 firstFreeSlot 原语义。
     * slotMax<=0（老调用点未传）保持旧行为，零回归。
     */
    public boolean store(Item item, int slotMax) {
        if (item == null) return false;
        if (item.getQuantity() <= 0) item.setQuantity((short) 1);
        // ② 同类未满栈合并（复用与 merge() 一致的可堆叠判定口径）。
        if (slotMax > 0 && canStackWith(item)) {
            for (Map.Entry<Integer, Item> e : slots.entrySet()) {
                Item existing = e.getValue();
                if (existing.getItemId() == item.getItemId()
                        && existing.getQuantity() + item.getQuantity() <= slotMax) {
                    existing.setQuantity((short) (existing.getQuantity() + item.getQuantity()));
                    return true; // 合并成功，item 不重复入袋
                }
            }
        }
        if (slots.size() >= slotLimit) return false;
        int free = firstFreeSlot(slots, slotLimit);
        if (free < 0) return false;
        item.setPosition((short) free);
        factory.receive(item, characterId);
        slots.put(free, item);
        return true;
    }

    /** 可堆叠判定：非装备、非 rechargeable（飞镖/子弹），与 merge() :388 同口径。 */
    private static boolean canStackWith(Item item) {
        return !(item instanceof org.gms.client.inventory.Equip)
                && !ItemConstants.isRechargeable(item.getItemId());
    }

    /**
     * 2026-12-05 拖到指定槽存入（SPARSE-STORAGE-PLAN §6.1 S6，D1=A 占用槽拒绝）：
     * 目标槽必须合法且为空——直接 slots.put(slot,item)，不再 min 钳位、不再全表重排。
     * 目标槽被占用 → false（提示"该槽已有道具"，不破坏被占道具）；越界/满 → false。
     * 调用方须已持有共享锁。
     */
    public boolean storeAt(Item item, int slot) {
        return storeAt(item, slot, -1);
    }

    /**
     * 2026-12-05 ②③ 拖到指定槽存入：
     *   · 目标空槽 → 原语义直接落 slot（不变）；
     *   · 目标占用 + 同类未满栈（slotMax>0）→ 合并到 existing，return true（②）；
     *   · 目标占用 + 异类/满栈 → return false，由 handler 判定是否 swap（③）。
     * slotMax<=0 保持旧 D1=A 占用拒绝，零回归。
     */
    public boolean storeAt(Item item, int slot, int slotMax) {
        if (item == null || slot < 0 || slot >= slotLimit) {
            return false;
        }
        if (item.getQuantity() <= 0) item.setQuantity((short) 1);
        Item existing = slots.get(slot);
        if (existing != null) {
            // ② 同类未满栈合并：非装备/非rechargeable/同itemId/合并后<=slotMax。
            if (slotMax > 0 && canStackWith(item)
                    && existing.getItemId() == item.getItemId()
                    && existing.getQuantity() + item.getQuantity() <= slotMax) {
                existing.setQuantity((short) (existing.getQuantity() + item.getQuantity()));
                return true; // 合并成功，item 不重复入袋
            }
            return false; // 异类/满栈：交给 handler ③ swap
        }
        if (slots.size() >= slotLimit) return false;
        item.setPosition((short) slot);
        factory.receive(item, characterId);
        slots.put(slot, item);
        return true;
    }

    /**
     * 2026-12-05 稀疏化（S7）：WITHDRAW 失败/卸装归还时放回原槽，不重排其它槽。
     * 原槽被占（并发边界）→ 顺延到 [0,slotLimit) 最小空槽保件；无空槽则拒绝。
     * 调用方须已持有共享锁。
     *
     * @return true=成功放回；false=无法放回（调用方须自行兜底，如丢邮件）
     */
    public boolean restore(int slot, Item item) {
        if (item == null || slot < 0) return false;
        int target = slot;
        // 不变量③：key 必须在 [0,slotLimit)；越界原槽（极端脏数据/上限收缩）先找最小空槽。
        if (target >= slotLimit || slots.containsKey(target)) {
            int free = firstFreeSlot(slots, slotLimit);
            if (free < 0) return false;
            target = free;
        }
        if (item.getQuantity() <= 0) item.setQuantity((short) 1);
        item.setPosition((short) target);
        factory.receive(item, characterId);
        slots.put(target, item);
        log.info("[StorageBag] restored char={} kind={} slot={} (requested={})",
                characterId, kind, target, slot);
        return true;
    }

    /** 取出道具（按 real slot）；空洞不重排，其余槽 position 不变。调用方须已持有共享锁。 */
    public Item takeOut(int slot) {
        Item removed = slots.remove(slot);
        return removed; // 不重排：slot 变空洞，符合稀疏语义
    }

    /**
     * 袋内换位（MOVE，S9）：把 from 道具移到 to；to 为空槽也可落。
     * to 被占 → 两槽交换；只动这两槽，其他 slot/position 不变。调用方须已持有共享锁。
     */
    public void move(int from, int to) {
        if (from < 0 || from >= slotLimit || to < 0 || to >= slotLimit || from == to) {
            return;
        }
        Item src = slots.get(from);
        if (src == null) return; // 源空槽无可移动
        Item dst = slots.get(to);
        if (dst != null) {
            dst.setPosition((short) from);
            slots.put(from, dst);
        } else {
            slots.remove(from);
        }
        src.setPosition((short) to);
        slots.put(to, src);
    }

    /**
     * 2026-12-05 自动整理（SORT，D2=A 紧凑填洞，SPARSE-STORAGE-PLAN §6.1 S10）：
     * 收集非空道具按 itemId 稳定排序后紧凑落到 slot 0..n-1，填掉所有空洞。
     * 只改重排道具的 position，不改数量/属性；调用方须已持有共享锁。
     *
     * @return 是否发生了实际 slot 变化（供 handler 判定是否 save）
     */
    public boolean sort() {
        if (slots.isEmpty()) {
            return false;
        }
        // TreeMap 按 key 升序取值 = 原 slot 顺序；List.sort 稳定 → 同 id 保持原相对顺序。
        List<Item> ordered = new ArrayList<>(slots.values());
        ordered.sort((a, b) -> Integer.compare(a.getItemId(), b.getItemId()));
        // D2=A 紧凑填洞：即便 id 已递增，只要 key 不是紧凑的 0..n-1（有洞/跳跃），
        // 也必须判 changed，否则 handler 不 save → DB 留旧 position，与内存脱节。
        boolean changed = false;
        int i = 0;
        for (Map.Entry<Integer, Item> e : slots.entrySet()) {
            if (e.getKey() != i || ordered.get(i) != e.getValue()) {
                changed = true;
                break;
            }
            ++i;
        }
        if (!changed) {
            return false;
        }
        slots.clear();
        i = 0;
        for (Item item : ordered) {
            item.setPosition((short) i);
            slots.put(i, item);
            ++i;
        }
        return true;
    }

    /**
     * 2026-12-05 同类堆叠合并（MERGE，D3=A 留洞）：重复 itemId 数量累加到首个，
     * 被合并的槽从 slots 移除后留空（不紧凑化、不重排其它槽 position）。调用方须已持有共享锁。
     */
    public void merge() {
        java.util.Map<Integer, Item> first = new java.util.HashMap<>();
        java.util.List<Item> toRemove = new java.util.ArrayList<>();
        // 按 slot 升序（ TreeMap.values()）遍历，"首个"=最小 slot 的同 id 道具，与旧语义一致。
        for (Item item : slots.values()) {
            Item prev = first.get(item.getItemId());
            if (prev != null && item.getQuantity() > 0) {
                // 只在可堆叠（非装备）时合并。
                if (!(item instanceof org.gms.client.inventory.Equip)) {
                    prev.setQuantity((short) Math.min(Short.MAX_VALUE, prev.getQuantity() + item.getQuantity()));
                    toRemove.add(item);
                    continue;
                }
            }
            first.put(item.getItemId(), item);
        }
        for (Item item : toRemove) {
            slots.remove((int) item.getPosition()); // 被合并槽留洞
        }
    }

    /**
     * 2026-12-01 槽位扩充：把本标签 slotLimit += delta，并持久化到 DB。
     * 调用方须已持有共享锁；「点券扣除/回滚」由 handler 在同一锁内完成，保证原子。
     *
     * @return 持久化成功 true；写库失败 false（handler 据此回滚点券与内存上限）
     */
    public boolean expand(int delta, int newLimit) {
        if (!StorageBagSlotDAO.saveSlotLimit(characterId, kind, newLimit)) {
            return false;
        }
        this.slotLimit = newLimit;
        log.info("[StorageBag] expanded char={} kind={} slotLimit {} -> {}",
                characterId, kind, newLimit - delta, newLimit);
        return true;
    }

    /**
     * 2026-12-01 用途分类重写（用户拍板）：该分类是否接受此道具。
     *
     * 旧实现按 InventoryType 比对（kind0=EQUIP/1=USE/2=SETUP/3=ETC/4=CASH）——
     * 这是"AUTO 误收装备"根因：装备 tab 把全部 EQUIP 收了进去。
     * 新口径按道具用途（用户原话"卷轴/矿石/坐骑/椅子"），映射：
     *   tab0 装备 → 不收（装备不进扩展背包，恒 false）
     *   tab1 消耗 → 卷轴
     *   tab2 设置 → 椅子 + 坐骑
     *   tab3 其他 → 矿石
     *   tab4 特殊 → 现金道具
     * 判据统一收口 ItemConstants.is*BagAllowed（均用本端现成判据，见其注释）。
     */
    public static boolean accepts(int kind, int itemId) {
        // 2026-12-04 用户拍板：统一按【背包类型】分类（与客户端
        // UIBagWindow.kind_for_item_id → InventoryType.by_item_id 同口径），
        // 不再按"用途"(卷轴/矿石/坐骑/椅子)细分——飞镖/药水/子弹等消耗品此前全被拒。
        // 号段：1xxxxx=装备 2xxxxx=消耗 3xxxxx=设置 4xxxxx=其他 5xxxxx=现金。
        int head = Math.abs(itemId) / 1000000;
        // 与客户端 InventoryType::by_item_id 同口径：首位 1=装备 2=消耗 3=设置 4=其他 5=现金。
        switch (kind) {
            case 0: return head == 1;  // EQUIP
            case 1: return head == 2;  // USE（含飞镖207/药水2000/子弹233等）
            case 2: return head == 3;  // SETUP
            case 3: return head == 4;  // ETC
            case 4: return head == 5;  // CASH
            default: return false;
        }
    }

    /**
     * kind → 角色背包 InventoryType（仅用于 DEPOSIT/AUTO 定位"去哪个背包格子取道具"）。
     * 2026-12-01：不再用于 accepts 分类判定，只作扫描源容器的路由：
     *   卷轴(tab1)在 USE、椅子+坐骑(tab2)在 SETUP、矿石(tab3)在 ETC、现金(tab4)在 CASH/EQUIP。
     * 保留 EQUIP→EQUIP 仅为枚举完整；tab0 不收、不会走到这里。
     */
    public static InventoryType kindToInventoryType(int kind) {
        switch (kind) {
            case 0: return InventoryType.EQUIP;
            case 1: return InventoryType.USE;
            case 2: return InventoryType.SETUP;
            case 3: return InventoryType.ETC;
            case 4: return InventoryType.CASH;
            default: return null;
        }
    }
}
