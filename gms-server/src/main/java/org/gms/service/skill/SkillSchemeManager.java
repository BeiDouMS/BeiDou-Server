package org.gms.service.skill;

import org.gms.dao.RequiredFilter;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.TypeReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.dao.entity.SkillSchemeDO;
import org.gms.dao.entity.SkillSchemeEntryDO;
import org.gms.dao.mapper.SkillSchemeEntryMapper;
import org.gms.dao.mapper.SkillSchemeMapper;
import org.gms.client.Client;
import org.gms.net.server.Server;
import org.gms.util.I18nUtil;
import org.gms.net.packet.Packet;
import org.gms.net.server.world.World;
import org.gms.server.StatEffect;
import org.gms.util.PacketCreator;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntFunction;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Only published values are retained in combat. Drafts remain in the database. */
@Slf4j
@Service
@RequiredArgsConstructor
public class SkillSchemeManager {
    private final SkillSchemeMapper schemeMapper;
    private final SkillSchemeEntryMapper entryMapper;

    private Map<Integer, Map<Integer, Map<String, Object>>> loadEntries(long schemeId) {
        Map<Integer, Map<Integer, Map<String, Object>>> bySkill = new HashMap<>();
        var q = new com.mybatisflex.core.query.QueryWrapper();
        q.where(RequiredFilter.eq("scheme_id", schemeId));
        for (SkillSchemeEntryDO e : entryMapper.selectListByQuery(q)) {
            Map<String, Object> fields = parseFields(e.getFieldsJson());
            bySkill
                    .computeIfAbsent(e.getSkillId(), k -> new HashMap<>())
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
        return loadEntries(schemeId);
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

    /** The precomputed packet and gameplay data come from exactly the same delta. */
    record Prepared(long sequence, Map<Integer, Map<Integer, StatEffect>> effects, Packet packet) {}

    private final AtomicLong sequence = new AtomicLong();
    private long installed;
    private Packet activePacket;

    public Prepared prepare(SkillSchemeDO target) {
        return prepare(target, null);
    }

    public Prepared prepare(SkillSchemeDO target, Object expectedDiff) {
        if (target == null || (!target.isBaseline() && target.getBaselineId() == null)) {
            throw SkillSchemeFields.error("invalidPublish");
        }
        if (!target.isBaseline()) {
            var base = schemeMapper.selectOneById(target.getBaselineId());
            if (base == null || !base.isBaseline() || !Integer.valueOf(1).equals(base.getLocked())) {
                throw SkillSchemeFields.error("invalidPublish");
            }
        }
        var diff = target.isBaseline()
                ? Map.<Integer, Map<Integer, Map<String, Object[]>>>of()
                : diffVsBaseline(target.getId(), target.getBaselineId());
        if (expectedDiff != null) SkillSchemeFields.verifyDiff(diff, expectedDiff);
        return compile(diff, SkillFactory::getSkill);
    }

    Prepared compile(Map<Integer, Map<Integer, Map<String, Object[]>>> diff,
                     IntFunction<Skill> resolve) {
        if (diff.size() > Short.MAX_VALUE) throw SkillSchemeFields.error("publishTooLarge");
        Map<Integer, Map<Integer, StatEffect>> effects = new HashMap<>();
        for (var entry : diff.entrySet()) {
            Skill skill = resolve.apply(entry.getKey());
            if (skill == null || skill.getId() != entry.getKey() || entry.getKey() <= 0
                    || entry.getValue().isEmpty() || entry.getValue().size() > 255) {
                throw SkillSchemeFields.error("invalidPublish");
            }
            Map<Integer, StatEffect> levels = new HashMap<>();
            for (var row : entry.getValue().entrySet()) {
                int level = row.getKey();
                if (level <= 0 || level > 255 || level > skill.getMaxLevel() || row.getValue().isEmpty()) {
                    throw SkillSchemeFields.error("invalidPublish");
                }
                StatEffect base = skill.getBaseEffect(level);
                if (base == null) throw SkillSchemeFields.error("invalidPublish");
                Map<String, Object> fields = new HashMap<>();
                for (var field : row.getValue().entrySet()) {
                    Object[] pair = field.getValue();
                    if (pair == null || pair.length != 2 || pair[0] == null || pair[1] == null
                            || !SkillFieldMeta.FIELDS.containsKey(field.getKey())) {
                        throw SkillSchemeFields.error("invalidPublish");
                    }
                    int value = SkillSchemeFields.requireInt(pair[1]);
                    SkillSchemeFields.validate(skill.getId(), base.getRawFields().contains("attackCount"),
                            field.getKey(), value);
                    fields.put(field.getKey(), value);
                }
                levels.put(level, base.withSchemeFields(fields));
            }
            effects.put(skill.getId(), Map.copyOf(levels));
        }
        Packet packet = PacketCreator.skillStatOverride(diff);
        if (packet.getBytes().length > 0xFFFF) throw SkillSchemeFields.error("publishTooLarge");
        return new Prepared(sequence.incrementAndGet(), Map.copyOf(effects), packet);
    }

    /** A rolled-back transaction must never change combat, tooltips or the login snapshot. */
    public int publishAfterCommit(Prepared prepared) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    install(prepared, true);
                }
            });
        } else {
            install(prepared, true);
        }
        return prepared.effects().size();
    }

    synchronized void install(Prepared prepared, boolean online) {
        // The database serializes publishes, but commit callbacks can arrive out of order.
        if (prepared.sequence() <= installed) return;
        Skill.publishEffects(prepared.effects());
        activePacket = prepared.packet();
        installed = prepared.sequence();
        if (!online) return;
        try {
            for (World world : Server.getInstance().getWorlds()) {
                try {
                    world.broadcastPacket(activePacket);
                } catch (RuntimeException ex) {
                    log.error(I18nUtil.getMessage("SkillScheme.broadcastFailed"), ex);
                }
            }
        } catch (RuntimeException ex) {
            log.error(I18nUtil.getMessage("SkillScheme.broadcastFailed"), ex);
        }
    }

    /** Called after skill loading, before any login or channel server accepts a player. */
    public synchronized void restorePublished() {
        try {
            SkillSchemeDO active = findActive();
            if (active != null) {
                install(prepare(active), false);
                return;
            }
        } catch (RuntimeException ex) {
            log.error(I18nUtil.getMessage("SkillScheme.restoreFailed"), ex);
        }
        install(compile(Map.of(), SkillFactory::getSkill), false);
    }

    // No scheme queries on login. The synchronized send cannot follow a newer broadcast
    // with a packet captured before that activation.
    public synchronized void sendTo(Client client) {
        if (client != null && client.getPlayer() != null && activePacket != null) {
            client.sendPacket(activePacket);
        }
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
