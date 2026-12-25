package org.gms.service;

import lombok.AllArgsConstructor;
import org.gms.config.GameConfig;
import org.gms.model.dto.WildBossBatchReqDTO;
import org.gms.model.dto.WildBossDefVO;
import org.gms.model.dto.WildBossKillReqDTO;
import org.gms.model.dto.WildBossMatrixVO;
import org.gms.model.dto.WildBossOpReqDTO;
import org.gms.model.dto.WildBossStateVO;
import org.gms.server.wildboss.WildBossDefinitions;
import org.gms.server.wildboss.WildBossDefinitions.Def;
import org.gms.server.wildboss.WildBossManager;
import org.gms.server.wildboss.WildBossManager.BossState;
import org.gms.server.wildboss.WildBossStore;
import org.gms.server.wildboss.WildBossStore.KillRow;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 野外 Boss 管理应用服务：Controller 与 WildBossManager/Store 之间的薄适配层。 */
@Service
@AllArgsConstructor
public class WildBossService {

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final WildBossManager manager;

    /** Boss 定义列表（来自 Java 常量）。名称走 i18n：WildBoss.<defKey>.name。 */
    public List<WildBossDefVO> getDefs() {
        List<WildBossDefVO> out = new ArrayList<>();
        for (Def d : WildBossDefinitions.all()) {
            out.add(WildBossDefVO.builder()
                    .defKey(d.defKey())
                    .name(nameOf(d))
                    .category(d.category())
                    .mobId(d.mobId())
                    .mapId(d.mapId())
                    .baseIntervalSec(d.baseIntervalSec())
                    .spawnStrategy(d.spawnStrategy().name())
                    .announce(d.announce())
                    .build());
        }
        return out;
    }

    /** 全部频道状态；过滤条件在 Controller 层做简单筛选。 */
    public List<WildBossStateVO> getStates() {
        List<WildBossStateVO> out = new ArrayList<>();
        for (BossState st : manager.getStates()) {
            Def d = st.getDef();
            out.add(WildBossStateVO.builder()
                    .worldId(st.getWorldId())
                    .channelId(st.getChannelId())
                    .defKey(st.getDefKey())
                    .name(nameOf(d))
                    .category(d.category())
                    .mobId(d.mobId())
                    .mapId(d.mapId())
                    .status(st.getStatus().name())
                    .mobObjectId(st.getMobObjectId())
                    .hp(st.getHp())
                    .maxHp(st.getMaxHp())
                    .nextSpawnAt(st.getNextSpawnAt())
                    .lastKillAt(st.getLastKillAt())
                    .lastKillerCid(st.getLastKillerCid())
                    .lastKillerName(st.getLastKillerName())
                    .baseIntervalSec(d.baseIntervalSec())
                    .effectiveIntervalSec(manager.effectiveIntervalSec(d))
                    .build());
        }
        return out;
    }

    /**
     * 矩阵视图：一个 Boss 一行，每个频道一个状态单元格（管理端一眼看清同一 Boss 各频道存活/死亡）。
     * worldId<=0 时自动取第一个有数据的大区。
     */
    public WildBossMatrixVO getMatrix(int worldId) {
        List<Integer> worlds = manager.getWorldIds();
        int targetWorld = worlds.isEmpty() ? 0 : worlds.get(0);
        if (worldId > 0 && worlds.contains(worldId)) {
            targetWorld = worldId;
        }
        // worldId 合法即取其频道（大区 id 可以是 0，不能用 >0 判断，否则 channels 恒空）
        List<Integer> channels = worlds.contains(targetWorld) ? manager.getChannelIds(targetWorld) : List.of();
        Set<String> targetDefKeys = new java.util.LinkedHashSet<>();
        for (Def d : WildBossDefinitions.all()) {
            targetDefKeys.add(d.defKey());
        }

        Map<String, Map<Integer, WildBossManager.BossState>> byDef = new LinkedHashMap<>();
        for (BossState st : manager.getStates()) {
            if (st.getWorldId() != targetWorld) {
                continue;
            }
            byDef.computeIfAbsent(st.getDefKey(), k -> new LinkedHashMap<>()).put(st.getChannelId(), st);
        }

        List<WildBossMatrixVO.Row> rows = new ArrayList<>();
        for (Def d : WildBossDefinitions.all()) {
            Map<Integer, WildBossManager.BossState> cellMap = byDef.get(d.defKey());
            Map<Integer, WildBossMatrixVO.Cell> cells = new LinkedHashMap<>();
            boolean hasDead = false;
            boolean allDisabled = true;
            for (Integer ch : channels) {
                BossState st = cellMap == null ? null : cellMap.get(ch);
                if (st == null) {
                    continue;
                }
                String status = st.getStatus().name();
                if ("DEAD".equals(status)) {
                    hasDead = true;
                }
                if (!"DISABLED".equals(status)) {
                    allDisabled = false;
                }
                cells.put(ch, WildBossMatrixVO.Cell.builder()
                        .status(status)
                        .hp(st.getHp())
                        .maxHp(st.getMaxHp())
                        .nextSpawnAt(st.getNextSpawnAt())
                        .lastKillAt(st.getLastKillAt())
                        .lastKillerName(st.getLastKillerName())
                        .mobObjectId(st.getMobObjectId())
                        .build());
            }
            rows.add(WildBossMatrixVO.Row.builder()
                    .defKey(d.defKey())
                    .name(nameOf(d))
                    .category(d.category())
                    .mobId(d.mobId())
                    .mapId(d.mapId())
                    .level(WildBossDefinitions.levelOf(d.defKey()))
                    .maxHp(WildBossDefinitions.maxHpOf(d.defKey()))
                    .baseIntervalSec(d.baseIntervalSec())
                    .effectiveIntervalSec(manager.effectiveIntervalSec(d))
                    .cells(cells)
                    .hasDead(hasDead)
                    .allDisabled(allDisabled)
                    .build());
        }

        // 按等级升序（用户 2026-12-07 要求），同级按名称
        rows.sort((a, b) -> {
            int lv = Integer.compare(a.getLevel(), b.getLevel());
            return lv != 0 ? lv : a.getName().compareTo(b.getName());
        });

        float rate = GameConfig.getServerFloat("boss_respawn_mob_time_rate");
        if (rate <= 0 || rate > 1) rate = 1;
        Map<Integer, String> worldNames = new LinkedHashMap<>();
        for (Integer w : worlds) {
            worldNames.put(w, GameConfig.getWorldString(w, "event_message"));
        }
        return WildBossMatrixVO.builder()
                .worlds(worlds)
                .worldNames(worldNames)
                .worldId(targetWorld)
                .channels(channels)
                .timeRate(rate)
                .rows(rows)
                .build();
    }

