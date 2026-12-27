package org.gms.server.artisan;

import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.server.artisan.ArtisanLedger.Hunt;
import org.gms.server.expeditions.ExpeditionBossLog.BossLogEntry;
import org.gms.server.expeditions.ExpeditionBossQueryStore;
import org.gms.server.expeditions.ExpeditionType;
import org.gms.server.life.MonsterDropEntry;
import org.gms.server.life.MonsterInformationProvider;
import org.gms.server.maps.MapleMap;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

/**
 * 匠人街向导只查询远征、掉落与工坊。原报名脚本负责准入、开战、消耗和结算。
 * 所有入口均采用固定的门前地图或招募地图，绝不接收玩家传来的地图或怪物编号。
 */
public final class ArtisanBossHall {
    private ArtisanBossHall() {}

    // TMS282.5 BossPartyType 的同首领多难度按行拆开。只列 S9 已有的正式报名路径。
    // entry 为正时核实 NPC，否则核实传送门脚本。扎昆和黑龙分别停在试炼门、变身门之前。
    enum Route {
        BALROG_EASY(ExpeditionType.BALROG_EASY, "BalrogBattle_Easy", 105100100, 1061014, null, 8830007, 8830010),
        BALROG_NORMAL(ExpeditionType.BALROG_NORMAL, "BalrogBattle", 105100100, 1061014, null, 8830000, 8830003),
        ZAKUM(ExpeditionType.ZAKUM, "ZakumBattle", 211042300, 0, "Zakum05", 8800002),
        HORNTAIL(ExpeditionType.HORNTAIL, "HorntailBattle", 240040700, 2081005, null, 8810018),
        PINKBEAN(ExpeditionType.PINKBEAN, "PinkBeanBattle", 270050000, 2141001, null, 8820001),
        SCARGA(ExpeditionType.SCARGA, "ScargaBattle", 551030100, 9270047, null, 9420544, 9420549),
        // 这两项由原队长门开战，不能套用名字相似但实际没有执行的 BossLogEntry。
        PAPULATUS(null, "PapulatusBattle", 220080000, 0, "Populatus00", 8500002),
        LATANICA(null, "LatanicaBattle", 541010060, 0, "captinsg00", 9420513),
        AKAYRUM(ExpeditionType.AKAYRUM, Hunt.H04, "in_cygnusAK"),
        VONBON(ExpeditionType.VONBON, Hunt.H11, "rootafirstDoor"),
        PIERRE(ExpeditionType.PIERRE, Hunt.H12, "rootasecondDoor", 8900103),
        CQ(ExpeditionType.CQ, Hunt.H13, "rootathirdDoor", 8920106),
        VELLUM(ExpeditionType.VELLUM, Hunt.H14, "rootaforthDoor");

        final ExpeditionType type;
        final String event;
        final int lobby;
        final int npc;
        final String portal;
        final int[] mobs;
        final Hunt hunt;

        Route(ExpeditionType type, String event, int lobby, int npc, String portal, int... mobs) {
            this.type = type;
            this.event = event;
            this.lobby = lobby;
            this.npc = npc;
            this.portal = portal;
            this.mobs = mobs;
            this.hunt = null;
        }

        Route(ExpeditionType type, Hunt hunt, String portal, int... chests) {
            this.type = type;
            this.event = hunt.script;
            this.lobby = type == ExpeditionType.AKAYRUM ? type.getLobbyMap() : 105200000;
            this.npc = 0;
            this.portal = portal;
            // 宝箱只参与掉落预览。通关、首胜和追货始终按 hunt.monster 判定。
            this.mobs = IntStream.concat(IntStream.of(type.getFinalMob()), IntStream.of(chests)).toArray();
            this.hunt = hunt;
        }

        static Route find(String code) {
            for (Route r : values()) if (r.name().equals(code)) return r;
            return null;
        }

        int level() { return type == null ? 1 : type.getMinLevel(); }
        boolean meets(int level, int keyStatus) {
            if (level < level() || level > (type == null ? 999 : type.getMaxLevel())) return false;
            return hunt == null || this == AKAYRUM || keyStatus == 1 || keyStatus == 2;
        }
    }

    private static boolean valid(Character player) {
        return player != null && player.getId() > 0 && player.getAccountId() > 0 && player.isLoggedInWorld()
                && player.getClient() != null && player.getClient().getPlayer() == player && player.isAlive()
                && player.getEventInstance() == null;
    }

