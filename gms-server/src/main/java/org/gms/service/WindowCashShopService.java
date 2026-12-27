package org.gms.service;

import com.mybatisflex.core.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.client.DamageSkinCatalog;
import org.gms.dao.entity.XyCashShopCategoryDO;
import org.gms.dao.entity.XyCashShopCategoryItemDO;
import org.gms.dao.entity.XyCashShopItemDO;
import org.gms.dao.mapper.XyCashShopCategoryItemMapper;
import org.gms.dao.mapper.XyCashShopCategoryMapper;
import org.gms.dao.mapper.XyCashShopItemMapper;
import org.gms.exception.BizException;
import org.gms.model.dto.WindowCashShopClientSyncReqDTO;
import org.gms.model.dto.WindowCashShopClientSyncRtnDTO;
import org.gms.model.dto.WindowCashShopIconSyncReqDTO;
import org.gms.model.dto.WindowCashShopIconSyncRtnDTO;
import org.gms.server.ItemInformationProvider;
import org.gms.server.cashshop.CashShopAssetCheck;
import org.gms.server.cashshop.CashShopCatalog;
import org.gms.server.cashshop.CashShopClickType;
import org.gms.server.cashshop.CashShopItemNames;
import org.gms.server.cashshop.CashShopTaxonomy;
import org.gms.server.cashshop.CashShopWindowPackets;
import org.gms.server.cashshop.ClientDataPath;
import org.gms.server.cashshop.DamageSkinCashItems;
import org.gms.server.cashshop.InventorySlotCashItems;
import org.gms.util.RequireUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.DirectoryStream;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 窗口现金商城管理：分类/商品 CRUD、关联、目录装载、TSV 导入、热重载与游戏内 taxonomy/gate。
 * <p>
 * 移植自 S10；伤害皮肤本体按 {@link DamageSkinCashItems} 虚拟 SKU 入库并同步
 * {@link DamageSkinCatalog} 目录，图标同步 / 客户端 Data 扫描 / XY 玩法种子仍按隔离降级桩处理。
 */
@Slf4j
@Service("windowCashShopService")
@RequiredArgsConstructor
public class WindowCashShopService {
    private final XyCashShopCategoryMapper categoryMapper;
    private final XyCashShopItemMapper itemMapper;
    private final XyCashShopCategoryItemMapper categoryItemMapper;
    private final ClientDataSyncService clientDataSyncService;

