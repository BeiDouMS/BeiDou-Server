package org.gms.service;

import org.gms.constants.inventory.ItemConstants;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/** Resolve once per kill. A committed admin edit only affects subsequent rolls. */
public final class BossDropPolicy {
    static final int MAX_ITEM = 9_999_999;
    static final int MAX_EXCEPTIONS = 30; // 30 seven-digit IDs plus delimiters fit game_config.config_value.
    static final Scope GLOBAL = new Scope(0, 0);
    private static final Rule DEFAULT = Rule.shared();
    private static volatile Map<Scope, Rule> active = Map.of();

    private BossDropPolicy() {}

    public enum Mode { SHARED, INDEPENDENT, MIXED }

    record Scope(int mobId, int mapId) {
        Scope {
            if (mobId < 0 || mobId > 9_999_999 || mapId < 0 || mapId > 999_999_999 || (mobId == 0 && mapId != 0)) {
                throw new IllegalArgumentException("scope");
            }
        }
    }

    public record Rule(Mode mode, Set<Integer> personalItems, Set<Integer> sharedItems) {
        public Rule {
            Objects.requireNonNull(mode);
            personalItems = checked(personalItems);
            sharedItems = checked(sharedItems);
            int count = personalItems.size() + sharedItems.size();
            if (count > MAX_EXCEPTIONS || (mode != Mode.MIXED && count != 0)
                    || !Collections.disjoint(personalItems, sharedItems)) {
                throw new IllegalArgumentException("exceptions");
            }
        }

        private static Set<Integer> checked(Set<Integer> items) {
            if (items.size() > MAX_EXCEPTIONS || items.stream().anyMatch(id -> id == null || id < 0 || id > MAX_ITEM)) {
                throw new IllegalArgumentException("itemId");
            }
            return Collections.unmodifiableSortedSet(new TreeSet<>(items));
        }

        public static Rule shared() {
            return new Rule(Mode.SHARED, Set.of(), Set.of());
        }

        public static Rule independent() {
            return new Rule(Mode.INDEPENDENT, Set.of(), Set.of());
        }

        public static Rule mixed(Set<Integer> personalItems, Set<Integer> sharedItems) {
            return new Rule(Mode.MIXED, personalItems, sharedItems);
        }

        public boolean sharedOnly() {
            return mode == Mode.SHARED;
        }

        public boolean personal(int itemId) {
            if (itemId < 0) return false;
            return switch (mode) {
                case SHARED -> false;
                case INDEPENDENT -> true;
                case MIXED -> personalItems.contains(itemId)
                        || (itemId != 0 && !ItemConstants.isEquipment(itemId) && !sharedItems.contains(itemId));
            };
        }
    }

    static void publish(Map<Scope, Rule> rules) {
        active = Map.copyOf(rules);
    }

    public static Rule resolve(int mobId, int mapId) {
        var rules = active;
        if (mobId > 0 && mobId <= 9_999_999) {
            if (mapId > 0 && mapId <= 999_999_999) {
                Rule exact = rules.get(new Scope(mobId, mapId));
                if (exact != null) return exact;
            }
            Rule boss = rules.get(new Scope(mobId, 0));
            if (boss != null) return boss;
        }
        return rules.getOrDefault(GLOBAL, DEFAULT);
    }
}
