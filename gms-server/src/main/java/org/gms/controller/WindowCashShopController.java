package org.gms.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.gms.constants.api.ApiConstant;
import org.gms.dao.entity.XyCashShopCategoryDO;
import org.gms.dao.entity.XyCashShopItemDO;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.gms.model.dto.WindowCashShopClientSyncReqDTO;
import org.gms.model.dto.WindowCashShopIconSyncReqDTO;
import org.gms.model.dto.WindowCashShopClientSyncRtnDTO;
import org.gms.model.dto.WindowCashShopIconSyncRtnDTO;
import org.gms.server.cashshop.CashShopAssetCheck;
import org.gms.server.cashshop.CashShopClickType;
import org.gms.service.WindowCashShopService;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 窗口现金商城管理（与经典 Commodity 商城 {@link CashShopController} 分离）。
 * <p>
 * 图标同步与客户端 Data 扫描已收敛到统一资源管理：路径由 ClientDataPath/ClientPathService
 * 单点维护，图片由 AssetService/SharedIconFiles 单份存储，具体实现见 ClientDataSyncService。
 */
@RestController
@AllArgsConstructor
@RequestMapping("/windowCashShop")
public class WindowCashShopController {
    private final WindowCashShopService windowCashShopService;

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "分类点击类型（仅已实现，未接线类型不返回）")
    @GetMapping("/" + ApiConstant.LATEST + "/clickTypes")
    public ResultBody<List<String>> clickTypes() {
        return ResultBody.success(Arrays.stream(CashShopClickType.values())
                .filter(CashShopClickType::implemented)
                .map(Enum::name)
                .toList());
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "分类列表")
    @GetMapping("/" + ApiConstant.LATEST + "/categories")
    public ResultBody<List<XyCashShopCategoryDO>> categories() {
        return ResultBody.success(windowCashShopService.listCategories());
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "保存分类")
    @PostMapping("/" + ApiConstant.LATEST + "/category/save")
    public ResultBody<XyCashShopCategoryDO> saveCategory(@RequestBody SubmitBody<XyCashShopCategoryDO> request) {
        return ResultBody.success(windowCashShopService.saveCategory(request.getData()));
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "删除分类")
    @PostMapping("/" + ApiConstant.LATEST + "/category/delete")
    public ResultBody<Object> deleteCategory(@RequestBody SubmitBody<Integer> request) {
        windowCashShopService.deleteCategory(request.getData());
        return ResultBody.success();
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "商品列表（扁平）")
    @GetMapping("/" + ApiConstant.LATEST + "/items")
    public ResultBody<List<XyCashShopItemDO>> items() {
        return ResultBody.success(windowCashShopService.listItems());
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "商品列表（按分类归组，管理端展示用）")
    @GetMapping("/" + ApiConstant.LATEST + "/itemsGrouped")
    public ResultBody<List<Map<String, Object>>> itemsGrouped() {
        return ResultBody.success(windowCashShopService.listItemsGrouped());
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "保存商品（默认校验服务端存在；requireClient=true 时还校验已配置的客户端 Data）")
    @PostMapping("/" + ApiConstant.LATEST + "/item/save")
    public ResultBody<XyCashShopItemDO> saveItem(
            @RequestBody SubmitBody<XyCashShopItemDO> request,
            @RequestParam(value = "requireClient", defaultValue = "false") boolean requireClient) {
        return ResultBody.success(windowCashShopService.saveItem(request.getData(), requireClient));
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "校验物品在服务端/客户端资源是否存在")
    @GetMapping("/" + ApiConstant.LATEST + "/item/checkAsset/{itemId}")
    public ResultBody<CashShopAssetCheck.Result> checkAsset(@PathVariable("itemId") int itemId) {
        return ResultBody.success(windowCashShopService.checkAsset(itemId));
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "将商品挂到分类（热卖可重复挂）")
    @PostMapping("/" + ApiConstant.LATEST + "/link")
    public ResultBody<Object> link(@RequestBody SubmitBody<Map<String, Integer>> request) {
        final Map<String, Integer> d = request.getData();
        windowCashShopService.linkItem(d.get("categoryId"), d.get("itemId"), d.get("sort"), d.get("enabled"));
        return ResultBody.success();
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "从分类移除商品关联")
    @PostMapping("/" + ApiConstant.LATEST + "/unlink")
    public ResultBody<Object> unlink(@RequestBody SubmitBody<Map<String, Integer>> request) {
        final Map<String, Integer> d = request.getData();
        windowCashShopService.unlinkItem(d.get("categoryId"), d.get("itemId"));
        return ResultBody.success();
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "全量热重载（从 DB 加载到内存）")
    @PostMapping("/" + ApiConstant.LATEST + "/reload")
    public ResultBody<Map<String, Object>> reload() {
        return ResultBody.success(windowCashShopService.reloadAll());
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "按分类热重载（仅替换对应 legacy 桶）")
    @PostMapping("/" + ApiConstant.LATEST + "/reloadCategory")
    public ResultBody<Map<String, Object>> reloadCategory(@RequestBody SubmitBody<Integer> request) {
        return ResultBody.success(windowCashShopService.reloadCategory(request.getData()));
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "从 catalog.tsv 导入 DB（引导用；运行时目录仍以 DB 为准）")
    @PostMapping("/" + ApiConstant.LATEST + "/importTsv")
    public ResultBody<Map<String, Object>> importTsv(
            @RequestParam(value = "onlyIfEmpty", defaultValue = "true") boolean onlyIfEmpty) {
        return ResultBody.success(windowCashShopService.importFromTsv(onlyIfEmpty));
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "按 ID 范围浏览服务端存在的物品（WZ/ItemInfo）")
    @PostMapping("/" + ApiConstant.LATEST + "/browseItems")
    public ResultBody<List<Map<String, Object>>> browseItems(@RequestBody SubmitBody<Map<String, Object>> request) {
        final Map<String, Object> d = request.getData() == null ? Map.of() : request.getData();
        final Integer minId = d.get("minId") == null ? null : ((Number) d.get("minId")).intValue();
        final Integer maxId = d.get("maxId") == null ? null : ((Number) d.get("maxId")).intValue();
        final String keyword = d.get("keyword") == null ? null : String.valueOf(d.get("keyword"));
        return ResultBody.success(windowCashShopService.browseItems(minId, maxId, keyword));
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "批量导入物品到分类")
    @PostMapping("/" + ApiConstant.LATEST + "/importItems")
    @SuppressWarnings("unchecked")
    public ResultBody<Map<String, Object>> importItems(@RequestBody SubmitBody<Map<String, Object>> request) {
        final Map<String, Object> d = request.getData();
        final int categoryId = ((Number) d.get("categoryId")).intValue();
        final List<Number> raw = (List<Number>) d.get("itemIds");
        final List<Integer> itemIds = raw == null ? List.of()
                : raw.stream().map(Number::intValue).toList();
        final Integer price = d.get("price") == null ? null : ((Number) d.get("price")).intValue();
        final boolean requireClient = Boolean.TRUE.equals(d.get("requireClient"));
        return ResultBody.success(windowCashShopService.importItems(categoryId, itemIds, price, requireClient));
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "按序重排分类 sort")
    @PostMapping("/" + ApiConstant.LATEST + "/reorderCategories")
    public ResultBody<Object> reorderCategories(@RequestBody SubmitBody<List<Integer>> request) {
        windowCashShopService.reorderCategories(request.getData());
        return ResultBody.success();
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "从 WZ 刷新全部商品中文名（覆盖 DB 中的旧名称）")
    @PostMapping("/" + ApiConstant.LATEST + "/refreshNamesFromWz")
    public ResultBody<Map<String, Object>> refreshNamesFromWz() {
        return ResultBody.success(windowCashShopService.refreshNamesFromWz());
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "同步伤害皮肤目录（xy_damageskin_catalog → 伤害皮肤虚拟 SKU）")
    @PostMapping("/" + ApiConstant.LATEST + "/syncDamageSkins")
    public ResultBody<Map<String, Object>> syncDamageSkins() {
        return ResultBody.success(windowCashShopService.syncDamageSkinsToCatalog());
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "种子：热卖榜 / 皮肤(阿尔泰与伤害皮肤) / XY玩法入口道具 / 坐骑二级灌货")
    @PostMapping("/" + ApiConstant.LATEST + "/seedDefaults")
    public ResultBody<Map<String, Object>> seedDefaults() {
        return ResultBody.success(windowCashShopService.seedDefaults());
    }

    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "坐骑分类树 ensure + 全量灌货（190/191/226 → 11:1/2/3）")
    @PostMapping("/" + ApiConstant.LATEST + "/seedMountCatalog")
    public ResultBody<Map<String, Object>> seedMountCatalog() {
        return ResultBody.success(windowCashShopService.seedMountCatalog());
    }

    // ---------- 图标同步 / 客户端扫描（统一经 ClientDataSyncService → 资源管理门面） ----------

    /**
     * 图标同步：经资源管理门面补齐到 game-assets（同一道具只存一份）。
     */
    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "图标同步（统一资源管理：game-assets 单份）")
    @PostMapping("/" + ApiConstant.LATEST + "/syncIcons")
    public ResultBody<WindowCashShopIconSyncRtnDTO> syncIcons(
            @RequestBody(required = false) SubmitBody<WindowCashShopIconSyncReqDTO> request) {
        return ResultBody.success(windowCashShopService.syncIcons(request == null ? null : request.getData()));
    }

    /**
     * 客户端 Data 扫描：路径来自全局 ClientDataPath，扫描与图片补齐经资源管理门面。
     */
    @Tag(name = "/windowCashShop/" + ApiConstant.LATEST)
    @Operation(summary = "从全局客户端 Data 扫描并 upsert 商品（幂等，路径/图片统一资源管理）")
    @PostMapping("/" + ApiConstant.LATEST + "/syncFromClientData")
    public ResultBody<WindowCashShopClientSyncRtnDTO> syncFromClientData(
            @RequestBody(required = false) SubmitBody<WindowCashShopClientSyncReqDTO> request) {
        return ResultBody.success(windowCashShopService.syncFromClientData(request == null ? null : request.getData()));
    }
}
