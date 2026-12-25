package org.gms.service.skill;

import org.gms.dao.RequiredFilter;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.TypeReference;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.dao.entity.SkillSchemeDO;
import org.gms.dao.entity.SkillSchemeEntryDO;
import org.gms.dao.mapper.SkillSchemeEntryMapper;
import org.gms.dao.mapper.SkillSchemeMapper;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.world.World;
import org.gms.server.StatEffect;
import org.gms.util.PacketCreator;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 技改方案运行时枢纽。
 *
 * <p>职责：</p>
 * <ol>
 *   <li>缓存每个方案的 entry（skillId+level → 字段 map），内存不可变快照，避免每次查库。</li>
 *   <li>激活 EDITABLE 方案时，把「相对第一版（客户端版本）的差异」热应用到 SkillFactory 的 StatEffect，
 *       战斗以服务端为准。</li>
 *   <li>生成 → 客户端的 SKILL_STAT_OVERRIDE 覆盖包（只发差异部分），无条目时客户端回退 NX。</li>
 * </ol>
 *
 * <p>版本语义：第一版 kind=CLIENT_BASELINE（只读），所有 EDITABLE 的 baselineId 恒指向它；
 * diff 与覆盖包只对第一版，不做方案间互比。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SkillSchemeManager {
    private final SkillSchemeMapper schemeMapper;
    private final SkillSchemeEntryMapper entryMapper;

    /** schemeId → (skillId → (level → fields))；不可变快照，volatile 整表替换。 */
    private volatile Map<Long, Map<Integer, Map<Integer, Map<String, Object>>>> cache = Map.of();

    @PostConstruct
    public void init() {
        reloadCache();
    }

    /** 从 DB 重建全量缓存。 */
    public synchronized void reloadCache() {
        Map<Long, Map<Integer, Map<Integer, Map<String, Object>>>> next = new ConcurrentHashMap<>();
        List<SkillSchemeDO> schemes = schemeMapper.selectAll();
        for (SkillSchemeDO s : schemes) {
            next.put(s.getId(), loadEntries(s.getId()));
        }
        cache = next;
        log.info("[SkillScheme] cache reloaded: schemes={}", next.size());
    }

    private Map<Integer, Map<Integer, Map<String, Object>>> loadEntries(long schemeId) {
        Map<Integer, Map<Integer, Map<String, Object>>> bySkill = new ConcurrentHashMap<>();
        var q = new com.mybatisflex.core.query.QueryWrapper();
        q.where(RequiredFilter.eq("scheme_id", schemeId));
        for (SkillSchemeEntryDO e : entryMapper.selectListByQuery(q)) {
            Map<String, Object> fields = parseFields(e.getFieldsJson());
            bySkill
                    .computeIfAbsent(e.getSkillId(), k -> new ConcurrentHashMap<>())
                    .put(e.getSkillLevel(), fields);
        }
        return bySkill;
    }

    private static Map<String, Object> parseFields(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> m = JSON.parseObject(json, new TypeReference<Map<String, Object>>() {});
            return m == null ? Map.of() : Collections.unmodifiableMap(m);
        } catch (Exception ex) {
            log.warn("[SkillScheme] bad fields_json: {}", ex.getMessage());
            return Map.of();
        }
    }

    /** 取方案的 level 字段表（只读）。 */
    public Map<Integer, Map<Integer, Map<String, Object>>> entriesOf(long schemeId) {
        return cache.getOrDefault(schemeId, Map.of());
    }

    /**
     * 计算 editable 相对 baseline 的差异：skillId → level → 变更字段(old,new)。
     * 只返回有差异的技能等级，供 diff API 与覆盖包共用。
     */
    public Map<Integer, Map<Integer, Map<String, Object[]>>> diffVsBaseline(long editableId, long baselineId) {
        Map<Integer, Map<Integer, Map<String, Object>>> base = entriesOf(baselineId);
        Map<Integer, Map<Integer, Map<String, Object>>> edit = entriesOf(editableId);
        Map<Integer, Map<Integer, Map<String, Object[]>>> diff = new LinkedHashMap<>();

        Set<Integer> skills = new TreeSet<>(base.keySet());
        skills.addAll(edit.keySet());
        for (int skillId : skills) {
            Map<Integer, Map<String, Object>> baseLevels = base.getOrDefault(skillId, Map.of());
            Map<Integer, Map<String, Object>> editLevels = edit.getOrDefault(skillId, Map.of());
            Set<Integer> levels = new TreeSet<>(baseLevels.keySet());
            levels.addAll(editLevels.keySet());
            Map<Integer, Map<String, Object[]>> levelDiff = new LinkedHashMap<>();
            for (int level : levels) {
                Map<String, Object> bf = baseLevels.getOrDefault(level, Map.of());
                Map<String, Object> ef = editLevels.getOrDefault(level, Map.of());
                Set<String> keys = new TreeSet<>(bf.keySet());
                keys.addAll(ef.keySet());
                Map<String, Object[]> fieldDiff = new LinkedHashMap<>();
                for (String k : keys) {
                    Object b = bf.get(k);
                    Object e = ef.get(k);
                    if (!Objects.equals(b, e)) {
                        fieldDiff.put(k, new Object[]{b, e});
                    }
                }
                if (!fieldDiff.isEmpty()) {
                    levelDiff.put(level, fieldDiff);
                }
            }
            if (!levelDiff.isEmpty()) {
                diff.put(skillId, levelDiff);
            }
        }
        return diff;
    }

    /**
     * 激活方案：热应用差异到 SkillFactory 内存，并向所有在线玩家推送覆盖包。
     * 激活基线（CLIENT_BASELINE）时传空 diff，语义为「清覆盖、回退 NX」。
     */
    public synchronized int activate(SkillSchemeDO scheme) {
        Map<Integer, Map<Integer, Map<String, Object[]>>> diff;
        long baselineId;
        if (scheme.isBaseline() || scheme.getBaselineId() == null) {
            diff = Map.of();
            baselineId = scheme.getId();
        } else {
            diff = diffVsBaseline(scheme.getId(), scheme.getBaselineId());
            baselineId = scheme.getBaselineId();
        }

        // 先把基线快照全量写回 StatEffect，撤销上一次激活遗留的覆盖，
        // 再叠加本方案 diff。这样「切方案 / 切回客户端版本」都能正确还原，
        // 不必全量 reload SkillFactory（那会让持有旧 Skill 引用的 95 处代码失配）。
        restoreFromBaseline(entriesOf(baselineId));
        applyToSkillFactory(diff);
        broadcast(diff);
        log.info("[SkillScheme] activated scheme={} name={} diffSkills={}",
                scheme.getId(), scheme.getName(), diff.size());
        return diff.size();
    }

    /** 用第一版（客户端版本）的字段快照还原 StatEffect，抵消上一次激活的覆盖。 */
    private void restoreFromBaseline(Map<Integer, Map<Integer, Map<String, Object>>> baseline) {
        int restored = 0;
        for (Map.Entry<Integer, Map<Integer, Map<String, Object>>> sk : baseline.entrySet()) {
            Skill skill = SkillFactory.getSkill(sk.getKey());
            if (skill == null) continue;
            for (Map.Entry<Integer, Map<String, Object>> lv : sk.getValue().entrySet()) {
                int level = lv.getKey();
                if (level < 1 || level > skill.getMaxLevel()) continue;
                StatEffect effect = skill.getEffect(level);
                if (effect != null) {
                    effect.applySchemeFields(lv.getValue());
                    restored++;
                }
            }
        }
        log.info("[SkillScheme] baseline restored: {} effect-levels", restored);
    }

    /** 把差异字段应用到运行时 StatEffect（不改 WZ 源，重启后可由 DB 重新激活恢复）。 */
    private void applyToSkillFactory(Map<Integer, Map<Integer, Map<String, Object[]>>> diff) {
        int applied = 0;
        for (Map.Entry<Integer, Map<Integer, Map<String, Object[]>>> sk : diff.entrySet()) {
            Skill skill = SkillFactory.getSkill(sk.getKey());
            if (skill == null) {
                log.warn("[SkillScheme] skill not found in factory: {}", sk.getKey());
                continue;
            }
            for (Map.Entry<Integer, Map<String, Object[]>> lv : sk.getValue().entrySet()) {
                int level = lv.getKey();
                if (level < 1 || level > skill.getMaxLevel()) {
                    continue;
                }
                Map<String, Object> overrides = new HashMap<>();
                lv.getValue().forEach((k, pair) -> overrides.put(k, pair[1]));
                StatEffect effect = skill.getEffect(level);
                if (effect != null) {
                    effect.applySchemeFields(overrides);
                    applied++;
                }
            }
        }
        log.info("[SkillScheme] applied runtime overrides: {} effect-levels", applied);
    }

    /** 全局广播覆盖包。 */
    public void broadcast(Map<Integer, Map<Integer, Map<String, Object[]>>> diff) {
        Packet packet = PacketCreator.skillStatOverride(diff);
        for (World world : org.gms.net.server.Server.getInstance().getWorlds()) {
            world.broadcastPacket(packet);
        }
    }

    /** 对单个玩家下发（登录/进频时调用）。 */
    public void sendTo(org.gms.client.Client client) {
        if (client == null || client.getPlayer() == null) {
            return;
        }
        SkillSchemeDO active = findActive();
        Map<Integer, Map<Integer, Map<String, Object[]>>> diff =
                active == null || active.isBaseline() || active.getBaselineId() == null
                        ? Map.of()
                        : diffVsBaseline(active.getId(), active.getBaselineId());
        client.sendPacket(PacketCreator.skillStatOverride(diff));
    }

    /** 当前激活方案；无返回 null。 */
    public SkillSchemeDO findActive() {
        for (SkillSchemeDO s : schemeMapper.selectAll()) {
            if (s.getActive() != null && s.getActive() == 1) {
                return s;
            }
        }
        return null;
    }
}
