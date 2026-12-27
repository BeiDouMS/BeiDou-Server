package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.constants.id.MobId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.server.SoulBossDrops;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterDropEntry;
import org.gms.server.life.MonsterGlobalDropEntry;
import org.gms.service.BossDropPolicy;
import org.gms.service.BossDropPolicy.Rule;
import org.gms.util.Randomizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 每次死亡使用一份配置和掉落表快照，公共池一次，独立池按角色分别计算数量和概率。 */
final class BossLootDistribution {
    private BossLootDistribution() {}

    record Pool(Character owner, List<MonsterDropEntry> local, List<MonsterGlobalDropEntry> global) {
        Pool(Character owner) {
            this(owner, new ArrayList<>(), new ArrayList<>());
        }
    }

    record Plan(Pool shared, List<Pool> personal) {}

    record Allocation(Rule rule, List<Character> players) {}

    /** null 表示中间形态、战场重复回调或尚未通关的宝箱，不能退回共享路径。 */
    static Allocation resolve(MapleMap field, Monster mob, Character owner, BossRewardChest chest) {
        EventInstanceManager event = field.getEventInstance();
        // MapleMap 先结算掉落，再通知脚本记录换装伤害。此处不抽表，不抢占本体的通关快照。
        if (chest != null && chest.isIntermediate(event, mob.getId())) return null;
        boolean linked = chest != null && chest.matches(event, mob.getId());
        if (linked && chest.isChest(mob.getId())) {
            var saved = chest.consume(event);
            if (saved == null) return null;
            List<Character> players = field.getMapPlayers().values().stream()
                    .filter(chr -> saved.contributors().contains(chr.getId()) && present(chr, field, event)).toList();
            return new Allocation(saved.rule(), players);
        }
        if (!linked && (!mob.isBoss() || mob.isFake() || mob.getStats().isFriendly() || MobId.isDeadHorntailPart(mob.getId()))) {
            return new Allocation(Rule.shared(), List.of());
        }
        Rule rule = BossDropPolicy.resolve(mob.getId(), field.getId());
        List<Character> players = rule.sharedOnly() ? List.of() : contributors(field, mob, owner);
        if (linked && !chest.capture(event, rule, players)) return null;
        return new Allocation(rule, players);
    }

    private static boolean present(Character chr, MapleMap field, EventInstanceManager event) {
        return chr.getMap() == field && chr.isLoggedInWorld() && !chr.isChangingMaps()
                && (event == null || (chr.getEventInstance() == event && event.getPlayerById(chr.getId()) == chr));
    }

    static List<Character> contributors(MapleMap field, Monster mob, Character owner) {
        EventInstanceManager event = field.getEventInstance();
        Map<Integer, Long> damage = event == null
                ? mob.getTakenDamageSnapshot() : event.bossDropContributions(mob);
        // 龙王各部位伤害由本体联动登记。仅联动结算且缺失全表时沿用结算角色。
        boolean linkedKill = damage.isEmpty() && mob.getId() == MobId.HORNTAIL && field.isHorntailDefeated();
        List<Character> result = new ArrayList<>();
        for (Character chr : field.getMapPlayers().values()) {
            if (damage.getOrDefault(chr.getId(), 0L) <= 0 && !(linkedKill && chr == owner)) continue;
            if (present(chr, field, event)) result.add(chr);
        }
        return result;
    }

    static Plan plan(Rule rule, int mapId, int bossId, Character owner, List<Character> players,
                     List<MonsterDropEntry> original, List<MonsterGlobalDropEntry> global,
                     boolean relevantOnly, boolean multipleEquipment) {
        Pool shared = new Pool(owner);
        List<Pool> personal = new ArrayList<>();
        boolean ownerParticipated = players.contains(owner);
        List<MonsterDropEntry> ownerEntries = SoulBossDrops.forKill(owner, mapId, bossId, original,
                id -> ownerParticipated || !rule.personal(id));
        boolean hasLocal = !ownerEntries.isEmpty();
        for (MonsterDropEntry entry : ownerEntries) {
            if (rule.personal(entry.itemId)) continue;
            if (relevantOnly && entry.questid > 0
                    && players.stream().noneMatch(chr -> chr.needQuestItem(entry.questid, entry.itemId))) continue;
            add(shared, entry, multipleEquipment);
        }
        for (MonsterGlobalDropEntry entry : global) {
            if (!rule.personal(entry.itemId)) shared.global().add(entry);
        }
        for (Character chr : players) {
            Pool pool = new Pool(chr);
            List<MonsterDropEntry> entries = chr == owner ? ownerEntries
                    : SoulBossDrops.forKill(chr, mapId, bossId, original, rule::personal);
            hasLocal |= !entries.isEmpty();
            for (MonsterDropEntry entry : entries) {
                if (rule.personal(entry.itemId) && (entry.questid <= 0 || chr.needQuestItem(entry.questid, entry.itemId))) {
                    add(pool, entry, multipleEquipment);
                }
            }
            for (MonsterGlobalDropEntry entry : global) {
                if (rule.personal(entry.itemId) && (entry.questid <= 0 || chr.needQuestItem(entry.questid, entry.itemId))) {
                    pool.global().add(entry);
                }
            }
            if (!pool.local().isEmpty() || !pool.global().isEmpty()) personal.add(pool);
        }
        // 保持原链路的空本地表不触发全局掉落，不能误伤被分到另一个池子的全局项。
        if (!hasLocal) {
            shared.global().clear();
            personal.clear();
        }
        return new Plan(shared, personal);
    }

    private static void add(Pool pool, MonsterDropEntry entry, boolean multipleEquipment) {
        int quantity = multipleEquipment && entry.Maximum > 1 && ItemConstants.isEquipment(entry.itemId)
                ? Randomizer.rand(entry.Minimum, entry.Maximum) : 1;
        for (int i = 0; i < Math.max(1, quantity); i++) pool.local().add(entry);
    }
}
