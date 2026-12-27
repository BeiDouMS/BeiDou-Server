package org.gms.service;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.dao.entity.SideMenuDO;
import org.gms.dao.mapper.SideMenuMapper;
import org.gms.exception.BizException;
import org.gms.util.RuntimePaths;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 侧栏功能菜单服务 — DB 权威 JSON 快照 + revision 版本下发。
 * Web 保存整棵菜单树 → json_text 写回 + revision++；客户端按 revision 热重载。
 */
@Service
@AllArgsConstructor
@Slf4j
public class SideMenuService {
    // 客户端将 JSON 内的 revision 与本地缓存比较。旧内置种子的 JSON 版本为 3。
    private static final int LEGACY_SEED_REVISION = 3;
    private static final int MAX_JSON_BYTES = 65535 - 8; // opcode + revision + string length
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final SideMenuMapper mapper;

    /** 当前快照（表空返回 null，调用方回退 builtin_seed）。 */
    public SideMenuDO current() {
        return mapper.currentMenu();
    }

    /** 当前 revision（空表=0）。 */
    public long revision() {
        return revision(current());
    }

    private static long revision(SideMenuDO cur) {
        return cur == null || cur.getRevision() == null ? 0L : cur.getRevision();
    }

    private String effectiveJson(SideMenuDO cur) {
        if (cur == null || cur.getJsonText() == null || cur.getJsonText().isBlank()) return defaultSeedJson();
        if (revision(cur) == 1 && "init-seed-replaced-by-web".equals(cur.getRemark())) {
            try {
                JsonNode items = JSON.readTree(cur.getJsonText()).path("items");
                if (items.isArray() && items.isEmpty()) return defaultSeedJson();
            } catch (JsonProcessingException e) {
                throw new BizException("侧栏菜单初始数据无效");
            }
        }
        return cur.getJsonText();
    }

    /** 下发用：{schemaVersion, revision, jsonText}。表空时回退内置分类种子。 */
    public Map<String, Object> snapshot() {
        Map<String, Object> out = new LinkedHashMap<>();
        SideMenuDO cur = current();
        out.put("revision", revision(cur));
        out.put("jsonText", effectiveJson(cur));
        return out;
    }

    /**
     * 内置分类种子（与客户端 SideMenuConfig::builtin_seed 对齐）：root 叶子 + 4 目录，
     * folder/leaf 均带 order；Web 首次加载即可见并在此基础上编辑。
     */
    public String defaultSeedJson() {
        StringBuilder j = new StringBuilder();
        j.append("{\"schemaVersion\":1,\"revision\":3,\"features\":[],\"icons\":[],\"items\":[");
        // 有原生快捷键的入口不挂侧栏：任务(J)/活动(V)/勋章/世界地图/怪物手册等。
        j.append(item("folder_daily", null, "folder", "日常", "Daily", 10, "Builtin", ""));
        j.append(',').append(item("folder_combat", null, "folder", "战斗", "GalaxyStar", 20, "Builtin", ""));
        j.append(',').append(item("folder_event", null, "folder", "活动", "dailyGift", 30, "Builtin", ""));
        j.append(',').append(item("folder_tools", null, "folder", "工具", "Content", 40, "Builtin", ""));
        // 日常
        j.append(',').append(item("leaf_checkin", "folder_daily", "leaf", "每日签到", "attendance", 10, "Builtin", "dailycheckin"));
        j.append(',').append(item("leaf_dailygift", "folder_daily", "leaf", "每日礼物", "dailyGift", 20, "Builtin", "dailygift"));
        // 战斗
        j.append(',').append(item("leaf_dpt", "folder_combat", "leaf", "伤害统计", "GalaxyStar", 10, "Builtin", "damagerank"));
        j.append(',').append(item("leaf_witch", "folder_combat", "leaf", "魔女森林", "Absolute", 20, "Builtin", "witchforest"));
        j.append(',').append(item("leaf_enhance", "folder_combat", "leaf", "强化", "Content", 40, "Builtin", "enhance"));
        j.append(',').append(item("leaf_damageskin", "folder_combat", "leaf", "伤害皮肤", "19thEvent", 50, "Builtin", "damageskin"));
        // 活动
        j.append(',').append(item("leaf_cashwin", "folder_event", "leaf", "现金商店窗", "19thEvent", 10, "Builtin", "windowcashshop"));
        j.append(',').append(item("leaf_emoticon", "folder_event", "leaf", "聊天表情", "13thBalloon", 20, "Builtin", "chatemoticon"));
        j.append(',').append(item("leaf_mystic", "folder_event", "leaf", "神秘徽章", "mapleHelper", 30, "Builtin", "mysticbadge"));
        // 工具（侧栏专属 / 扩展）
        j.append(',').append(item("leaf_dye", "folder_tools", "leaf", "装备染色", "mapleStyle", 10, "Builtin", "colorprism"));
        j.append(',').append(item("leaf_beauty", "folder_tools", "leaf", "美容院", "mapleStyle", 90, "Builtin", "beautysalon"));
        j.append(',').append(item("leaf_anvil", "folder_tools", "leaf", "融合外观", "Anvil", 100, "Builtin", "fusionanvil"));
        j.append(',').append(item("leaf_gamehelper", "folder_tools", "leaf", "游戏助手", "mapleHelper", 110, "Builtin", "gamehelper"));
        j.append("]}");
        return j.toString();
    }

