package org.gms.server.setitem;

import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.Pet;
import org.gms.net.packet.Packet;
import org.gms.dao.mapper.SetItemMapper;
import org.gms.manager.ServerManager;
import org.gms.server.ItemInformationProvider;
import org.gms.net.server.Server;
import org.gms.net.server.world.World;
import org.gms.util.PacketCreator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** 装备与召唤宠物共用一份目录和计数规则，DB 设置覆盖内置套装。 */
@Slf4j
public final class SetItemManager {
    private static volatile SetCatalog catalog = new SetCatalog(Map.of(), Map.of());
    private static volatile boolean loaded = false;

    private SetItemManager() { }

    private static SetItemMapper mapper() {
        return ServerManager.getApplicationContext().getBean(SetItemMapper.class);
    }

    /** 启动/热更全量加载：读 DB → 构建两张不可变映射 → 原子替换。 */
    public static synchronized void reload() {
        try {
            catalog = SetCatalog.read(EquipmentSetCorrections.resolve(mapper().selectAll()),
                    ItemInformationProvider.getInstance()::itemExists);
            loaded = true;
            log.info("[SetItem] loaded {} sets / {} item mappings",
                    catalog.definitions().size(), catalog.items().size());
        } catch (Exception e) {
            log.error("[SetItem] reload failed", e);
            return;
        }
        refreshOnlinePlayers();
    }

    public static void ensureLoaded() {
        if (!loaded) reload();
    }

    /** 热更新后刷新在线玩家：重算属性 + 重发套装展示包。 */
    private static void refreshOnlinePlayers() {
        Server server = Server.getInstance();
        if (server == null || server.getWorlds() == null) return;
        for (World world : server.getWorlds()) {
            if (world == null) continue;
            for (Character chr : world.getPlayerStorage().getAllCharacters()) {
                if (chr == null) continue;
                try {
                    chr.refreshWornStats();
                } catch (Exception e) {
                    log.warn("[SetItem] refresh player {} failed: {}", chr.getName(), e.getMessage());
                }
            }
        }
    }

    public static int getSetId(int itemId) {
        return catalog.items().getOrDefault(itemId, 0);
    }

    public static boolean isSetEnabled(int setId) {
        SetDefinition def = getDefinition(setId);
        return def != null && def.enabled;
    }

    public static SetDefinition getDefinition(int setId) {
        return catalog.definitions().get(setId);
    }

    /** 套装包含的 itemIds（发包给客户端建立 item→set 映射）。 */
    public static Set<Integer> getItemIds(int setId) {
        SetDefinition def = getDefinition(setId);
        return def == null ? null : java.util.Collections.unmodifiableSet(def.itemIds);
    }

    /** tier 加成键值（发包给客户端本地 SetItemData→CharStats 注入）。 */
    public static final class TierKV {
        public final int count;
        public final String statKey;
        public final int value;
        public TierKV(int count, String statKey, int value) {
            this.count = count; this.statKey = statKey; this.value = value;
        }
    }

    /**
     * 把 SetBonus 展开成客户端认识的 stat_key → value 列表。
     * key 与客户端 Player.cpp:141-164 严格对齐：
     * 固定数值用 EquipStat 名，damR→DAMAGE、bdR/nbdR→BOSS、ignoreMobpdpR/mdR→IGNOREDEF。
     */
    public static List<TierKV> getTierKVs(int setId) {
        SetDefinition def = getDefinition(setId);
        return def == null ? List.of() : tiers(def);
    }

