-- S9 expedition equipment from TMS280 ms/data/MobReward/<dropperid>.json.
-- Exact monster IDs, permanent single equipment, no quest condition, base rates per million.
-- Collapse identical source pairs according to V1.11.43. Preserve existing (dropperid, itemid) settings.
-- No recipes, consumables, cross-difficulty copies or stat overrides.
INSERT IGNORE INTO `drop_data` (`dropperid`, `itemid`, `minimum_quantity`, `maximum_quantity`, `questid`, `chance`)
VALUES
    (8800002, 1012478, 1, 1, 0, 30000),
    (8800002, 1022231, 1, 1, 0, 30000),
    (8810018, 1032241, 1, 1, 0, 60000),
    (8810018, 1113149, 1, 1, 0, 60000),
    (8820001, 1022232, 1, 1, 0, 10000),
    (8820001, 1132272, 1, 1, 0, 50000),
    (8820001, 1162025, 1, 1, 0, 30000),
    (8860000, 1122150, 1, 1, 0, 30000),
    (8900103, 1003715, 1, 1, 0, 600000),
    (8910100, 1003716, 1, 1, 0, 600000),
    (8920106, 1003717, 1, 1, 0, 600000),
    (8930100, 1003718, 1, 1, 0, 600000);
