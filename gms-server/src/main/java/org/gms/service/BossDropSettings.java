package org.gms.service;

import com.mybatisflex.core.query.QueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.gms.dao.entity.GameConfigDO;
import org.gms.dao.mapper.GameConfigMapper;
import org.gms.dao.mapper.persistence.ExpeditionEventDataMapper;
import org.gms.exception.BizException;
import org.gms.service.BossDropPolicy.Mode;
import org.gms.service.BossDropPolicy.Rule;
import org.gms.service.BossDropPolicy.Scope;
import org.gms.util.I18nUtil;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.gms.dao.entity.table.GameConfigDOTableDef.GAME_CONFIG_D_O;
import static org.gms.service.BossDropPolicy.GLOBAL;
import static org.gms.service.BossDropPolicy.MAX_EXCEPTIONS;

/** Dedicated namespace. Ordinary game configuration writes cannot bypass expedition permissions. */
@Service
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class BossDropSettings implements ApplicationRunner {
    static final String TYPE = "boss_drop";
    private static final String PREFIX = "boss.drop.";
    private static final Set<String> RESET_FIELDS = Set.of("revision", "mobId", "mapId");
    private static final Set<String> SET_FIELDS = Set.of("revision", "mobId", "mapId", "mode", "personalItems", "sharedItems");
    private final GameConfigMapper mapper;
    private final ExpeditionEventDataMapper audit;
    private final TransactionTemplate transaction;
    private Map<Scope, Rule> current;
    private String revision;

    public BossDropSettings(GameConfigMapper mapper, ExpeditionEventDataMapper audit, PlatformTransactionManager manager) {
        this.mapper = mapper;
        this.audit = audit;
        this.transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public record Entry(int mobId, int mapId, Mode mode, Set<Integer> personalItems, Set<Integer> sharedItems) {
        Entry(Scope key, Rule rule) {
            this(key.mobId(), key.mapId(), rule.mode(), rule.personalItems(), rule.sharedItems());
        }
    }

    public record View(String revision, Entry global, boolean globalConfigured, List<Entry> overrides) {}

    static void guardGeneralConfig(GameConfigDO row) {
        if (row == null || TYPE.equalsIgnoreCase(String.valueOf(row.getConfigType()).trim())
                || String.valueOf(row.getConfigCode()).trim().toLowerCase(Locale.ROOT).startsWith(PREFIX)) {
            throw error("BOSS_DROP_INVALID");
        }
    }

    @Override
    public synchronized void run(ApplicationArguments args) {
        try {
            publish(read(false).rules());
        } catch (IllegalArgumentException ex) {
            // Leave the game online with the original shared mode, but do not silently overwrite corrupt rows.
            BossDropPolicy.publish(Map.of());
            log.error(I18nUtil.getExceptionMessage("BOSS_DROP_UNAVAILABLE"), ex);
        }
    }

    public synchronized View list() {
        try {
            var persisted = read(false).rules();
            if (!persisted.equals(current)) publish(persisted);
        } catch (IllegalArgumentException ex) {
            throw error("BOSS_DROP_UNAVAILABLE");
        }
        var entries = current.entrySet().stream().filter(e -> !GLOBAL.equals(e.getKey()))
                .map(e -> new Entry(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingInt(Entry::mobId).thenComparingInt(Entry::mapId)).toList();
        return new View(revision, new Entry(GLOBAL, current.getOrDefault(GLOBAL, Rule.shared())),
                current.containsKey(GLOBAL), entries);
    }

    public synchronized void change(Map<String, Object> data, boolean reset, String operator) {
        if (data == null || !(reset ? RESET_FIELDS : SET_FIELDS).equals(data.keySet())
                || !(data.get("revision") instanceof String expected) || !(data.get("mobId") instanceof Integer mobId)
                || !(data.get("mapId") instanceof Integer mapId) || operator == null || operator.isBlank()) {
            throw error("BOSS_DROP_INVALID");
        }
        if (!expected.equals(revision)) throw error("BOSS_DROP_CONFLICT");
        Scope key;
        Rule rule;
        try {
            key = new Scope(mobId, mapId);
            rule = reset ? null : new Rule(Mode.valueOf(String.valueOf(data.get("mode"))),
                    items(data.get("personalItems")), items(data.get("sharedItems")));
        } catch (IllegalArgumentException ex) {
            throw error("BOSS_DROP_INVALID");
        }
        if (reset && !current.containsKey(key)) throw error("BOSS_DROP_CONFLICT");
        var next = new HashMap<>(current);
        if (reset) next.remove(key);
        else next.put(key, rule);
        transaction.executeWithoutResult(status -> {
            Stored stored;
            try {
                stored = read(true);
            } catch (IllegalArgumentException ex) {
                throw error("BOSS_DROP_UNAVAILABLE");
            }
            if (!stored.rules().equals(current)) throw error("BOSS_DROP_CONFLICT");
            GameConfigDO old = stored.rows().get(key);
            if (reset) {
                requireWritten(mapper.deleteById(old.getId()));
            } else if (!rule.equals(current.get(key))) {
                String code = PREFIX + mobId + "." + mapId;
                var row = GameConfigDO.builder().configType(TYPE).configSubType("allocation")
                        .configCode(code).configDesc(code).configClazz("java.lang.String")
                        .configValue(encode(rule)).updateTime(new Date()).build();
                if (old == null) requireWritten(mapper.insertSelective(row));
                else {
                    row.setId(old.getId());
                    requireWritten(mapper.update(row));
                }
            }
            String target = GLOBAL.equals(key) ? "all" : mobId + "@" + mapId;
            String detail = (old == null ? "INHERIT" : old.getConfigValue()) + " -> " + (reset ? "INHERIT" : encode(rule));
            requireWritten(audit.logOpInsertExpeditionBossOpLog(operator, reset ? "RESET_DROP" : "SET_DROP",
                    target, null, detail));
        });
        publish(next);
    }

    private void publish(Map<Scope, Rule> next) {
        current = Map.copyOf(next);
        revision = UUID.randomUUID().toString();
        BossDropPolicy.publish(current);
    }

    private record Stored(Map<Scope, GameConfigDO> rows, Map<Scope, Rule> rules) {}

    private Stored read(boolean lock) {
        var query = QueryWrapper.create().where(GAME_CONFIG_D_O.CONFIG_TYPE.eq(TYPE));
        if (lock) query.forUpdate();
        var rows = new HashMap<Scope, GameConfigDO>();
        var rules = new HashMap<Scope, Rule>();
        for (GameConfigDO row : mapper.selectListByQuery(query)) {
            String code = row.getConfigCode();
            if (code == null || !code.startsWith(PREFIX) || row.getConfigValue() == null) {
                throw new IllegalArgumentException("boss drop row");
            }
            String[] ids = code.substring(PREFIX.length()).split("\\.", -1);
            if (ids.length != 2) throw new IllegalArgumentException("boss drop key");
            Scope key = new Scope(Integer.parseInt(ids[0]), Integer.parseInt(ids[1]));
            if (rows.put(key, row) != null) throw new IllegalArgumentException("duplicate boss drop key");
            rules.put(key, decode(row.getConfigValue()));
        }
        return new Stored(rows, rules);
    }

    private static Set<Integer> items(Object raw) {
        if (!(raw instanceof List<?> list) || list.size() > MAX_EXCEPTIONS) throw new IllegalArgumentException("items");
        var ids = new HashSet<Integer>();
        for (Object id : list) {
            if (!(id instanceof Integer value) || !ids.add(value)) throw new IllegalArgumentException("itemId");
        }
        return ids;
    }

    static String encode(Rule rule) {
        return rule.mode().name() + ";" + join(rule.personalItems()) + ";" + join(rule.sharedItems());
    }

    private static String join(Set<Integer> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    static Rule decode(String value) {
        String[] parts = value.split(";", -1);
        if (parts.length != 3) throw new IllegalArgumentException("boss drop value");
        return new Rule(Mode.valueOf(parts[0]), parse(parts[1]), parse(parts[2]));
    }

    private static Set<Integer> parse(String text) {
        if (text.isEmpty()) return Set.of();
        var ids = new HashSet<Integer>();
        for (String id : text.split(",", -1)) {
            if (!ids.add(Integer.parseInt(id))) throw new IllegalArgumentException("duplicate itemId");
        }
        return ids;
    }

    private static void requireWritten(int count) {
        if (count != 1) throw error("BOSS_DROP_CONFLICT");
    }

    private static BizException error(String code) {
        return new BizException(I18nUtil.getExceptionMessage(code));
    }
}