    private static List<TierKV> tiers(SetDefinition def) {
        List<TierKV> out = new ArrayList<>();
        for (Map.Entry<Integer, SetBonus> e : def.tiers.entrySet()) {
            int count = e.getKey();
            SetBonus b = e.getValue();
            if (b == null || !b.tierEnabled) continue;
            addKV(out, count, "STR", b.str); addKV(out, count, "DEX", b.dex);
            addKV(out, count, "INT", b.int_); addKV(out, count, "LUK", b.luk);
            addKV(out, count, "HP", b.mhp); addKV(out, count, "MP", b.mmp);
            addKV(out, count, "WATK", b.pad); addKV(out, count, "MAGIC", b.mad);
            addKV(out, count, "WDEF", b.pdd); addKV(out, count, "MDEF", b.mdd);
            addKV(out, count, "ACC", b.acc); addKV(out, count, "AVOID", b.eva);
            addKV(out, count, "SPEED", b.speed); addKV(out, count, "JUMP", b.jump);
            // 基础百分比（按裸属性）→ 客户端 add_percent 通道
            addKV(out, count, "HP_RATE", b.mhpR); addKV(out, count, "MP_RATE", b.mmpR);
            addKV(out, count, "STR_RATE", b.strR); addKV(out, count, "DEX_RATE", b.dexR);
            addKV(out, count, "INT_RATE", b.intR); addKV(out, count, "LUK_RATE", b.lukR);
            // 战斗百分比 → 客户端 Player.cpp 认识的 key
            addKV(out, count, "DAMAGE", b.combatStats.getOrDefault("damR", 0));
            addKV(out, count, "BOSS", b.combatStats.getOrDefault("bdR", 0)
                    + b.combatStats.getOrDefault("nbdR", 0));
            addKV(out, count, "IGNOREDEF", b.combatStats.getOrDefault("ignoreMobpdpR", 0)
                    + b.combatStats.getOrDefault("ignoreMobmdR", 0));
        }
        return out;
    }

    private static void addKV(List<TierKV> out, int count, String key, int value) {
        if (value != 0) out.add(new TierKV(count, key, value));
    }

    public static List<SetDefinition> listAllDefinitions() {
        List<SetDefinition> out = new ArrayList<>(catalog.definitions().values());
        out.sort(Comparator.comparingInt(d -> d.setId));
        return out;
    }

