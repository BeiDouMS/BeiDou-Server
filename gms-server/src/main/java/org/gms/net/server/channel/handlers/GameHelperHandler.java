package org.gms.net.server.channel.handlers;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.GameHelperDataService;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.dao.entity.CharactersDO;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.OutPacket;
import org.gms.net.server.channel.Channel;
import org.gms.net.server.world.World;
import org.gms.client.inventory.Item;
import org.gms.server.ItemInformationProvider;
import org.gms.server.maps.AbstractMapObject;
import org.gms.server.maps.HiredMerchant;
import org.gms.server.maps.PlayerShop;
import org.gms.server.maps.PlayerShopItem;
import org.gms.service.CharacterService;
import org.gms.manager.ServerManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 游戏助手 排行/市场 C→S handler（2026-12-18）。
 *
 * wire 与客户端 MapleStory-Client/docs/features/game-helper/PROTOCOL.md 对齐：
 *   GAME_RANK_ACTION 0x37A1: int mode
 *     mode 1/2 等级/人气榜 + short page；3 我的排名 + byte rankType；4 搜索 + byte + string
 *     → S→C GAME_RANK_LIST 0x37A1 / GAME_RANK_MY 0x37A2
 *   MARKET_SEARCH_ACTION 0x37A3: int mode
 *     mode 1 搜索 string+short channel；2 刷新 string；3 详情 int itemId+short channel
 *     → S→C MARKET_SEARCH_LIST 0x37A3 / MARKET_ITEM_DETAIL 0x37A4
 *
 * 数据源全部现成：
 *   排行 CharacterService.getWorldRankPlayers / CharactersDO.fame / Server.playerRanking
 *   市场 World.getAvailableItemBundles（活跃雇佣商店 + 个人商店在售条目，按价排序）
 */
