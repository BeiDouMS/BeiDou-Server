package org.gms.service;

import org.gms.service.persistence.ExpeditionBossDataService;

import lombok.AllArgsConstructor;
import org.gms.config.GameConfig;
import org.gms.constants.id.MobId;
import org.gms.dao.entity.GameConfigDO;
import org.gms.exception.BizException;
import org.gms.server.expeditions.ExpeditionBossLog;
import org.gms.server.expeditions.ExpeditionBossQueryStore;
import org.gms.server.expeditions.ExpeditionEventStore;
import org.gms.server.expeditions.ExpeditionType;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 远征 Boss 管理服务：类型配置 / 次数重置 / 查询转发。 */
@Service
@AllArgsConstructor
public class ExpeditionBossService {
    private static final DateTimeFormatter DTF = DateTimeFormatter
            .ofPattern("uuuu-MM-dd HH:mm:ss[.SSS]", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private final ConfigService configService;

    /** 远征类型中文名（2026-12-08：枚举名→中文，供管理端中英对照显示）。 */
    private static final Map<String, String> TYPE_NAMES = Map.ofEntries(
            Map.entry("BALROG_EASY", "巨魔蝙蝠怪(简单)"), Map.entry("BALROG_NORMAL", "蝙蝠怪(普通)"),
            Map.entry("SCARGA", "斯卡利昂与塔加(联合战)"),
            Map.entry("ZAKUM", "扎昆"), Map.entry("HORNTAIL", "暗黑龙王"),
            Map.entry("CHAOS_ZAKUM", "混沌扎昆"), Map.entry("CHAOS_HORNTAIL", "混沌暗黑龙王"),
            Map.entry("PINKBEAN", "品克缤"),
            Map.entry("AKAYRUM", "阿卡伊勒"), Map.entry("VONBON", "半半"),
            Map.entry("PIERRE", "皮埃尔"), Map.entry("CQ", "血腥女王"), Map.entry("VELLUM", "贝伦"),
            Map.entry("SCARLION", "心疤狮王(梦幻主题公园)"), Map.entry("KREXEL", "克雷塞尔"),
            // 以下为组队副本，仅保留名称供副本页引用，不在远征页显示
            Map.entry("SHOWA", "昭和村(组队副本)"), Map.entry("CWKPQ", "女神塔(组队副本)"),
            Map.entry("ARIANT", "阿里安特竞技场(组队副本)"), Map.entry("ARIANT1", "阿里安特竞技场1(组队副本)"),
            Map.entry("ARIANT2", "阿里安特竞技场2(组队副本)"), Map.entry("PAPULATUS", "帕普拉图斯")
    );

    /** 2026-12-08 纠错：SHOWA/ARIANT×3/CWKPQ 实为组队副本(PQ)，借用 Expedition 框架，非远征boss。 */
    private static final java.util.Set<String> PQ_TYPES = java.util.Set.of(
            "SHOWA", "ARIANT", "ARIANT1", "ARIANT2", "CWKPQ");

    /** 远征/副本 boss 房间地图（来自 scripts/event/<X>Battle.js 的 entryMap；WZ 中文地图名）。 */
    private static final Map<String, int[]> TYPE_MAP = Map.ofEntries(
            Map.entry("BALROG_EASY", new int[]{105100400}), Map.entry("BALROG_NORMAL", new int[]{105100300}),
            Map.entry("ZAKUM", new int[]{280030000}), Map.entry("CHAOS_ZAKUM", new int[]{280030000}),
            Map.entry("HORNTAIL", new int[]{240060000}), Map.entry("CHAOS_HORNTAIL", new int[]{240060000}),
            Map.entry("SCARGA", new int[]{551030200}), Map.entry("PINKBEAN", new int[]{270050100}),
            Map.entry("CWKPQ", new int[]{610030100}), Map.entry("SHOWA", new int[]{801040100}),
            Map.entry("ARIANT", new int[]{980010000}), Map.entry("ARIANT1", new int[]{980010101}),
            Map.entry("ARIANT2", new int[]{980010101}),
            Map.entry("SCARLION", new int[]{551010000}), Map.entry("KREXEL", new int[]{541000300})
    );
    private static final Map<String, String> MAP_NAMES = Map.ofEntries(
            Map.entry("272030400", "黑暗祭坛"), Map.entry("105200111", "时间裂隙"),
            Map.entry("105200211", "午后茶苑"), Map.entry("105200311", "女王之城"),
            Map.entry("105200411", "深渊洞穴"),
            Map.entry("105100400", "蝙蝠怪的墓地"), Map.entry("105100300", "蝙蝠怪的墓地"),
            Map.entry("280030000", "扎昆的祭台"), Map.entry("240060000", "试炼之穴Ⅰ"),
            Map.entry("551030200", "阴森世界"), Map.entry("270050100", "PB第五关"),
            Map.entry("610030100", "内瑟回廊"), Map.entry("801040100", "诡梦的终结"),
            Map.entry("980010000", "竞技场等候室"), Map.entry("980010101", "第一次竞技场<竞技室>"),
            Map.entry("551010000", "梦幻主题公园1"), Map.entry("541000300", "神秘通道3")
    );

    public static String typeName(String type) {
        return type == null ? "" : TYPE_NAMES.getOrDefault(type, type);
    }
    public static boolean isPartyQuest(String type) { return PQ_TYPES.contains(type); }

    public record DropTarget(int mobId, int mapId) {}

    /** Final body and actual settlement room. Some entry maps differ, and Scarga has two bosses. */
    static List<DropTarget> dropTargets(ExpeditionType type) {
        if (type.hasDedicatedBattle()) return List.of(new DropTarget(type.getFinalMob(), type.getBattleMap()));
        return switch (type) {
            case ZAKUM, CHAOS_ZAKUM -> List.of(new DropTarget(MobId.ZAKUM_3, 280030000));
            case HORNTAIL, CHAOS_HORNTAIL -> List.of(new DropTarget(MobId.HORNTAIL, 240060200));
            case PINKBEAN -> List.of(new DropTarget(MobId.PINK_BEAN, 270050100));
            case SCARGA -> List.of(new DropTarget(MobId.FURIOUS_TARGA, 551030200),
                    new DropTarget(MobId.FURIOUS_SCARLION, 551030200));
            case SCARLION -> List.of(new DropTarget(MobId.FURIOUS_SCARLION, 551010000));
            case KREXEL -> List.of(new DropTarget(9420520, 541000300));
            default -> List.of();
        };
    }

    /** 区分保存的日限和总开关下实际执行的日限。 */
    public List<Map<String, Object>> getTypes() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ExpeditionType t : ExpeditionType.values()) {
            // 2026-12-08 分类重构：组队副本(PQ)不在远征boss页显示，两页不相交
            if (isPartyQuest(t.name())) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", t.name());
            m.put("nameZh", typeName(t.name()));
            m.put("group", isPartyQuest(t.name()) ? "PQ" : "BOSS");
            m.put("dropTargets", dropTargets(t));
            int[] mid = t.hasDedicatedBattle() ? new int[]{t.getBattleMap()} : TYPE_MAP.get(t.name());
            if (t.hasDedicatedBattle()) {
                m.put("lobbyMapId", t.getLobbyMap());
                m.put("bossMobId", t.getFinalMob());
            }
            m.put("mapId", mid == null || mid.length == 0 ? null : mid[0]);
            m.put("mapName", mid == null || mid.length == 0 ? "" : MAP_NAMES.getOrDefault(String.valueOf(mid[0]), ""));
            m.put("minSize", t.getMinSize());
            m.put("maxSize", t.getMaxSize());
            m.put("minLevel", t.getMinLevel());
            m.put("maxLevel", t.getMaxLevel());
            m.put("registrationMinutes", t.getRegistrationMinutes());
            int limit = ExpeditionBossLog.BossLogEntry.valueOf(t.name()).entries();
            boolean enabled = GameConfig.getServerBoolean("use_enable_daily_expeditions");
            m.put("dailyLimit", limit);
            m.put("limitEnabled", enabled);
            m.put("effectiveDailyLimit", enabled ? limit : 0);
            out.add(m);
        }
        return out;
    }

    /** 用户清单中本端未实现的远征boss（2026-12-08）：仅标注，不改本端玩法。 */
    public List<Map<String, Object>> getMissingBosses() {
        List<Map<String, Object>> out = new ArrayList<>();
        // 2026-12-08：克雷塞尔/梦幻狮王已按20dalu资源移植为远征，从缺失清单移除
        String[][] defs = {
                {"班·雷昂", "高版本远征boss，本端 v83 无对应 ExpeditionType", ""},
                {"大树(新加坡)", "新加坡BOSS，本端 v83 无对应 ExpeditionType", ""},
                {"冰峰雪域狮王", "冰峰雪域BOSS，本端 v83 无对应 ExpeditionType", ""},
        };
        for (String[] d : defs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", d[0]); m.put("note", d[1]); m.put("mobId", d[2]);
            out.add(m);
        }
        return out;
    }

    /** 设置每日次数（写 game_config，热更；0=不限）。 */
    public boolean setDailyLimit(String type, int limit, String operator) {
        if (type == null || limit < 0 || limit > 99 || isPartyQuest(type)) return false;
        ExpeditionBossLog.BossLogEntry entry;
        try {
            ExpeditionType.valueOf(type);
            entry = ExpeditionBossLog.BossLogEntry.valueOf(type);
        } catch (IllegalArgumentException ex) {
            return false;
        }
        int old = entry.entries();
        // GameConfig 读取时 key.toLowerCase，写入 code 必须全小写（历史 key 均小写，大写会读不到）
        String code = "expedition.daily_limit." + type.toLowerCase(Locale.ROOT);
        // 走 ConfigService 统一写库 + 内存热重载（addConfig/updateConfig 二者择一）
        GameConfigDO cfg = configService.loadGameConfigs().stream()
                .filter(c -> "server".equals(c.getConfigType()) && code.equals(c.getConfigCode()))
                .findFirst().orElse(null);
        GameConfigDO target = cfg == null
                ? GameConfigDO.builder()
                    .configType("server").configSubType("Game Mechanics").configCode(code)
                    .configClazz("java.lang.Integer").configDesc("远征每日次数 " + type)
                    .configValue(String.valueOf(limit)).build()
                : GameConfigDO.builder().id(cfg.getId())
                    .configValue(String.valueOf(limit)).configDesc("远征每日次数 " + type).build();
        if (cfg == null) configService.addConfig(target); else configService.updateConfig(target);
        if (entry.entries() != limit) return false;
        ExpeditionEventStore.logOp(operator, "SET_LIMIT", type, null, old + "->" + limit);
        return true;
    }

    /** GM 重置/增加玩家次数：删除当日(或本周)对应记录；delta>0 表示额外增加可进入次数（记负向补偿较复杂，本版仅支持清零）。 */
    public int resetUsage(int cid, String type, boolean weekly, String operator) {
        int n = 0;
        try (var store = ExpeditionBossDataService.open()) {
            n = store.resetUsage(cid, type, weekly);
        } catch (SQLException e) {
            throw new RuntimeException("expedition reset usage failed", e);
        }
        ExpeditionEventStore.logOp(operator, "RESET_USAGE", type, cid, "deleted=" + n + (weekly ? " weekly" : " daily"));
        return n;
    }

    public List<ExpeditionBossQueryStore.UsageRow> queryUsage(Integer worldId, String bossType, Integer cid,
                                                              String name, Boolean weekly, int offset, int limit) {
        return ExpeditionBossQueryStore.queryUsage(worldId, bossType, cid, name, weekly, offset, limit);
    }

    public List<ExpeditionBossQueryStore.KillRow> queryKills(Integer worldId, Integer channelId, String expeditionType,
                                                             String bossName, Integer leaderCid, String leaderName,
                                                             Integer killerCid, String killerName, Integer mvpCid,
                                                             String from, String to, int offset, int limit) {
        TimeRange range = timeRange(from, to);
        return ExpeditionBossQueryStore.queryKills(worldId, channelId, expeditionType, bossName, leaderCid, leaderName,
                killerCid, killerName, mvpCid, range.from(), range.to(), offset, limit);
    }

    public List<ExpeditionBossQueryStore.EventRow> queryEvents(String expeditionType, Integer characterId,
                                                               String characterName, String eventType,
                                                               String from, String to, int offset, int limit) {
        TimeRange range = timeRange(from, to);
        return ExpeditionBossQueryStore.queryEvents(expeditionType, characterId, characterName, eventType,
                range.from(), range.to(), offset, limit);
    }

    public List<ExpeditionBossQueryStore.OpRow> queryOps(String operator, String expeditionType,
                                                         String from, String to, int offset, int limit) {
        TimeRange range = timeRange(from, to);
        return ExpeditionBossQueryStore.queryOps(operator, expeditionType, range.from(), range.to(), offset, limit);
    }

    public List<ExpeditionBossQueryStore.StatRow> queryStats(String groupBy, String from, String to) {
        TimeRange range = timeRange(from, to);
        return ExpeditionBossQueryStore.queryStats(groupBy, range.from(), range.to());
    }

    private record TimeRange(Timestamp from, Timestamp to) {}

    private static TimeRange timeRange(String from, String to) {
        Timestamp start = parse(from, false);
        Timestamp end = parse(to, true);
        if (start != null && end != null && start.after(end)) throw BizException.illegalArgument();
        return new TimeRange(start, end);
    }

    private static Timestamp parse(String value, boolean end) {
        if (value == null || value.isBlank()) return null;
        String text = value.strip();
        try {
            LocalDateTime time = LocalDateTime.parse(text, DTF);
            if (time.getYear() < 1000 || time.getYear() > 9999) throw BizException.illegalArgument();
            // 查询上界含端点。秒级控件须覆盖该秒的最后一毫秒，显式 .000 则保留原精度。
            if (end && text.indexOf('.') < 0) time = time.withNano(999_000_000);
            return Timestamp.valueOf(time);
        } catch (DateTimeParseException e) {
            throw BizException.illegalArgument();
        }
    }
}