    private String item(String id, String parent, String kind, String title,
                        String icon, int order, String action, String arg) {
        return String.format(
                "{\"id\":\"%s\",\"parentId\":%s,\"kind\":\"%s\",\"enabled\":true,\"title\":\"%s\","
                        + "\"iconKey\":\"%s\",\"order\":%d,\"action\":\"%s\",\"arg\":\"%s\"}",
                id, parent == null ? "null" : "\"" + parent + "\"", kind, title, icon, order, action, arg);
    }

    /** 保留旧版页面的请求格式。旧页面把读取版本加一写入 JSON。 */
    @Transactional(rollbackFor = Exception.class)
    public long save(String jsonText, String remark) {
        return save(jsonText, remark, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public long save(String jsonText, String remark, Long expectedRevision) {
        if (jsonText == null || jsonText.isBlank() || jsonText.length() > MAX_JSON_BYTES
                || (remark != null && remark.length() > 255)) throw new BizException("菜单参数无效或过长");
        ObjectNode tree;
        try {
            tree = JSON.readValue(jsonText, ObjectNode.class);
        } catch (JsonProcessingException e) {
            throw new BizException("菜单 JSON 格式无效");
        }
        if (tree == null || !tree.path("revision").isIntegralNumber() || !tree.path("revision").canConvertToInt()
                || tree.path("revision").intValue() <= 0) throw new BizException("菜单版本无效");
        long expected = tree.path("revision").longValue() - 1;
        if (expectedRevision != null && expectedRevision != expected) throw conflict();
        validateMenu(tree);
        SideMenuDO cur = current();
        if (revision(cur) != expected) throw conflict();
        int next = Math.max(LEGACY_SEED_REVISION + 1, Math.toIntExact(expected + 1));
        final String json = tree.put("revision", next).toString();
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_JSON_BYTES) throw new BizException("菜单超过客户端数据包上限");
        String note = remark == null ? "" : remark;
        try {
            int updated = cur == null ? mapper.initialize(next, json, note)
                    : mapper.replaceMenu(cur.getId(), expected, next, json, note);
            if (updated != 1) throw conflict();
        } catch (DuplicateKeyException e) {
            throw conflict();
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                try {
                    broadcast(next, json);
                } catch (RuntimeException e) {
                    // 保存已生效，禁止将其报告为可重试失败。登录时仍由同一快照补发。
                    log.warn("[side-menu] broadcast failed revision={} type={}", next, e.getClass().getSimpleName());
                }
            }
        });
        return next;
    }

    private static BizException conflict() {
        return new BizException("侧栏菜单版本已变化，请重新加载后再保存");
    }

    private static void validateMenu(ObjectNode tree) {
        JsonNode items = tree.path("items");
        if (!items.isArray() || items.isEmpty()) throw new BizException("请至少保留一个菜单项");
        if ((tree.has("features") && !tree.get("features").isArray())
                || (tree.has("icons") && !tree.get("icons").isArray())) throw new BizException("菜单元数据无效");
        Set<String> ids = new HashSet<>();
        Set<String> folders = new HashSet<>();
        Set<String> bindings = new HashSet<>();
        for (JsonNode item : items) {
            String id = item.path("id").asText("");
            String kind = item.path("kind").asText("");
            if (!item.path("id").isTextual() || id.isBlank() || !ids.add(id)
                    || !item.path("title").isTextual() || item.path("title").asText().isBlank()) {
                throw new BizException("菜单编号重复或标题无效");
            }
            // 客户端对类型不符的可选字段会回退默认值，可能意外启用已关闭的菜单。
            if ((item.hasNonNull("parentId") && !item.get("parentId").isTextual())
                    || (item.has("iconKey") && !item.get("iconKey").isTextual())
                    || (item.has("order") && (!item.get("order").isIntegralNumber() || !item.get("order").canConvertToInt()))
                    || (item.has("enabled") && !item.get("enabled").isBoolean())
                    || (item.has("hasUpdate") && !item.get("hasUpdate").isBoolean())
                    || (item.has("showArrow") && !item.get("showArrow").isBoolean())) {
                throw new BizException("菜单节点字段类型无效");
            }
            String parent = item.path("parentId").asText("");
            if ("folder".equals(kind)) {
                if (!parent.isEmpty()) throw new BizException("菜单目录只能位于根节点");
                folders.add(id);
            } else if ("leaf".equals(kind)) {
                String action = item.path("action").asText("");
                String arg = item.path("arg").asText("").trim();
                if (!Set.of("Builtin", "NpcScript", "ChatCmd").contains(action)
                        || !item.path("arg").isTextual() || arg.isEmpty() || !bindings.add(arg)) {
                    throw new BizException("菜单功能绑定无效或重复");
                }
            } else {
                throw new BizException("菜单节点类型无效");
            }
        }
        for (JsonNode item : items) {
            String parent = item.path("parentId").asText("");
            if (!parent.isEmpty() && !folders.contains(parent)) throw new BizException("菜单所属目录不存在");
        }
        validateHelperStates(tree);
    }

    // 对齐 XY GameHelperCatalog::shortcuts 和原有 6 个面板、公告。只接受显示策略，
    // 不接受 action、arg、enabled 等执行字段，不能借助手配置开放原本关闭的功能。
    private static final Set<String> HELPER_IDS = Set.of(
            "legacy.bestiary", "legacy.quests", "legacy.skills", "legacy.ranking", "legacy.market",
            "legacy.fashion", "legacy.notices", "@artisan", "boss", "event", "auction", "vmatrix", "dailycheckin",
            "dailygift", "monsterbook", "@artisan rune", "@artisan soul status", "battlestats",
            "@artisan element", "enchunified", "maker", "potionjar", "damagerank", "guildskill",
            "questlog", "worldmap", "beautysalon", "damageskin", "chatemoticon", "medal", "family");
    private static final Set<String> HELPER_STATES = Set.of("open", "disabled", "hidden");

    private static void validateHelperStates(ObjectNode tree) {
        JsonNode entries = tree.get("helperStates");
        if (entries == null) return;
        if (!entries.isArray()) throw BizException.illegalArgument();
        Set<String> routes = new HashSet<>(HELPER_IDS);
        for (JsonNode item : tree.get("items")) {
            if ("leaf".equals(item.path("kind").asText())) {
                String key = item.get("arg").textValue().toLowerCase(java.util.Locale.ROOT);
                if (!"gamehelper".equals(key)) routes.add(key);
            }
        }
        for (JsonNode entry : entries) {
            if (!entry.isObject() || !entry.path("id").isTextual() || !entry.path("state").isTextual()
                    || !routes.remove(entry.get("id").textValue())
                    || !HELPER_STATES.contains(entry.get("state").textValue())
                    || entry.size() != (entry.has("reason") ? 3 : 2)) {
                throw BizException.illegalArgument();
            }
            if (entry.has("reason")) {
                String reason = entry.get("reason").textValue();
                if (reason == null || reason.codePointCount(0, reason.length()) > 40
                        || reason.codePoints().anyMatch(cp -> Character.isISOControl(cp)
                        || cp == 0x2028 || cp == 0x2029 || Character.getType(cp) == Character.SURROGATE)) {
                    throw BizException.illegalArgument();
                }
            }
        }
    }


    /**
     * 全服广播最新菜单树（0x3743）。Web 保存后即时下发，在线客户端热重载。
     * 与 SkillSchemeManager.broadcast() 同范式；无在线玩家时 broadcastPacket 自然空转。
     */
    public void broadcast(int revision, String jsonText) {
        org.gms.net.packet.Packet packet =
                org.gms.util.PacketCreator.sideMenuSync(revision, jsonText);
        for (org.gms.net.server.world.World world
                : org.gms.net.server.Server.getInstance().getWorlds()) {
            world.broadcastPacket(packet);
        }
    }

    /** 对单个玩家下发（登录时调用）。 */
    public void sendTo(org.gms.client.Client client) {
        if (client == null || client.getPlayer() == null) return;
        SideMenuDO cur = current();
        client.sendPacket(org.gms.util.PacketCreator.sideMenuSync((int) revision(cur), effectiveJson(cur)));
    }

    /**
     * 绑定下拉：可挂载内置功能（排除自带快捷键的原生入口，避免与 KeyConfig 重复）。
     * 有键不挂：questlog/event/medal/worldmap/monsterbook/option/sys/game/equip 等。
     */
    public List<Map<String, Object>> bindableFeatures() {
        String[][] ids = {
                {"boss", "首领大厅"}, {"event", "活动中心"}, {"dailygift", "每日礼物"},
                {"damagerank", "伤害统计"}, {"dailycheckin", "每日签到"},
                {"colorprism", "装备染色"}, {"witchforest", "魔女森林"},
                {"breakthroughstone", "突破石"}, {"enhance", "强化"},
                {"chatemoticon", "聊天表情"}, {"mysticbadge", "神秘徽章"},
                {"windowcashshop", "现金商店窗"},
                {"damageskin", "伤害皮肤"}, {"beautysalon", "美容院"}, {"fusionanvil", "融合外观"}
        };
        List<Map<String, Object>> out = new ArrayList<>();
        for (String[] e : ids) {
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("id", e[0]);
            f.put("title", e[1]);
            f.put("enabled", true);
            out.add(f);
        }
        return out;
    }

    /** 可选图标 key（与 ICON 1..21 + Anvil 对齐）。 */
    public List<String> iconKeys() {
        List<String> keys = new ArrayList<>();
        String[] arr = {
                "GalaxyStar", "EventList", "Event", "Daily", "dailyGift", "Content",
                "collection", "attendance", "advRemaster", "Achieve", "Absolute",
                "19thEvent", "17thEvent", "13thBalloon", "itemCollection", "mapleHelper",
                "mapleStyle", "mapleAlarm", "PL_2018CNY", "wz2_UEvent", "Xmas", "Anvil"
        };
        for (String k : arr) keys.add(k);
        return keys;
    }

    /**
     * 可绑定 NPC 脚本列表：扫描 scripts/npc 下数字文件名（如 1002000.js → id=1002000）。
     * Web NpcScript 绑定时用；客户端 arg 填 npcId 或 npcId:shop。
     */
    public List<Map<String, Object>> listNpcScripts() {
        List<Map<String, Object>> out = new ArrayList<>();
        try {
            Path npcDir = RuntimePaths.getScriptsHome().resolve("npc");
            if (!Files.isDirectory(npcDir)) {
                log.warn("[side-menu] scripts/npc missing: {}", npcDir);
                return out;
            }
            try (var stream = Files.list(npcDir)) {
                stream.filter(Files::isRegularFile)
                        .map(p -> p.getFileName().toString())
                        .filter(n -> n.endsWith(".js") || n.endsWith(".ts"))
                        .sorted()
                        .forEach(name -> {
                            String stem = name.substring(0, name.lastIndexOf('.'));
                            // 仅数字 npcId；命名脚本仍可手填
                            if (!stem.matches("\\d+")) return;
                            Map<String, Object> row = new LinkedHashMap<>();
                            row.put("id", stem);
                            row.put("file", name);
                            row.put("label", stem + " (" + name + ")");
                            out.add(row);
                        });
            }
        } catch (Exception e) {
            log.warn("[side-menu] listNpcScripts failed: {}", e.toString());
        }
        return out;
    }
}