public final class GameHelperHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(GameHelperHandler.class);
    private static final int PAGE_SIZE = 100;
    private static final int MAX_ROWS = 200;

    private static CharacterService characterService() {
        return ServerManager.getApplicationContext().getBean(CharacterService.class);
    }

    /** true=排行 handler（0x37A1），false=市场 handler（0x37A3）。 */
    private final boolean rankMode;

    public GameHelperHandler() { this(true); }
    public GameHelperHandler(boolean rankMode) { this.rankMode = rankMode; }

    @Override
    public void handlePacket(InPacket p, Client c) {
        Character self = c.getPlayer();
        if (self == null) return;
        if (rankMode) handleRank(p, c, self);
        else handleMarket(p, c, self);
    }

    // ── 排行 ─────────────────────────────────────────────────────────────────
    private void handleRank(InPacket p, Client c, Character self) {
        int mode = p.readInt();
        World world = c.getWorldServer();
        switch (mode) {
            case 1: case 2: {
                int page = p.readShort();
                boolean byFame = (mode == 2);
                List<CharactersDO> pool = loadRankPool(world, byFame);
                int from = Math.max(0, page * PAGE_SIZE);
                int to = Math.min(pool.size(), from + PAGE_SIZE);

                List<CharactersDO> pageRows = pool.subList(from, to);
                Map<Integer, List<Integer>> equipMap = loadEquippedItems(pageRows);

                OutPacket out = OutPacket.create(SendOpcode.GAME_RANK_LIST);
                out.writeShort(page);
                out.writeShort(to - from);
                for (int i = from; i < to; i++) {
                    writeRankRow(out, i + 1, pool.get(i), equipMap);
                }
                c.sendPacket(out);
                break;
            }
            case 3: {
                boolean byFame = p.readByte() != 0;
                List<CharactersDO> pool = loadRankPool(world, byFame);
                int rank = 0, level = self.getLevel(), pop = self.getFame();
                for (int i = 0; i < pool.size(); i++) {
                    if (Optional_int(pool.get(i).getId()) == self.getId()) { rank = i + 1; break; }
                }
                OutPacket out = OutPacket.create(SendOpcode.GAME_RANK_MY);
                out.writeByte((byte) (byFame ? 1 : 0));
                out.writeInt(rank);
                out.writeInt(level);
                out.writeInt(pop);
                c.sendPacket(out);
                break;
            }
            case 4: {
                boolean byFame = p.readByte() != 0;
                String keyword = p.readString();
                List<CharactersDO> pool = loadRankPool(world, byFame);
                List<CharactersDO> matched = new ArrayList<>();
                List<Integer> matchedRanks = new ArrayList<>();
                for (int i = 0; i < pool.size() && matched.size() < PAGE_SIZE; i++) {
                    CharactersDO ch = pool.get(i);
                    if (ch.getName() == null || !ch.getName().toLowerCase().contains(keyword.toLowerCase())) continue;
                    matched.add(ch);
                    matchedRanks.add(i + 1);
                }
                Map<Integer, List<Integer>> equipMap = loadEquippedItems(matched);
                OutPacket out = OutPacket.create(SendOpcode.GAME_RANK_LIST);
                out.writeShort((short) 0);
                out.writeShort((short) matched.size());
                for (int i = 0; i < matched.size(); i++) {
                    writeRankRow(out, matchedRanks.get(i), matched.get(i), equipMap);
                }
                c.sendPacket(out);
                break;
            }
            default:
                log.warn("[GameHelper] unknown rank mode={}", mode);
        }
    }

    private List<CharactersDO> loadRankPool(World world, boolean byFame) {
        List<CharactersDO> pool = new ArrayList<>();
        try {
            int wid = world == null ? 0 : world.getId();
            // 人气榜走独立 DB 查询（按 fame 降序），等级榜走既有等级查询；
            // 两者都是全量候选，不在「等级前50」里二次排序。
            pool.addAll(byFame ? characterService().getWorldRankPlayersByFame(wid)
                               : characterService().getWorldRankPlayers(wid));
        } catch (Exception e) {
            log.warn("[GameHelper] rank query failed", e);
        }
        if (pool.size() > MAX_ROWS) pool = new ArrayList<>(pool.subList(0, MAX_ROWS));
        return pool;
    }

    private static int Optional_int(Integer v) { return v == null ? 0 : v; }

    private void writeRankRow(OutPacket out, int rank, CharactersDO ch, Map<Integer, List<Integer>> equipMap) {
        int cid = Optional_int(ch.getId());
        out.writeInt(rank);
        out.writeInt(cid);
        out.writeString(ch.getName() == null ? "" : ch.getName());
        out.writeInt(ch.getJob() == null ? 0 : ch.getJob());
        out.writeInt(Optional_int(ch.getLevel()));
        out.writeInt(Optional_int(ch.getFame()));
        out.writeShort(ch.getWorld() == null ? 0 : ch.getWorld());
        // 外观字段：gender + skin + face + hair + 穿戴装备列表（供排行右侧渲染真实角色形象）
        out.writeByte((byte) Optional_int(ch.getGender()));
        out.writeByte((byte) Optional_int(ch.getSkincolor()));
        out.writeInt(Optional_int(ch.getFace()));
        out.writeInt(Optional_int(ch.getHair()));
        List<Integer> eqs = equipMap.getOrDefault(cid, List.of());
        int n = Math.min(20, eqs.size());
        out.writeByte((byte) n);
        for (int i = 0; i < n; i++) {
            out.writeInt(eqs.get(i));
        }
    }

    private Map<Integer, List<Integer>> loadEquippedItems(List<CharactersDO> chars) {
        Map<Integer, List<Integer>> map = new HashMap<>();
        if (chars == null || chars.isEmpty()) return map;
        List<Integer> ids = new ArrayList<>();
        for (CharactersDO ch : chars) if (ch.getId() != null) ids.add(ch.getId());
        if (ids.isEmpty()) return map;
        try (var store = GameHelperDataService.open()) {
            {
                for (StoreRow rs : store.equippedItems(ids)) {
                    int cid = rs.getInt("characterid");
                    int iid = rs.getInt("itemid");
                    if (iid > 0) map.computeIfAbsent(cid, k -> new ArrayList<>()).add(iid);
                }
            }
        } catch (Exception e) {
            log.warn("[GameHelper] loadEquippedItems failed: {}", e.getMessage());
        }
        return map;
    }

    // ── 市场 ─────────────────────────────────────────────────────────────────
    private void handleMarket(InPacket p, Client c, Character self) {
        int mode = p.readInt();
        World world = c.getWorldServer();
        if (world == null) return;
        switch (mode) {
            case 1: case 2: {
                String keyword = p.readString();
                if (mode == 1) p.readShort(); // channelId（保留：当前按全世界聚合）
                int itemId = parseItemId(keyword);
                List<Found> found = searchMarket(world, itemId, keyword);
                OutPacket out = OutPacket.create(SendOpcode.MARKET_SEARCH_LIST);
                out.writeShort((short) Math.min(found.size(), MAX_ROWS));
                for (int i = 0; i < found.size() && i < MAX_ROWS; i++) {
                    Found f = found.get(i);
                    long[] trade = org.gms.service.MarketTradeLogService.stats(f.itemId);
                    out.writeInt(f.itemId);
                    out.writeString(f.name);
                    out.writeLong(f.price);
                    out.writeLong(trade[0]); // avg7d：真实七日成交均价（无成交为0）
                    out.writeInt(f.stock);
                    out.writeShort((short) f.channel);
                    out.writeInt(f.mapId);
                    out.writeInt(f.ownerId);
                }
                c.sendPacket(out);
                break;
            }
            case 3: {
                int itemId = p.readInt();
                p.readShort(); // channel（当前全世界聚合，忽略）
                List<Found> found = searchMarket(world, itemId, "");
                Found pick = found.isEmpty() ? null : found.get(0);
                OutPacket out = OutPacket.create(SendOpcode.MARKET_ITEM_DETAIL);
                out.writeInt(itemId);
                out.writeShort((short) (pick == null ? -1 : pick.channel));
                out.writeLong(pick == null ? 0 : pick.price);
                // 七日均价：真实成交记录聚合（无成交时 0，客户端显示"暂无成交"）。
                long[] trade = org.gms.service.MarketTradeLogService.stats(itemId);
                out.writeLong(trade[0]);
                out.writeInt(pick == null ? 0 : pick.stock);
                out.writeInt(pick == null ? 0 : pick.mapId);
                out.writeString(pick == null ? "" : pick.mapName);
                out.writeString(pick == null ? "" : pick.owner);
                // 追加扩展字段（向后兼容）：是否雇佣商店 + 每组件数 + 七日成交件数 + 店名
                out.writeByte((byte) (pick != null && pick.isHired ? 1 : 0));
                out.writeInt(pick == null ? 1 : Math.max(1, pick.bundleSize));
                out.writeInt((int) Math.min(Integer.MAX_VALUE, trade[1]));
                out.writeString(pick == null ? "" : pick.shopName);
                c.sendPacket(out);
                break;
            }
            default:
                log.warn("[GameHelper] unknown market mode={}", mode);
        }
    }

    private record Found(int itemId, String name, long price, int stock, int channel,
                         int mapId, String mapName, int ownerId, String owner,
                         boolean isHired, int bundleSize, String shopName) {}

    private List<Found> searchMarket(World world, int itemId, String keyword) {
        List<Found> out = new ArrayList<>();
        try {
            List<org.gms.util.Pair<PlayerShopItem, AbstractMapObject>> bundles =
                    itemId > 0 ? world.getAvailableItemBundles(itemId) : allMarketBundles(world);
            // 无活跃摆摊时，回退到 shopitems 表造演示数据（用户要求"造测试数据"）。
            if (bundles.isEmpty()) {
                try (var store = GameHelperDataService.open()) {
                {
                    for (StoreRow rs : store.marketItems(itemId)) {
                            int iid = rs.getInt("itemid");
                            String name = itemName(iid);
                            if (!keyword.isEmpty() && !name.toLowerCase().contains(keyword.toLowerCase())
                                    && !String.valueOf(iid).equals(keyword)) continue;
                            out.add(new Found(iid, name, rs.getLong("price"), 1, 1,
                                    910000001, "自由市场<1>洞", 0, "摊主" + rs.getInt("shopid"),
                                    true, 1, "雇佣商店 #" + rs.getInt("shopid")));
                        }
                    }
                }
                out.sort(Comparator.comparingLong(Found::price));
                return out;
            }
            for (var pair : bundles) {
                PlayerShopItem psi = pair.getLeft();
                AbstractMapObject shop = pair.getRight();
                Item item = psi.getItem();
                if (item == null) continue;
                int iid = item.getItemId();
                String name = itemName(item);
                if (!keyword.isEmpty() && !name.toLowerCase().contains(keyword.toLowerCase())
                        && !String.valueOf(iid).equals(keyword)) continue;
                int channel = -1, mapId = 0, ownerId = 0;
                String mapName = "", owner = "", shopName = "";
                boolean isHired = false;
                if (shop instanceof HiredMerchant hm) {
                    isHired = true;
                    channel = hm.getChannel(); ownerId = hm.getOwnerId(); owner = hm.getOwner();
                    shopName = hm.getDescription() == null ? "" : hm.getDescription();
                    if (hm.getMap() != null) { mapId = hm.getMap().getId(); mapName = hm.getMap().getMapName(); }
                } else if (shop instanceof PlayerShop ps) {
                    // PlayerShop.getOwner() 返回 Character；无 getOwnerId()/getMap()，
                    // 用 getMapId()（数字）与 owner 角色对象取信息。
                    isHired = false;
                    channel = ps.getChannel();
                    mapId = ps.getMapId();
                    shopName = ps.getDescription() == null ? "" : ps.getDescription();
                    Character ownerChr = ps.getOwner();
                    if (ownerChr != null) { owner = ownerChr.getName(); ownerId = ownerChr.getId(); }
                }
                int bundleSize = Math.max(1, (int) item.getQuantity());
                out.add(new Found(iid, name, psi.getPrice(), psi.getBundles(), channel,
                        mapId, mapName, ownerId, owner, isHired, bundleSize, shopName));
            }
        } catch (Exception e) {
            log.warn("[GameHelper] market search failed", e);
        }
        out.sort(Comparator.comparingLong(Found::price));
        return out;
    }

    /** 全量在售（关键字搜索、itemId=0 时）：遍历所有活跃商店条目。 */
    private List<org.gms.util.Pair<PlayerShopItem, AbstractMapObject>> allMarketBundles(World world) {
        List<org.gms.util.Pair<PlayerShopItem, AbstractMapObject>> all = new ArrayList<>();
        for (HiredMerchant hm : world.getActiveMerchants())
            for (PlayerShopItem psi : hm.getItems())
                all.add(new org.gms.util.Pair<>(psi, hm));
        for (PlayerShop ps : world.getActivePlayerShops())
            for (PlayerShopItem psi : ps.getItems())
                all.add(new org.gms.util.Pair<>(psi, ps));
        return all;
    }

    private String itemName(Item item) {
        return itemName(item.getItemId());
    }

    private String itemName(int itemId) {
        try {
            String n = ItemInformationProvider.getInstance().getName(itemId);
            return n == null ? String.valueOf(itemId) : n;
        } catch (Exception e) {
            return String.valueOf(itemId);
        }
    }

    private int parseItemId(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; }
    }
}