    static int remaining(int limit, int used) {
        return limit <= 0 ? limit : Math.max(0, limit - Math.max(0, used));
    }

    /** 等级、人数、日限、余次、活动状态、追货行、概率、保底。日限 -2 为队长门，-1 为关闭日限，0 为不限。 */
    public static int[] inspect(Character player, String code) {
        Route route = Route.find(code);
        if (route == null || !valid(player)) return new int[0];
        var type = route.type;
        int limit = -2;
        int used = 0;
        if (type != null) {
            limit = GameConfig.getServerBoolean("use_enable_daily_expeditions")
                    ? BossLogEntry.valueOf(type.name()).entries() : -1;
            if (limit > 0) {
                var rows = ExpeditionBossQueryStore.queryUsage(null, type.name(), player.getId(), null, false, 0, 1);
                if (!rows.isEmpty()) used = rows.getFirst().used();
            }
        }
        var manager = player.getClient().getEventManager(route.event);
        boolean available = manager != null && route.event.equals(manager.getName());
        Hunt h = route.hunt;
        return new int[]{route.level(), type == null ? 1 : type.getMinSize(), type == null ? 6 : type.getMaxSize(),
                limit, remaining(limit, used), available ? 1 : 0, h == null ? 0 : h.ordinal() + 1,
                h == null ? 0 : h.chance, h == null ? 0 : h.pity};
    }

    /** 确认时复查目标和角色。这里只返回入口，不能创建实例或登记远征次数。 */
    public static int destination(Character player, String code) {
        Route route = Route.find(code);
        if (route == null || !valid(player) || player.getMapId() != 910001000
                || !route.meets(player.getLevel(), player.getQuestStatus(30027))) return 0;
        int[] state = inspect(player, code);
        if (state.length == 0 || state[5] == 0 || (state[3] > 0 && state[4] == 0)) return 0;
        var map = player.getWarpMap(route.lobby);
        if (map == null || map.getId() != route.lobby || map.getPortal(0) == null || map.getEventInstance() != null) return 0;
        boolean entrance = route.npc != 0 ? map.containsNPC(route.npc)
                : hasEntrance(map, route.portal);
        return entrance ? route.lobby : 0;
    }

    // MapleMap 按编号保存门，编号不保证连续。PortalFactory 的门类型从 0x80 起分配。
    private static boolean hasEntrance(MapleMap map, String script) {
        for (int id = 0; id <= 0xff; id++) {
            var portal = map.getPortal(id);
            if (portal != null && script.equalsIgnoreCase(portal.getScriptName())) return true;
        }
        return false;
    }

    static int[] items(List<MonsterDropEntry> drops) {
        return drops.stream().filter(d -> d.itemId > 0 && d.chance > 0 && d.questid <= 0)
                .mapToInt(d -> d.itemId).distinct().toArray();
    }

    /** 使用与战斗相同的怪物掉落表。只列常规物品，不展示任务、金币和全局掉落。 */
    public static int[] drops(String code) {
        if (Route.find(code) == null) return new int[0];
        var provider = MonsterInformationProvider.getInstance();
        return drops(code, provider::retrieveDrop);
    }

    static int[] drops(String code, IntFunction<List<MonsterDropEntry>> query) {
        Route route = Route.find(code);
        if (route == null) return new int[0];
        return IntStream.of(route.mobs)
                .flatMap(id -> IntStream.of(items(org.gms.server.SoulBossDrops.preview(id, query.apply(id)))))
                .distinct().sorted().toArray();
    }

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    /** 仅回显当前角色的事件类型、时间和频道。旧多部件远征的 KILL 不能解释成整场胜利。 */
    public static String[] history(Character player, String code) {
        Route route = Route.find(code);
        if (route == null || route.type == null || !valid(player)) return new String[0];
        return ExpeditionBossQueryStore.queryEvents(code, player.getId(), null, null, null, null, 0, 6).stream()
                .filter(r -> r.characterId() == player.getId() && code.equals(r.expeditionType()) && r.eventAt() != null)
                .map(r -> r.eventType() + "|" + STAMP.format(r.eventAt().toLocalDateTime()) + "|" + r.channelId())
                .toArray(String[]::new);
    }
}