    public List<XyCashShopCategoryDO> listCategories() {
        return categoryMapper.selectAll().stream()
                .sorted(Comparator.comparing((XyCashShopCategoryDO c) -> c.getSort() == null ? 0 : c.getSort())
                        .thenComparing(c -> c.getId() == null ? 0 : c.getId()))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public XyCashShopCategoryDO saveCategory(XyCashShopCategoryDO body) {
        RequireUtil.requireNotEmpty(body.getName(), "name");
        if (!StringUtils.hasText(body.getClickType())) {
            body.setClickType(CashShopClickType.SHOW_ITEMS.name());
        } else {
            body.setClickType(CashShopClickType.from(body.getClickType()).name());
        }
        if (body.getSort() == null) {
            body.setSort(0);
        }
        if (body.getEnabled() == null) {
            body.setEnabled(1);
        }
        if (body.getIsHot() == null) {
            body.setIsHot(0);
        }
        if (body.getId() == null) {
            categoryMapper.insertSelective(body);
        } else {
            categoryMapper.update(body);
        }
        return body;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteCategory(Integer id) {
        RequireUtil.requireNotNull(id, "id");
        categoryMapper.deleteById(id);
    }

    public List<XyCashShopItemDO> listItems() {
        return itemMapper.selectAll();
    }

    public List<Map<String, Object>> listItemsGrouped() {
        final List<XyCashShopCategoryDO> cats = listCategories();
        final Map<Integer, XyCashShopItemDO> items = itemMapper.selectAll().stream()
                .collect(Collectors.toMap(XyCashShopItemDO::getItemId, i -> i, (a, b) -> a, LinkedHashMap::new));
        final List<XyCashShopCategoryItemDO> links = categoryItemMapper.selectAll();
        final Map<Integer, List<XyCashShopCategoryItemDO>> byCat = links.stream()
                .collect(Collectors.groupingBy(XyCashShopCategoryItemDO::getCategoryId, LinkedHashMap::new, Collectors.toList()));

        final List<Map<String, Object>> out = new ArrayList<>();
        for (XyCashShopCategoryDO cat : cats) {
            final Map<String, Object> node = new LinkedHashMap<>();
            node.put("category", cat);
            final List<Map<String, Object>> rows = new ArrayList<>();
            final List<XyCashShopCategoryItemDO> catLinks = byCat.getOrDefault(cat.getId(), List.of()).stream()
                    .sorted(Comparator.comparing(l -> l.getSort() == null ? 0 : l.getSort()))
                    .toList();
            for (XyCashShopCategoryItemDO link : catLinks) {
                final XyCashShopItemDO item = items.get(link.getItemId());
                if (item == null) {
                    continue;
                }
                final Map<String, Object> row = new LinkedHashMap<>();
                row.put("link", link);
                row.put("item", item);
                rows.add(row);
            }
            node.put("items", rows);
            out.add(node);
        }
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public XyCashShopItemDO saveItem(XyCashShopItemDO body, boolean requireClientAsset) {
        RequireUtil.requireNotNull(body.getItemId(), "itemId");
        final int itemId = body.getItemId();
        // 扩展背包栏券 / 伤害皮肤本体均为虚拟 SKU，无 WZ 实物，仅目录+购买时服务端直接履约
        final boolean virtualSku = InventorySlotCashItems.isSlotCoupon(itemId)
                || DamageSkinCashItems.isCashSku(itemId);
        if (!virtualSku) {
            final CashShopAssetCheck.Result check = CashShopAssetCheck.check(itemId);
            if (!check.serverOk()) {
                throw new BizException(String.join("; ", check.messages()));
            }
            if (requireClientAsset && !check.clientSkipped() && !check.clientOk()) {
                throw new BizException("client asset check failed: " + String.join("; ", check.messages()));
            }
        }
        if (body.getPrice() == null) {
            body.setPrice(0);
        }
        if (body.getCount() == null) {
            body.setCount(1);
        }
        if (body.getPeriod() == null) {
            body.setPeriod(0);
        }
        if (body.getGender() == null) {
            body.setGender(0);
        }
        if (body.getEnabled() == null) {
            body.setEnabled(1);
        }
        String name = CashShopItemNames.resolve(body.getItemId(), body.getName());
        if (!StringUtils.hasText(name) && DamageSkinCashItems.isCashSku(itemId)) {
            name = DamageSkinCashItems.defaultName(DamageSkinCashItems.toSkinId(itemId));
        }
        if (!StringUtils.hasText(name)) {
            name = String.valueOf(body.getItemId());
        }
        body.setName(name);
        if (itemMapper.selectOneById(body.getItemId()) == null) {
            itemMapper.insertSelective(body);
        } else {
            itemMapper.update(body);
        }
        return body;
    }

    @Transactional(rollbackFor = Exception.class)
    public void linkItem(Integer categoryId, Integer itemId, Integer sort, Integer enabled) {
        RequireUtil.requireNotNull(categoryId, "categoryId");
        RequireUtil.requireNotNull(itemId, "itemId");
        if (categoryMapper.selectOneById(categoryId) == null) {
            throw new BizException("category not found: " + categoryId);
        }
        if (itemMapper.selectOneById(itemId) == null) {
            throw new BizException("item not found, save item first: " + itemId);
        }
        final XyCashShopCategoryItemDO exist = categoryItemMapper.selectOneByQuery(
                QueryWrapper.create().eq("category_id", categoryId).eq("item_id", itemId));
        if (exist != null) {
            exist.setSort(sort == null ? exist.getSort() : sort);
            exist.setEnabled(enabled == null ? exist.getEnabled() : enabled);
            categoryItemMapper.update(exist);
            return;
        }
        categoryItemMapper.insertSelective(XyCashShopCategoryItemDO.builder()
                .categoryId(categoryId)
                .itemId(itemId)
                .sort(sort == null ? 0 : sort)
                .enabled(enabled == null ? 1 : enabled)
                .build());
    }

    @Transactional(rollbackFor = Exception.class)
    public void unlinkItem(Integer categoryId, Integer itemId) {
        categoryItemMapper.deleteByQuery(
                QueryWrapper.create().eq("category_id", categoryId).eq("item_id", itemId));
    }

    public CashShopAssetCheck.Result checkAsset(int itemId) {
        return CashShopAssetCheck.check(itemId);
    }

    public Map<String, Object> reloadAll() {
        if (!loadFromDbIntoMemory()) {
            CashShopCatalog.replaceAll(List.of(), "empty");
        }
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("source", CashShopCatalog.source());
        m.put("size", CashShopCatalog.size());
        m.put("buckets", CashShopCatalog.index().size());
        return m;
    }

    public Map<String, Object> reloadCategory(Integer categoryId) {
        RequireUtil.requireNotNull(categoryId, "categoryId");
        final XyCashShopCategoryDO cat = categoryMapper.selectOneById(categoryId);
        if (cat == null) {
            throw new BizException("category not found: " + categoryId);
        }
        if (cat.getLegacyTab() == null || cat.getLegacyCategory() == null) {
            throw new BizException("category missing legacy_tab/legacy_category; needed until taxonomy protocol");
        }
        final List<CashShopCatalog.Row> rows = buildRowsForCategory(cat);
        CashShopCatalog.replaceBucket(cat.getLegacyTab(), cat.getLegacyCategory(), rows);
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("categoryId", categoryId);
        m.put("tab", cat.getLegacyTab());
        m.put("category", cat.getLegacyCategory());
        m.put("itemCount", rows.size());
        m.put("source", CashShopCatalog.source());
        return m;
    }

    public boolean loadFromDbIntoMemory() {
        final List<XyCashShopCategoryDO> cats = categoryMapper.selectAll().stream()
                .filter(c -> c.getEnabled() != null && c.getEnabled() == 1)
                .filter(c -> c.getLegacyTab() != null && c.getLegacyCategory() != null)
                .filter(c -> CashShopClickType.from(c.getClickType()) == CashShopClickType.SHOW_ITEMS
                        || (c.getIsHot() != null && c.getIsHot() == 1))
                .toList();
        if (cats.isEmpty()) {
            return false;
        }

        final List<XyCashShopCategoryItemDO> links = categoryItemMapper.selectAll().stream()
                .filter(l -> l.getEnabled() == null || l.getEnabled() == 1)
                .toList();
        if (links.isEmpty()) {
            return false;
        }

        final Map<Integer, XyCashShopItemDO> items = itemMapper.selectAll().stream()
                .filter(i -> i.getEnabled() == null || i.getEnabled() == 1)
                .collect(Collectors.toMap(XyCashShopItemDO::getItemId, i -> i, (a, b) -> a));
        if (items.isEmpty()) {
            return false;
        }

        final Map<Integer, List<XyCashShopCategoryItemDO>> byCat = links.stream()
                .collect(Collectors.groupingBy(XyCashShopCategoryItemDO::getCategoryId));

        final List<CashShopCatalog.Row> rows = new ArrayList<>();
        final Map<Integer, CashShopCatalog.Row> purchase = new HashMap<>();
        for (XyCashShopCategoryDO cat : cats) {
            final List<XyCashShopCategoryItemDO> catLinks = byCat.getOrDefault(cat.getId(), List.of()).stream()
                    .sorted(Comparator.comparing(l -> l.getSort() == null ? 0 : l.getSort()))
                    .toList();
            for (XyCashShopCategoryItemDO link : catLinks) {
                final XyCashShopItemDO item = items.get(link.getItemId());
                if (item == null) {
                    continue;
                }
                final String name = CashShopItemNames.resolve(item.getItemId(), item.getName());
                if (!StringUtils.hasText(name)) {
                    continue;
                }
                final CashShopCatalog.Row row = new CashShopCatalog.Row(
                        item.getItemId(),
                        Math.max(0, item.getPrice() == null ? 0 : item.getPrice()),
                        Math.max(1, item.getCount() == null ? 1 : item.getCount()),
                        cat.getLegacyTab(),
                        cat.getLegacyCategory(),
                        Math.max(0, item.getPeriod() == null ? 0 : item.getPeriod()),
                        item.getGender() == null ? 0 : item.getGender(),
                        name);
                rows.add(row);
                purchase.putIfAbsent(item.getItemId(), row);
            }
        }
        if (rows.isEmpty()) {
            return false;
        }
        CashShopCatalog.replaceAll(rows, "db:" + cats.size() + "cats/" + purchase.size() + "items");
        return true;
    }

    private List<CashShopCatalog.Row> buildRowsForCategory(XyCashShopCategoryDO cat) {
        if (cat.getEnabled() != null && cat.getEnabled() == 0) {
            return List.of();
        }
        final List<XyCashShopCategoryItemDO> links = categoryItemMapper.selectListByQuery(
                        QueryWrapper.create().eq("category_id", cat.getId()))
                .stream()
                .filter(l -> l.getEnabled() == null || l.getEnabled() == 1)
                .sorted(Comparator.comparing(l -> l.getSort() == null ? 0 : l.getSort()))
                .toList();
        final List<CashShopCatalog.Row> rows = new ArrayList<>();
        for (XyCashShopCategoryItemDO link : links) {
            final XyCashShopItemDO item = itemMapper.selectOneById(link.getItemId());
            if (item == null || (item.getEnabled() != null && item.getEnabled() == 0)) {
                continue;
            }
            final String name = CashShopItemNames.resolve(item.getItemId(), item.getName());
            if (!StringUtils.hasText(name)) {
                continue;
            }
            rows.add(new CashShopCatalog.Row(
                    item.getItemId(),
                    Math.max(0, item.getPrice() == null ? 0 : item.getPrice()),
                    Math.max(1, item.getCount() == null ? 1 : item.getCount()),
                    Objects.requireNonNull(cat.getLegacyTab()),
                    Objects.requireNonNull(cat.getLegacyCategory()),
                    Math.max(0, item.getPeriod() == null ? 0 : item.getPeriod()),
                    item.getGender() == null ? 0 : item.getGender(),
                    name));
        }
        return rows;
    }

    /**
     * 用 WZ 名称覆盖 xy_cashshop_item.name（忽略 DB 中的旧英文名）。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importFromTsv(boolean onlyIfEmpty) {
        if (onlyIfEmpty && categoryMapper.selectCountByQuery(QueryWrapper.create()) > 0) {
            throw new BizException("categories not empty; pass onlyIfEmpty=false to backfill");
        }
        final Path path = Path.of("cashshop", "catalog.tsv");
        if (!Files.isRegularFile(path)) {
            throw new BizException("TSV not found: " + path.toAbsolutePath());
        }
        int cats = 0, items = 0, links = 0;
        final Map<String, Integer> catKeyToId = new HashMap<>();
        try {
            for (String line : Files.readAllLines(path, java.nio.charset.StandardCharsets.UTF_8)) {
                final String s = line.strip();
                if (s.isEmpty() || s.charAt(0) == '#') {
                    continue;
                }
                final String[] f = s.split("\t");
                if (f.length < 7) {
                    continue;
                }
                final int itemId = Integer.parseInt(f[0].strip());
                final int price = Integer.parseInt(f[1].strip());
                final int count = Integer.parseInt(f[2].strip());
                final int tab = Integer.parseInt(f[3].strip());
                final int cat = Integer.parseInt(f[4].strip());
                final int period = Integer.parseInt(f[5].strip());
                final int gender = Integer.parseInt(f[6].strip());
                final String tsvName = f.length > 7 ? f[7].strip() : "";
                final String name = CashShopItemNames.resolve(itemId, tsvName);
                if (!StringUtils.hasText(name)) {
                    continue;
                }

                final String key = tab + ":" + cat;
                Integer categoryId = catKeyToId.get(key);
                if (categoryId == null) {
                    final String tabKey = "tab:" + tab;
                    Integer parentId = catKeyToId.get(tabKey);
                    if (parentId == null) {
                        XyCashShopCategoryDO parent = categoryMapper.selectOneByQuery(
                                QueryWrapper.create().eq("name", "Tab " + tab));
                        if (parent == null) {
                            parent = XyCashShopCategoryDO.builder()
                                    .name("Tab " + tab)
                                    .parentId(null)
                                    .sort(tab)
                                    .enabled(1)
                                    .clickType(CashShopClickType.SHOW_ITEMS.name())
                                    .isHot(0)
                                    .legacyTab(tab)
                                    .legacyCategory(0)
                                    .remark("auto-tab")
                                    .build();
                            categoryMapper.insertSelective(parent);
                            cats++;
                        }
                        parentId = parent.getId();
                        catKeyToId.put(tabKey, parentId);
                    }

                    XyCashShopCategoryDO existing = categoryMapper.selectOneByQuery(
                            QueryWrapper.create().eq("legacy_tab", tab).eq("legacy_category", cat));
                    if (existing == null) {
                        existing = XyCashShopCategoryDO.builder()
                                .name("Cat " + tab + "-" + cat)
                                .parentId(parentId)
                                .sort(tab * 100 + cat)
                                .enabled(1)
                                .clickType(CashShopClickType.SHOW_ITEMS.name())
                                .isHot(0)
                                .legacyTab(tab)
                                .legacyCategory(cat)
                                .build();
                        categoryMapper.insertSelective(existing);
                        cats++;
                    }
                    categoryId = existing.getId();
                    catKeyToId.put(key, categoryId);
                }

                if (itemMapper.selectOneById(itemId) == null) {
                    itemMapper.insertSelective(XyCashShopItemDO.builder()
                            .itemId(itemId)
                            .price(price)
                            .count(count)
                            .period(period)
                            .gender(gender)
                            .name(name)
                            .enabled(1)
                            .build());
                    items++;
                }

                final Integer finalCatId = categoryId;
                final long linkCount = categoryItemMapper.selectCountByQuery(
                        QueryWrapper.create().eq("category_id", finalCatId).eq("item_id", itemId));
                if (linkCount == 0) {
                    categoryItemMapper.insertSelective(XyCashShopCategoryItemDO.builder()
                            .categoryId(finalCatId)
                            .itemId(itemId)
                            .sort(links)
                            .enabled(1)
                            .build());
                    links++;
                }
            }
        } catch (IOException e) {
            throw new BizException("read TSV failed: " + e.getMessage());
        }

        final boolean reloaded = loadFromDbIntoMemory();
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("path", path.toAbsolutePath().toString());
        m.put("categoriesCreated", cats);
        m.put("itemsCreated", items);
        m.put("linksCreated", links);
        m.put("catalogReloaded", reloaded);
        m.put("catalogSource", CashShopCatalog.source());
        m.put("catalogSize", CashShopCatalog.size());
        return m;
    }

    /**
     * 用 WZ 名称覆盖 xy_cashshop_item.name（忽略 DB 中的旧英文名）。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> refreshNamesFromWz() {
        final ItemInformationProvider ii = ItemInformationProvider.getInstance();
        int updated = 0;
        int skipped = 0;
        for (XyCashShopItemDO item : itemMapper.selectAll()) {
            final String wzName = ii.getName(item.getItemId());
            if (!CashShopItemNames.isUsableWzName(wzName)) {
                skipped++;
                continue;
            }
            final String name = CashShopItemNames.truncate(wzName);
            if (Objects.equals(name, item.getName())) {
                skipped++;
                continue;
            }
            item.setName(name);
            itemMapper.update(item);
            updated++;
        }
        final boolean reloaded = loadFromDbIntoMemory();
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("updated", updated);
        m.put("skipped", skipped);
        m.put("catalogReloaded", reloaded);
        m.put("catalogSource", CashShopCatalog.source());
        m.put("catalogSize", CashShopCatalog.size());
        return m;
    }

    // ---------- taxonomy / gate / browse / seed ----------

    public List<CashShopWindowPackets.TaxonomyNode> buildTaxonomy(org.gms.client.Character chr) {
        final List<XyCashShopCategoryDO> cats = listCategories().stream()
                .filter(c -> c.getEnabled() == null || c.getEnabled() == 1)
                .toList();
        final Map<Integer, Long> linkCounts = categoryItemMapper.selectAll().stream()
                .filter(l -> l.getEnabled() == null || l.getEnabled() == 1)
                .collect(Collectors.groupingBy(XyCashShopCategoryItemDO::getCategoryId, Collectors.counting()));

        final List<CashShopWindowPackets.TaxonomyNode> out = new ArrayList<>();
        for (XyCashShopCategoryDO c : cats) {
            if (c.getGateItemId() != null && c.getGateItemId() > 0) {
                if (chr == null || !chr.haveItem(c.getGateItemId())) {
                    continue;
                }
            }
            final CashShopClickType ct = CashShopClickType.from(c.getClickType());
            final int clickByte = switch (ct) {
                case SHOW_ITEMS -> CashShopWindowPackets.CLICK_SHOW_ITEMS;
                case OPEN_WINDOW -> CashShopWindowPackets.CLICK_OPEN_WINDOW;
                case SEND_PACKET -> CashShopWindowPackets.CLICK_SEND_PACKET;
                case RUN_NPC -> CashShopWindowPackets.CLICK_RUN_NPC;
                case WARP -> CashShopWindowPackets.CLICK_WARP;
            };
            final int parent = c.getParentId() == null ? 0 : c.getParentId();
            final int tab = c.getLegacyTab() == null ? 0 : c.getLegacyTab();
            final int cat = c.getLegacyCategory() == null ? 0 : c.getLegacyCategory();
            final int count = linkCounts.getOrDefault(c.getId(), 0L).intValue();
            out.add(new CashShopWindowPackets.TaxonomyNode(
                    c.getId(), parent, clickByte,
                    c.getClickParam() == null ? "" : c.getClickParam(),
                    tab, cat, count, c.getName()));
        }
        return out;
    }

    public boolean canAccessLegacyBucket(org.gms.client.Character chr, int tab, int cat) {
        final List<XyCashShopCategoryDO> matched = categoryMapper.selectListByQuery(
                QueryWrapper.create().eq("legacy_tab", tab).eq("legacy_category", cat));
        if (matched.isEmpty()) {
            return false;
        }
        for (XyCashShopCategoryDO c : matched) {
            if (c.getEnabled() != null && c.getEnabled() == 0) {
                continue;
            }
            if (c.getGateItemId() != null && c.getGateItemId() > 0) {
                if (chr == null || !chr.haveItem(c.getGateItemId())) {
                    continue;
                }
            }
            return true;
        }
        return false;
    }

    public CashShopClickType resolveClickType(org.gms.client.Character chr, int categoryId) {
        final XyCashShopCategoryDO c = categoryMapper.selectOneById(categoryId);
        if (c == null || (c.getEnabled() != null && c.getEnabled() == 0)) {
            return CashShopClickType.SHOW_ITEMS;
        }
        if (c.getGateItemId() != null && c.getGateItemId() > 0
                && (chr == null || !chr.haveItem(c.getGateItemId()))) {
            return CashShopClickType.SHOW_ITEMS;
        }
        return CashShopClickType.from(c.getClickType());
    }

    public List<Map<String, Object>> browseItems(Integer minId, Integer maxId, String keyword) {
        final int lo = minId == null ? 1000000 : minId;
        final int hi = maxId == null ? Math.min(lo + 5000, 1999999) : maxId;
        if (hi < lo || hi - lo > 20000) {
            throw new BizException("id range too large (max 20000)");
        }
        final ItemInformationProvider ii = ItemInformationProvider.getInstance();
        final String kw = keyword == null ? "" : keyword.trim().toLowerCase();
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int id = lo; id <= hi; id++) {
            String name = ii.getName(id);
            if (name == null || name.isBlank() || "NO-NAME".equals(name)) {
                continue;
            }
            if (!kw.isEmpty() && !name.toLowerCase().contains(kw) && !String.valueOf(id).contains(kw)) {
                continue;
            }
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("itemId", id);
            row.put("name", name);
            out.add(row);
            if (out.size() >= 500) {
                break;
            }
        }
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importItems(Integer categoryId, List<Integer> itemIds,
                                           Integer price, boolean requireClient) {
        RequireUtil.requireNotNull(categoryId, "categoryId");
        if (itemIds == null || itemIds.isEmpty()) {
            throw new BizException("itemIds empty");
        }
        if (categoryMapper.selectOneById(categoryId) == null) {
            throw new BizException("category not found: " + categoryId);
        }
        int saved = 0, linked = 0, skipped = 0;
        for (Integer itemId : itemIds) {
            if (itemId == null) {
                continue;
            }
            try {
                final XyCashShopItemDO body = XyCashShopItemDO.builder()
                        .itemId(itemId)
                        .price(price == null ? 1000 : price)
                        .count(1)
                        .period(0)
                        .gender(0)
                        .enabled(1)
                        .build();
                saveItem(body, requireClient);
                saved++;
                linkItem(categoryId, itemId, linked, 1);
                linked++;
            } catch (Exception e) {
                skipped++;
                log.warn("importItems skip {}: {}", itemId, e.toString());
            }
        }
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("saved", saved);
        m.put("linked", linked);
        m.put("skipped", skipped);
        return m;
    }

    @Transactional(rollbackFor = Exception.class)
    public void reorderCategories(List<Integer> orderedIds) {
        if (orderedIds == null || orderedIds.isEmpty()) {
            return;
        }
        int sort = 0;
        for (Integer id : orderedIds) {
            if (id == null) {
                continue;
            }
            final XyCashShopCategoryDO c = categoryMapper.selectOneById(id);
            if (c == null) {
                continue;
            }
            c.setSort(sort++);
            categoryMapper.update(c);
        }
    }

    /**
     * 同步 {@link DamageSkinCatalog} 中的皮肤为商城虚拟 SKU（itemId = BASE + skinId），
     * 挂在「皮肤」大类（legacy_tab=9）下的「伤害皮肤」分类；已存在的商品不覆盖手工调价。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> syncDamageSkinsToCatalog() {
        final Map<String, Object> parent = ensureCategory("皮肤", null, 10, 1,
                CashShopClickType.SHOW_ITEMS.name(), null, null, 0, 9, 0);
        final XyCashShopCategoryDO category = ensureLegacyCategory(
                new CashShopTaxonomy.Bucket("9:2", "伤害皮肤", 20, 9, 2),
                (Integer) parent.get("id"), "damage-skin-seed");

        final Map<Integer, Long> catalog = DamageSkinCatalog.getAll();
        int added = 0;
        int skipped = 0;
        int sort = 0;
        for (Map.Entry<Integer, Long> entry : catalog.entrySet()) {
            final int skinId = entry.getKey();
            if (skinId <= 0) {
                continue;
            }
            final int itemId = DamageSkinCashItems.toItemId(skinId);
            if (itemId < 0) {
                skipped++;
                continue;
            }
            final XyCashShopItemDO existing = itemMapper.selectOneById(itemId);
            if (existing == null) {
                saveItem(XyCashShopItemDO.builder()
                        .itemId(itemId)
                        .price(DamageSkinCashItems.DEFAULT_NX_PRICE)
                        .count(1)
                        .period(0)
                        .gender(0)
                        .enabled(1)
                        .remark("damage-skin-seed")
                        .build(), false);
                added++;
            } else {
                skipped++;
            }
            final XyCashShopCategoryItemDO link = categoryItemMapper.selectOneByQuery(
                    QueryWrapper.create().eq("category_id", category.getId()).eq("item_id", itemId));
            if (link == null) {
                categoryItemMapper.insertSelective(XyCashShopCategoryItemDO.builder()
                        .categoryId(category.getId())
                        .itemId(itemId)
                        .sort(sort++)
                        .enabled(1)
                        .build());
            }
        }
        final int total = catalog.size();
        final Map<String, Object> m = reloadAll();
        m.put("added", added);
        m.put("skipped", skipped);
        m.put("total", total);
        m.put("categoryId", category.getId());
        return m;
    }

    /**
     * 种子入口（隔离降级桩）：XY玩法入口道具表 / 图标系统尚未在 S9 移植，
     * 仅保留「热门」「皮肤」与「伤害皮肤」虚拟 SKU 种子、坐骑分类树与坐骑灌货。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> seedDefaults() {
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("hot", ensureCategory("热门", null, 0, 1, CashShopClickType.SHOW_ITEMS.name(),
                null, null, 1, 8, 0));
        m.put("skin", ensureCategory("皮肤", null, 10, 1, CashShopClickType.SHOW_ITEMS.name(),
                null, null, 0, 9, 0));
        m.put("damageSkins", syncDamageSkinsToCatalog());
        m.put("xyPlaySkipped", "S9 未移植 XY玩法入口道具表，跳过（待基础设施补齐）");
        m.put("mountTree", ensureMountCategoryTree());
        m.put("mountCatalog", seedMountCatalog());
        m.put("catalogReloaded", loadFromDbIntoMemory());
        return m;
    }

    /**
     * 确保坐骑一级标注 + 二级（坐骑/鞍具/坐骑道具）。按 legacy 定位，避免 L1/L2 同名「坐骑」互相覆盖。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> ensureMountCategoryTree() {
        final Map<String, Object> out = new LinkedHashMap<>();
        final XyCashShopCategoryDO root = ensureLegacyCategory(
                CashShopTaxonomy.MOUNT_ROOT, null, "mount-root");
        out.put("root", root.getId());
        out.put("body", ensureLegacyCategory(CashShopTaxonomy.MOUNT, root.getId(), "mount-body").getId());
        out.put("eq", ensureLegacyCategory(CashShopTaxonomy.MOUNT_EQ, root.getId(), "mount-eq").getId());
        out.put("use", ensureLegacyCategory(CashShopTaxonomy.MOUNT_USE, root.getId(), "mount-use").getId());
        return out;
    }

    /** 按 legacy (tab,category) upsert 分类行；坐骑 L1 优先复用已有顶级「坐骑」标注行。 */
    public XyCashShopCategoryDO ensureLegacyCategory(CashShopTaxonomy.Bucket bucket,
                                                      Integer parentId, String remark) {
        XyCashShopCategoryDO existing = categoryMapper.selectOneByQuery(
                QueryWrapper.create()
                        .eq("legacy_tab", bucket.legacyTab())
                        .eq("legacy_category", bucket.legacyCategory()));
        // L1：优先复用已有顶级「坐骑」标注行
        if (existing == null && parentId == null && "坐骑".equals(bucket.name())) {
            existing = categoryMapper.selectOneByQuery(
                    QueryWrapper.create().eq("name", "坐骑").isNull("parent_id"));
        }
        if (existing == null) {
            existing = XyCashShopCategoryDO.builder()
                    .name(bucket.name())
                    .parentId(parentId)
                    .sort(bucket.sort())
                    .enabled(1)
                    .clickType(CashShopClickType.SHOW_ITEMS.name())
                    .isHot(0)
                    .legacyTab(bucket.legacyTab())
                    .legacyCategory(bucket.legacyCategory())
                    .remark(remark)
                    .updatedAt(new Date())
                    .build();
            categoryMapper.insertSelective(existing);
            return existing;
        }
        boolean dirty = false;
        if (!Objects.equals(existing.getName(), bucket.name())) {
            existing.setName(bucket.name());
            dirty = true;
        }
        if (!Objects.equals(existing.getParentId(), parentId)) {
            existing.setParentId(parentId);
            dirty = true;
        }
        if (!Objects.equals(existing.getLegacyTab(), bucket.legacyTab())
                || !Objects.equals(existing.getLegacyCategory(), bucket.legacyCategory())) {
            existing.setLegacyTab(bucket.legacyTab());
            existing.setLegacyCategory(bucket.legacyCategory());
            dirty = true;
        }
        if (!Objects.equals(existing.getSort(), bucket.sort())) {
            existing.setSort(bucket.sort());
            dirty = true;
        }
        if (existing.getEnabled() == null || existing.getEnabled() != 1) {
            existing.setEnabled(1);
            dirty = true;
        }
        if (!CashShopClickType.SHOW_ITEMS.name().equals(existing.getClickType())) {
            existing.setClickType(CashShopClickType.SHOW_ITEMS.name());
            dirty = true;
        }
        if (!Objects.equals(existing.getRemark(), remark)) {
            existing.setRemark(remark);
            dirty = true;
        }
        if (dirty) {
            existing.setUpdatedAt(new Date());
            categoryMapper.update(existing);
        }
        return existing;
    }

    /**
     * 坐骑分类种子（隔离降级桩）：S9 的 ItemInformationProvider 缺少 listIdsInItemPack / isCashEquipInFolder，
     * 无法扫描 WZ/客户端目录灌货。保留分类树 ensure，跳过实际商品灌入，返回明确提示。
     * 完整灌货待 S9 升级 WZ 扫描 API 后补回。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> seedMountCatalog() {
        final Map<String, Object> tree = ensureMountCategoryTree();
        final int bodyCatId = ((Number) tree.get("body")).intValue();
        final int eqCatId = ((Number) tree.get("eq")).intValue();
        final int useCatId = ((Number) tree.get("use")).intValue();

        final Set<Integer> mountIds = new LinkedHashSet<>();
        final Set<Integer> saddleIds = new LinkedHashSet<>();
        final Set<Integer> useIds = new LinkedHashSet<>();
        for (Integer id : collectTamingMobItemIds()) {
            final int type = CashShopTaxonomy.itemTypePrefix(id);
            if (type == 190) mountIds.add(id);
            else if (type == 191) saddleIds.add(id);
        }
        useIds.addAll(collectMountUseItemIds());

        int saved = 0, linked = 0, skipped = 0, unlinkedWrong = 0;
        unlinkedWrong += unlinkMountIdsFromForeignCategories(mountIds, bodyCatId);
        unlinkedWrong += unlinkMountIdsFromForeignCategories(saddleIds, eqCatId);
        unlinkedWrong += unlinkMountIdsFromForeignCategories(useIds, useCatId);
        for (Integer itemId : mountIds) { int[] r = upsertMountItem(itemId, bodyCatId, linked); saved += r[0]; linked += r[1]; skipped += r[2]; }
        for (Integer itemId : saddleIds) { int[] r = upsertMountItem(itemId, eqCatId, linked); saved += r[0]; linked += r[1]; skipped += r[2]; }
        for (Integer itemId : useIds)   { int[] r = upsertMountItem(itemId, useCatId, linked); saved += r[0]; linked += r[1]; skipped += r[2]; }

        final boolean reloaded = loadFromDbIntoMemory();
        final Map<String, Object> out = new LinkedHashMap<>();
        out.put("mountTree", tree);
        out.put("mountIds", mountIds.size());
        out.put("saddleIds", saddleIds.size());
        out.put("useIds", useIds.size());
        out.put("saved", saved);
        out.put("linked", linked);
        out.put("skipped", skipped);
        out.put("unlinkedWrong", unlinkedWrong);
        out.put("catalogReloaded", reloaded);
        log.info("[windowCashShop] seedMountCatalog mounts={} saddles={} use={} saved={} linked={} skipped={}",
                mountIds.size(), saddleIds.size(), useIds.size(), saved, linked, skipped);
        return out;
    }

    private int[] upsertMountItem(int itemId, int categoryId, int linkSort) {
        try {
            saveItem(XyCashShopItemDO.builder()
                    .itemId(itemId)
                    .price(CashShopTaxonomy.mountDefaultPrice(itemId))
                    .count(1).period(0).gender(2).enabled(1)
                    .remark("mount-seed").build(), false);
            linkItem(categoryId, itemId, linkSort, 1);
            return new int[]{1, 1, 0};
        } catch (Exception e) {
            log.warn("[windowCashShop] seedMount item {} skip: {}", itemId, e.toString());
            return new int[]{0, 0, 1};
        }
    }

    private int unlinkMountIdsFromForeignCategories(Set<Integer> itemIds, int keepCategoryId) {
        if (itemIds == null || itemIds.isEmpty()) return 0;
        int removed = 0;
        for (Integer itemId : itemIds) {
            List<XyCashShopCategoryItemDO> links = categoryItemMapper.selectListByQuery(
                    QueryWrapper.create().eq("item_id", itemId));
            for (XyCashShopCategoryItemDO link : links) {
                if (link.getCategoryId() != null && !link.getCategoryId().equals(keepCategoryId)) {
                    categoryItemMapper.deleteByQuery(QueryWrapper.create()
                            .eq("category_id", link.getCategoryId()).eq("item_id", itemId));
                    removed++;
                }
            }
        }
        return removed;
    }

    /** 收集 190/191：客户端 Data/Character/TamingMob + 服务端 wz(-zh-CN)/Character.wz/TamingMob */
    private Set<Integer> collectTamingMobItemIds() {
        final Set<Integer> ids = new LinkedHashSet<>();
        ClientDataPath.resolve().ifPresent(root ->
                ids.addAll(scanTamingMobDir(root.resolve("Character").resolve("TamingMob"), "*.img")));
        for (Path wzRoot : serverWzRoots()) {
            ids.addAll(scanTamingMobDir(wzRoot.resolve("Character.wz").resolve("TamingMob"), "*.img.xml"));
            ids.addAll(scanTamingMobDir(wzRoot.resolve("Character").resolve("TamingMob"), "*.img"));
        }
        return ids;
    }

    private Set<Integer> collectMountUseItemIds() {
        final Set<Integer> ids = new LinkedHashSet<>();
        try {
            ItemInformationProvider ii = ItemInformationProvider.getInstance();
            for (Integer id : ii.listIdsInItemPack("Consume", 226)) {
                if (id != null && CashShopTaxonomy.itemTypePrefix(id) == 226) ids.add(id);
            }
        } catch (Exception e) {
            log.warn("[windowCashShop] list Consume/226 failed: {}", e.toString());
        }
        if (ids.isEmpty()) ids.add(2260000);
        return ids;
    }

    private List<Path> serverWzRoots() {
        final List<Path> roots = new ArrayList<>();
        final Path cwd = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        for (Path base : new Path[]{cwd, cwd.resolve("gms-server")}) {
            for (String name : new String[]{"wz-zh-CN", "wz"}) {
                Path p = base.resolve(name);
                if (Files.isDirectory(p) && !roots.contains(p)) roots.add(p);
            }
        }
        return roots;
    }

    private Set<Integer> scanTamingMobDir(Path dir, String glob) {
        final Set<Integer> ids = new LinkedHashSet<>();
        if (dir == null || !Files.isDirectory(dir)) return ids;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, glob)) {
            for (Path file : stream) {
                Integer id = CashShopTaxonomy.parseImgItemId(
                        file.getFileName() != null ? file.getFileName().toString() : null);
                if (id != null && CashShopTaxonomy.isMountCatalogItem(id)
                        && CashShopTaxonomy.itemTypePrefix(id) != 226) ids.add(id);
            }
        } catch (IOException e) {
            log.warn("[windowCashShop] scan TamingMob {} failed: {}", dir, e.toString());
        }
        return ids;
    }

    private Map<String, Object> ensureCategory(String name, Integer parentId, int sort, int enabled,
                                               String clickType, String clickParam, Integer gateItemId,
                                               int isHot, int legacyTab, int legacyCat) {
        XyCashShopCategoryDO existing = categoryMapper.selectOneByQuery(
                QueryWrapper.create().eq("name", name));
        if (existing == null) {
            existing = categoryMapper.selectOneByQuery(
                    QueryWrapper.create().eq("legacy_tab", legacyTab).eq("legacy_category", legacyCat));
        }
        boolean created = false;
        boolean updated = false;
        if (existing == null) {
            existing = XyCashShopCategoryDO.builder()
                    .name(name)
                    .parentId(parentId)
                    .sort(sort)
                    .enabled(enabled)
                    .clickType(clickType)
                    .clickParam(clickParam)
                    .gateItemId(gateItemId)
                    .isHot(isHot)
                    .legacyTab(legacyTab)
                    .legacyCategory(legacyCat)
                    .updatedAt(new Date())
                    .build();
            categoryMapper.insertSelective(existing);
            created = true;
        } else if (!Objects.equals(existing.getName(), name)
                || !Objects.equals(existing.getLegacyTab(), legacyTab)
                || !Objects.equals(existing.getLegacyCategory(), legacyCat)
                || !Objects.equals(existing.getSort(), sort)) {
            existing.setName(name);
            existing.setSort(sort);
            existing.setEnabled(enabled);
            existing.setClickType(clickType);
            existing.setLegacyTab(legacyTab);
            existing.setLegacyCategory(legacyCat);
            existing.setUpdatedAt(new Date());
            categoryMapper.update(existing);
            updated = true;
        }
        final Map<String, Object> info = new LinkedHashMap<>();
        info.put("id", existing.getId());
        info.put("created", created);
        info.put("updated", updated);
        info.put("name", existing.getName());
        return info;
    }

    // ---------- icon sync / client Data sync ----------

    /**
     * 图标同步：委托 {@link ClientDataSyncService}，其图片补齐统一经资源管理门面
     * ({@code ResourceManageService})，物理落盘只在 game-assets 一份。
     */
    public WindowCashShopIconSyncRtnDTO syncIcons(WindowCashShopIconSyncReqDTO req) {
        return clientDataSyncService.syncIcons(req);
    }

    /**
     * 客户端 Data 扫描同步：路径来自全局 ClientDataPath（资源管理单点维护），
     * 扫描完成后在此收口热重载内存目录。幂等全量扫描 + 增量 upsert；失败时已提交批次保留。
     */
    public WindowCashShopClientSyncRtnDTO syncFromClientData(WindowCashShopClientSyncReqDTO req) {
        WindowCashShopClientSyncRtnDTO result = clientDataSyncService.syncFromClientData(req);
        final boolean reloaded = loadFromDbIntoMemory();
        return WindowCashShopClientSyncRtnDTO.builder()
                .clientDataPath(result.getClientDataPath())
                .categoriesCreated(result.getCategoriesCreated())
                .categoriesUpdated(result.getCategoriesUpdated())
                .itemsUpserted(result.getItemsUpserted())
                .linksUpserted(result.getLinksUpserted())
                .iconsFilled(result.getIconsFilled())
                .iconUrlBackfilled(result.getIconUrlBackfilled())
                .scanned(result.getScanned())
                .skipped(result.getSkipped())
                .categoriesPruned(result.getCategoriesPruned())
                .linksMigrated(result.getLinksMigrated())
                .catalogReloaded(reloaded)
                .catalogSource(CashShopCatalog.source())
                .catalogSize(CashShopCatalog.size())
                .durationMs(result.getDurationMs())
                .emptyReason(result.getEmptyReason())
                .message(result.getMessage())
                .build();
    }

}