    public static String itemIdsToCsv(SetDefinition def) {
        if (def == null || def.itemIds.isEmpty()) return "";
        List<Integer> ids = new ArrayList<>(def.itemIds);
        Collections.sort(ids);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(ids.get(i));
        }
        return sb.toString();
    }

    /** 直接属性和套装件数使用相同的真实召唤槽、物品有效期和宠装兼容条件。 */
    public static Predicate<Item> activePetGear(Character chr) {
        long now = System.currentTimeMillis();
        Pet[] pets = SetWearing.activePets(chr, now);
        return item -> SetWearing.matchesPet(pets, item, now);
    }

    public static SetBonus getBonusCumulative(int setId, int equipCount) {
        return bonusFor(getDefinition(setId), equipCount);
    }

    static SetBonus bonusFor(SetDefinition def, int equipCount) {
        if (def == null || !def.enabled || equipCount <= 0) return null;
        SetBonus total = new SetBonus();
        List<Integer> counts = new ArrayList<>(def.tiers.keySet());
        Collections.sort(counts);
        boolean any = false;
        for (int need : counts) {
            if (equipCount < need || (def.exactTier && need != equipCount)) continue;
            SetBonus tier = def.tiers.get(need);
            if (tier == null || !tier.tierEnabled) continue;
            total.merge(tier);
            any = true;
        }
        return any ? total : null;
    }

    public static SetBonus getSetBonus(Character chr, int setId) {
        SetWearing view = SetWearing.capture(catalog, chr);
        return bonusFor(view.catalog().definitions().get(setId), view.parts(setId).size());
    }

    public static SetBonus getTotalSetBonus(Character chr) {
        return SetWearing.capture(catalog, chr).total();
    }

    public static String buildSetBonusText(Character chr, int setId) {
        SetWearing view = SetWearing.capture(catalog, chr);
        return text(view.catalog().definitions().get(setId), view.parts(setId).size());
    }

    private static String text(SetDefinition def, int count) {
        if (def == null || !def.enabled) return "";
        SetBonus bonus = bonusFor(def, count);
        StringBuilder sb = new StringBuilder();
        int need = def.requiredParts();
        sb.append(def.setName).append(" (").append(count).append('/').append(need).append(")");
        if (bonus != null) appendBonusLines(sb, bonus);
        return sb.toString().trim();
    }

    private static void appendBonusLines(StringBuilder sb, SetBonus b) {
        line(sb, "STR", b.str); line(sb, "DEX", b.dex);
        line(sb, "INT", b.int_); line(sb, "LUK", b.luk);
        line(sb, "HP", b.mhp); line(sb, "MP", b.mmp);
        line(sb, "攻击力", b.pad); line(sb, "魔法力", b.mad);
        line(sb, "防御力", b.pdd); line(sb, "魔法防御", b.mdd);
        line(sb, "命中", b.acc); line(sb, "回避", b.eva);
        line(sb, "移动速度", b.speed); line(sb, "跳跃力", b.jump);
        line(sb, "STR", b.strR, true); line(sb, "DEX", b.dexR, true);
        line(sb, "INT", b.intR, true); line(sb, "LUK", b.lukR, true);
        line(sb, "HP", b.mhpR, true); line(sb, "MP", b.mmpR, true);
        for (Map.Entry<String, Integer> e : b.combatStats.entrySet())
            line(sb, e.getKey(), e.getValue(), true);
    }

    private static void line(StringBuilder sb, String label, int value) { line(sb, label, value, false); }
    private static void line(StringBuilder sb, String label, int value, boolean percent) {
        if (value == 0) return;
        sb.append("\r\n").append(label).append(" : +").append(value);
        if (percent) sb.append('%');
    }

    /** need=0 保留为快照元数据，历史客户端不会把它当成属性。 */
    private static byte[] entry(SetDefinition def, Map<Integer, Integer> parts) {
        List<TierKV> fields = tiers(def);
        fields.add(new TierKV(0, "COUNT", parts.size()));
        Integer preview = def.ridePreview.get(parts.size());
        if (preview != null) fields.add(new TierKV(0, "RIDE_PREVIEW", preview));
        fields.add(new TierKV(0, "COMPLETE", def.requiredParts()));
        if (def.exactTier) fields.add(new TierKV(0, "EXACT", 1));
        def.parts.forEach((id, group) -> fields.add(new TierKV(0, "GROUP:" + id, group)));
        parts.values().forEach(id -> fields.add(new TierKV(0, "ACTIVE:" + id, 1)));
        return PacketCreator.setBonusEntry(def.setId, true, text(def, parts.size()), def.itemIds, fields);
    }

    static List<Packet> snapshot(SetWearing view) {
        List<byte[]> entries = new ArrayList<>();
        for (SetDefinition def : view.catalog().definitions().values()) {
            if (def.enabled && !def.itemIds.isEmpty()) entries.add(entry(def, view.parts(def.setId)));
        }
        return PacketCreator.setBonusFrames(entries, true, view.petGear());
    }

    public static void sendSetBonusPackets(Character chr) {
        if (chr == null) return;
        long revision = chr.beginSetSnapshot(true);
        chr.sendSetPackets(revision, snapshot(SetWearing.capture(catalog, chr)));
    }

    public static void sendSetBonusPacket(Character chr, int id) {
        long revision = chr.beginSetSnapshot(false);
        SetWearing view = SetWearing.capture(catalog, chr);
        SetDefinition def = view.catalog().definitions().get(id);
        byte[] entry = def != null && def.enabled && !def.itemIds.isEmpty()
                ? entry(def, view.parts(id))
                : PacketCreator.setBonusEntry(id, false, "", Set.of(), List.of());
        chr.sendSetPackets(revision, PacketCreator.setBonusFrames(List.of(entry), false, Map.of()));
    }
}
