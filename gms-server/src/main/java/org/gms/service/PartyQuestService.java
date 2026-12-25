package org.gms.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.dao.mapper.PartyQuestMapper;
import org.gms.dao.mapper.PartyQuestMapper.ChainConfig;
import org.gms.dao.mapper.PartyQuestMapper.Member;
import org.gms.dao.mapper.PartyQuestMapper.Run;
import org.gms.manager.ServerManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 组队副本(PQ)链路管理服务（2026-12-08 重构）。
 *
 * <p>一条链路 = 一个可管理的组队副本（对应一个 scripts/event/&lt;X&gt;PQ.js）。
 * 副本内部的多张阶段地图属于同一条链路的明细，不再拆成多个类型（纠正 V1.11.51 的错误粒度）。
 * 数据来源：链路常量由 tools/gen_pq_chain_dict.py 从 event 脚本只读提取；奖励道具由奖励NPC的 gainItem 提取，只读展示不改玩法。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PartyQuestService {
    private final PartyQuestMapper mapper;

    /** 链路信息：标识/中文名/入口地图/时限分/boss mobId串/奖励NPC/奖励道具id串/阶段地图id数组。 */
    public record ChainInfo(String key, String nameZh, int entryMap, int timeMin,
                            String bossIds, String rewardNpc, String rewardItems, int[] stageMaps) { }

    private static final List<ChainInfo> CHAINS = List.of(
        new ChainInfo("AmoriaPQ", "爱情迷宫", 670010200, 75, "9400536", "9201048", "", new int[]{670010200,670010300,670010301,670010302,670010400,670010500,670010600,670010700,670010750,670010800}),
        new ChainInfo("BossRushPQ", "Boss Rush", 970030100, 5, "", "9000037", "", new int[]{}),
        new ChainInfo("CWKPQ", "女神塔", 610030100, 2, "9400594", "9201113", "", new int[]{610030100,610030200,610030300,610030400,610030500,610030510,610030520,610030521,610030522,610030530,610030540,610030550,610030600,610030700,610030800}),
        new ChainInfo("EllinPQ", "毒雾森林", 930000000, 30, "", "2133000", "1032060,1032061,4001198", new int[]{930000000,930000100,930000200,930000300,930000400,930000500,930000600,930000700}),
        new ChainInfo("ElnathPQ", "守卫泰利斯", 921100300, 10, "", "2020008", "4031057,4031058", new int[]{}),
        new ChainInfo("GuildQuest", "家族任务", 990000000, 90, "", "9040000", "", new int[]{990000000,990000100,990000200,990000300,990000301,990000400,990000401,990000410,990000420,990000430,990000431,990000440,990000500,990000501,990000502,990000600,990000610,990000611,990000620,990000630,990000631,990000640,990000641,990000700,990000800,990000900,990001000,990001100,990001101}),
        new ChainInfo("HenesysPQ", "射手村PQ", 910010000, 10, "", "1012112", "1002798,4001158", new int[]{910010000,910010200}),
        new ChainInfo("KerningPQ", "玩具城PQ", 103000800, 30, "", "9020000", "", new int[]{103000800,103000805}),
        new ChainInfo("LudiMazePQ", "迷路迷宫", 809050000, 15, "", "9103001", "", new int[]{}),
        new ChainInfo("LudiPQ", "废弃的塔", 922010100, 45, "", "2040034", "", new int[]{922010100,922010200,922010201,922010300,922010400,922010401,922010402,922010403,922010404,922010405,922010500,922010501,922010502,922010503,922010504,922010505,922010506,922010600,922010700,922010800,922010900,922011000,922011100}),
        new ChainInfo("OrbisPQ", "天空之城PQ", 920010000, 45, "", "2013000", "1082232,4001158", new int[]{920010000,920010100,920010200,920010300,920010400,920010500,920010600,920010601,920010602,920010603,920010604,920010700,920010800,920010900,920010910,920010911,920010912,920010920,920010921,920010922,920010930,920010931,920010932,920011000,920011100,920011200,920011300}),
        new ChainInfo("PiratePQ", "海盗船", 925100000, 4, "9300112,9300113,9300124,9300125", "2094000", "", new int[]{925100000,925100100,925100200,925100201,925100202,925100300,925100301,925100302,925100400,925100500}),
        new ChainInfo("TreasurePQ", "藏宝", 674030000, 45, "", "9220018", "", new int[]{674030000}),
        new ChainInfo("ZakumPQ", "扎昆PQ", 280010000, 30, "", "2030008", "4000082,4001017,4031061,4031062", new int[]{280010000,280010010,280010011,280010020,280010030,280010031,280010040,280010041,280010050,280010060,280010070,280010071,280010080,280010081,280010090,280010091,280010100,280010101,280010110,280010120,280010130,280010140,280010150,280011000,280011001,280011002,280011003,280011004,280011005,280011006})
    );

    private static final List<String> CHAIN_KEYS = CHAINS.stream().map(ChainInfo::key).toList();

    public static boolean manages(String eventName) {
        return eventName != null && CHAIN_KEYS.contains(eventName);
    }

    /** 同一链路上限检查和整批入场写入串行。提交后才调用游戏脚本，不跨地图操作持库锁。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED, timeout = 5)
    public PartyQuestRun.Denial enterRun(Run run, List<Member> members) {
        if (members.isEmpty() || !manages(run.key())) throw new IllegalArgumentException();
        ChainConfig config = mapper.lockConfig(run.key());
        if (config != null && !config.enabled()) return new PartyQuestRun.Denial("PartyQuest.disabled", "");
        var now = mapper.currentTime();
        if (config != null && config.dailyLimit() > 0) {
            Integer id = mapper.limitedMember(run, members, config.dailyLimit(), now);
            if (id != null) {
                String name = members.stream().filter(member -> member.id() == id)
                        .map(Member::name).findFirst().orElse(String.valueOf(id));
                return new PartyQuestRun.Denial("PartyQuest.limit", name);
            }
        }
        mapper.recordBatch(run, members, "ENTER", 0, now);
        return null;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, timeout = 5)
    public void completeRun(Run run, List<Member> members, long duration) {
        mapper.recordBatch(run, members, "COMPLETE", duration, mapper.currentTime());
    }

    public List<Map<String, Object>> getChains() {
        // 缺少单条配置沿用默认值。数据库失败必须返回错误，不能显示成所有副本都已启用。
        Map<String, ChainConfig> configs = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (ChainConfig config : mapper.configs(CHAIN_KEYS)) configs.put(config.chainKey(), config);
        List<Map<String, Object>> out = new ArrayList<>();
        for (ChainInfo c : CHAINS) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("chainKey", c.key());
            m.put("nameZh", c.nameZh());
            m.put("entryMap", c.entryMap() > 0 ? c.entryMap() : null);
            m.put("stageCount", c.stageMaps().length);
            m.put("stageMaps", c.stageMaps());
            m.put("bossMobs", bossList(c));
            m.put("hasBoss", !c.bossIds().isEmpty());
            m.put("timeLimitMin", c.timeMin());
            m.put("rewardNpc", c.rewardNpc());
            m.put("rewardItems", itemList(c.rewardItems()));
            ChainConfig cfg = configs.get(c.key());
            m.put("dailyLimit", cfg == null ? 0 : cfg.dailyLimit());
            m.put("enabled", cfg == null || cfg.enabled());
            m.put("remark", cfg == null || cfg.remark() == null ? "" : cfg.remark());
            out.add(m);
        }
        return out;
    }

    private static List<Integer> bossList(ChainInfo c) {
        List<Integer> out = new ArrayList<>();
        if (!c.bossIds().isEmpty()) for (String s : c.bossIds().split(",")) out.add(Integer.parseInt(s));
        return out;
    }
    private static List<Integer> itemList(String csv) {
        List<Integer> out = new ArrayList<>();
        if (!csv.isEmpty()) for (String s : csv.split(",")) out.add(Integer.parseInt(s));
        return out;
    }

    @Transactional
    public boolean setConfig(String chainKey, int dailyLimit, boolean enabled, String operator, String remark) {
        if (dailyLimit < 0 || dailyLimit > 99 || (remark != null && remark.codePointCount(0, remark.length()) > 256)) {
            return false;
        }
        ChainInfo chain = CHAINS.stream().filter(c -> c.key().equals(chainKey)).findFirst().orElse(null);
        if (chain == null) return false;
        // MySQL 对相同值的重复提交可能返回 0，执行成功仍需记录本次操作。
        mapper.save(chain.key(), chain.nameZh(), dailyLimit, enabled, remark == null ? "" : remark);
        if (mapper.logConfig(operator == null ? "system" : operator, chain.key(),
                "limit=" + dailyLimit + ", enabled=" + enabled) != 1) {
            throw new IllegalStateException("Missing party quest audit event");
        }
        return true;
    }

    /** 兼容游戏端静态入口。审计故障不能打断副本流程，不输出角色名或事件详情。 */
    public static void logVisit(int worldId, int channelId, String chainKey, int cid, String name,
                                String eventType, long durationMs, String detail) {
        var context = ServerManager.getApplicationContext();
        if (context == null) return;
        try {
            context.getBean(PartyQuestMapper.class).addVisit(worldId, channelId, chainKey, cid, name,
                    eventType, durationMs, detail == null ? "" : detail);
        } catch (RuntimeException error) {
            log.warn("Party quest visit audit failed: {}", error.getClass().getName());
        }
    }

    public List<Map<String, Object>> queryVisits(String chainKey, Integer cid, String name, String eventType,
                                                 String from, String to, int offset, int limit) {
        return mapper.visits(chainKey, cid, name, eventType, from, to,
                Math.max(0, offset), Math.clamp(limit, 1, 100));
    }

    public List<Map<String, Object>> getTargetList() {
        String[][] targets = {
                {"70", "罗密欧与朱丽叶", "4人", "固定4人"}, {"80", "奈特的金字塔", "1~4人", "单人也能进"},
                {"110", "克里塞", "1~4人", "单人友好"}, {"120", "玩具城", "3~6人", "需凑满3人"},
                {"130", "海盗船", "3~6人", "同上"}, {"140", "逃脱", "3~6人", "同上"},
                {"150", "御龙魔", "3~6人", "同上"}, {"160", "陷入危险的坎特", "2~6人", "两人即可开"},
                {"170", "侏儒帝王的复活", "2~6人", "缺人时的折中选择"}, {"", "月妙", "", "用户补充(截图未列等级)"},
        };
        List<Map<String, Object>> out = new ArrayList<>();
        for (String[] d : targets) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("level", d[0]); m.put("name", d[1]); m.put("size", d[2]); m.put("note", d[3]);
            m.put("status", "目标名录(本端未实现或待核对)");
            out.add(m);
        }
        return out;
    }

}
