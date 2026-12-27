package org.gms.client.inventory;

import org.gms.client.Client;
import org.gms.config.GameConfig;
import org.gms.exception.BizException;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.Server;
import org.gms.util.I18nUtil;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** 配置与请求均按宠物物品编号查表，宠物实例编号仍用于装备位置和过滤名单。 */
public final class PetPickupRules {
    private static final String ENABLED = "enable_p_pet_pickup";
    private static final String RULES = "pet_pickup_rules";
    private static final int LIMIT = 64;
    private static final int MAX_CONFIG_LENGTH = 256; // game_config.config_value
    private static final Pattern PET_IDS = Pattern.compile("(500[0-9]{4})(?:\\s*-\\s*(500[0-9]{4}))?");
    private static volatile PetPickupRules current;

    public record Rule(boolean premium, int flags, int radius, int maxDy) {
        public boolean allows(boolean mesos) {
            return (flags & (mesos ? 2 : 1)) != 0;
        }

        public int reach(int ordinaryRadius) {
            if (premium) return radius;
            return radius == 0 ? ordinaryRadius : Math.min(radius, ordinaryRadius);
        }
    }

    public static final Rule ORDINARY = new Rule(false, 3, 0, 50);
    private final Map<Integer, Rule> rules;

    private PetPickupRules(Map<Integer, Rule> rules) {
        this.rules = rules;
    }

    public Rule forItem(int itemId) {
        return rules.getOrDefault(itemId, ORDINARY);
    }

    public static boolean manages(String type, String key) {
        return "server".equals(type) && (ENABLED.equals(key) || RULES.equals(key));
    }

    public static void validate(String type, String key, String value) {
        if (!manages(type, key)) return;
        try {
            if (RULES.equals(key)) {
                parse(value, true);
            } else if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException invalid) {
            throw new BizException(I18nUtil.getExceptionMessage("PET_PICKUP_RULES_INVALID"));
        }
    }

    static PetPickupRules parse(String value, boolean enabled) {
        Map<Integer, Rule> entries = new LinkedHashMap<>();
        if (value != null && value.length() > MAX_CONFIG_LENGTH) throw new IllegalArgumentException();
        if (value == null || value.isBlank()) return new PetPickupRules(entries);
        String[] rows = value.split(";", -1);
        if (rows.length > LIMIT) throw new IllegalArgumentException();
        for (String row : rows) {
            String[] fields = row.trim().split(":", -1);
            if (fields.length != 5) throw new IllegalArgumentException();
            // 区间仅用于压缩配置，下发和拾取仍按完整的单个模板编号匹配。
            var ids = PET_IDS.matcher(fields[0].trim());
            if (!ids.matches()) throw new IllegalArgumentException();
            int first = Integer.parseInt(ids.group(1));
            int last = ids.group(2) == null ? first : Integer.parseInt(ids.group(2));
            int kind = Integer.parseInt(fields[1].trim());
            int flags = Integer.parseInt(fields[2].trim());
            int radius = Integer.parseInt(fields[3].trim());
            int maxDy = Integer.parseInt(fields[4].trim());
            if (last < first || last - first + 1 > LIMIT - entries.size()
                    || kind < 0 || kind > 1 || flags < 0 || flags > 3
                    || radius < kind || radius > (kind == 1 ? 400 : 200)
                    || maxDy < 1 || maxDy > 50) {
                throw new IllegalArgumentException();
            }
            Rule rule = new Rule(kind == 1, flags, radius, maxDy);
            for (int item = first; item <= last; item++) {
                if (entries.putIfAbsent(item, rule) != null) throw new IllegalArgumentException();
            }
        }
        if (!enabled) entries.values().removeIf(Rule::premium);
        return new PetPickupRules(entries);
    }

    private static PetPickupRules configured() {
        try {
            return parse(GameConfig.getServerString(RULES), Boolean.parseBoolean(GameConfig.getServerString(ENABLED)));
        } catch (IllegalArgumentException invalid) {
            // 运维直接写入异常配置时不授予任何额外能力。
            return new PetPickupRules(Map.of());
        }
    }

    public static PetPickupRules current() {
        var snapshot = current;
        return snapshot != null ? snapshot : initialize();
    }

    private static synchronized PetPickupRules initialize() {
        if (current == null) current = configured();
        return current;
    }

    Packet packet() {
        var packet = OutPacket.create(SendOpcode.PET_PICKUP_RULES);
        packet.writeByte(1);
        packet.writeByte(rules.size());
        rules.forEach((itemId, rule) -> {
            packet.writeInt(itemId);
            packet.writeBool(rule.premium());
            packet.writeByte(rule.flags());
            packet.writeShort(rule.radius());
            packet.writeShort(rule.maxDy());
        });
        return packet;
    }

    public static synchronized void sendTo(Client client) {
        client.sendPacket(current().packet());
    }

    /** 配置事务成功后按同一顺序刷新判定和所有在线角色。登录同步与热更新不能乱序。 */
    public static synchronized void publish(Runnable update) {
        update.run();
        current = configured();
        Packet packet = current.packet();
        for (var world : Server.getInstance().getWorlds()) world.broadcastPacket(packet);
    }
}
