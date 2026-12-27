package org.gms.server.maps;

/**
 * Only the audited Formosa spawn tables use these edition-specific aliases.
 * Resolve before spawning so movement, revives, kill credit and loot all use
 * one real 083 monster ID. Never rewrite quest targets, DB spawns or NPCs.
 */
final class NightMarketLife {
    private NightMarketLife() {}

    static int localId(int map, String type, int id) {
        if (!"m".equals(type)) return id;
        return switch (map) {
            case 740010000, 740010100, 740010200, 740010201, 740010202, 740010203, 740010300, 740010400 ->
                    id >= 9410780 && id <= 9410784 ? id - 780 : id;
            case 741000100, 741000101, 741000102, 741000103 -> switch (id) {
                case 9410016 -> 2230109; // Bubble fish
                case 9410017 -> 2230107; // Horned fish
                case 9410018 -> 4230200; // Puffer
                case 9410019 -> 2230106; // Golden seahorse
                case 9410020 -> 3230405; // Seal
                default -> id;
            };
            case 741010000, 741010100, 741010200, 741010300, 741020000, 741020100 ->
                    id >= 9410785 && id <= 9410793 ? id - 780 : id;
            case 741020110 -> id == 9410794 ? 9410014 : id; // Stall revives into 9410015.
            default -> id;
        };
    }
}