    /**
     * 批量立即刷：返回实际处理数量。
     * 新页面只提交精确目标。兼容旧调用时仍要求频道与定义全部明确，避免空选择扩大成全服。
     */
    public int batchSpawn(WildBossBatchReqDTO req, String operator) {
        if (req == null || req.getWorldId() < 0) return 0;
        record Target(int channel, String key) {}
        var targets = new java.util.LinkedHashSet<Target>();
        if (req.getTargets() != null) {
            if (req.getTargets().size() > 10000) return 0;
            for (var entry : req.getTargets()) {
                if (entry == null || entry.getChannelId() < 1 || entry.getDefKey() == null
                        || entry.getDefKey().isBlank()) return 0;
                targets.add(new Target(entry.getChannelId(), entry.getDefKey()));
            }
        } else {
            if (req.getChannels() == null || req.getDefKeys() == null
                    || (long) req.getChannels().size() * req.getDefKeys().size() > 10000) return 0;
            for (var channel : req.getChannels()) {
                if (channel == null || channel < 1) return 0;
                for (var key : req.getDefKeys()) {
                    if (key == null || key.isBlank()) return 0;
                    targets.add(new Target(channel, key));
                }
            }
        }
        int count = 0;
        for (var target : targets) {
            BossState state = manager.getState(req.getWorldId(), target.channel(), target.key());
            if (state == null || state.getStatus() == WildBossManager.Status.DISABLED
                    || (req.isDeadOnly() && state.getStatus() != WildBossManager.Status.DEAD)) continue;
            boolean scheduled = req.isDeadOnly()
                    ? manager.spawnIfDead(req.getWorldId(), target.channel(), target.key(), operator)
                    : manager.spawnNow(req.getWorldId(), target.channel(), target.key(), operator);
            if (scheduled) count++;
        }
        return count;
    }

    public boolean spawnNow(WildBossOpReqDTO req, String operator) {
        return manager.spawnNow(req.getWorldId(), req.getChannelId(), req.getDefKey(), operator);
    }

    public boolean delay(WildBossOpReqDTO req, String operator) {
        return manager.delayRespawn(req.getWorldId(), req.getChannelId(), req.getDefKey(), req.getSeconds(), operator);
    }

    public boolean setEnabled(WildBossOpReqDTO req, String operator) {
        boolean enabled = req.getEnabled() != null && req.getEnabled();
        return manager.setEnabled(req.getWorldId(), req.getChannelId(), req.getDefKey(), enabled, operator);
    }

    public boolean setInterval(WildBossOpReqDTO req, String operator) {
        return manager.setInterval(req.getWorldId(), req.getChannelId(), req.getDefKey(), req.getSeconds(), operator);
    }

    public List<KillRow> getKills(WildBossKillReqDTO req) {
        Timestamp from = parse(req.getFrom());
        Timestamp to = parse(req.getTo());
        int limit = req.getLimit() <= 0 ? 50 : Math.min(req.getLimit(), 200);
        return WildBossStore.queryKills(new WildBossStore.KillQuery(
                req.getWorldId(), req.getChannelId(), req.getDefKey(), req.getKillerCid(),
                req.getKillerName(), req.getPartyId(), req.getMvp(), from, to,
                Math.max(0, req.getOffset()), limit));
    }

    private static Timestamp parse(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        try {
            return Timestamp.valueOf(LocalDateTime.parse(s, DTF));
        } catch (Exception e) {
            return null;
        }
    }

    private static String nameOf(Def d) {
        String key = "WildBoss." + d.defKey() + ".name";
        try {
            String name = I18nUtil.getMessage(key);
            if (name != null && !name.equals(key) && !name.isEmpty()) {
                return name;
            }
        } catch (Exception ignored) {
            // i18n key 未录入时不让接口 500（2026-12-07 boss 管理报错根因）
        }
        return d.defKey();
    }

    /** 管理端是否需要轮询的提示（配置开关状态）。 */
    public boolean isManagerEnabled() {
        return GameConfig.getServerBoolean("use_wild_boss_manager");
    }
}
