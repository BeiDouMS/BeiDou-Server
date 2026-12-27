package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.server.expeditions.ExpeditionType;
import org.gms.service.BossDropPolicy.Rule;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** 各战场实例各持一份。战后宝箱使用本体击杀时的规则和贡献者，只抽自己的掉落表。 */
final class BossRewardChest {
    private final ExpeditionType type;
    private final int chest;
    private EventInstanceManager source;
    private Snapshot pending;

    private BossRewardChest(ExpeditionType type, int chest) {
        this.type = type;
        this.chest = chest;
    }

    static BossRewardChest forMap(int map) {
        if (map == ExpeditionType.BALROG_NORMAL.getBattleMap()) return new BossRewardChest(ExpeditionType.BALROG_NORMAL, 8830003);
        if (map == ExpeditionType.BALROG_EASY.getBattleMap()) return new BossRewardChest(ExpeditionType.BALROG_EASY, 8830010);
        if (map == ExpeditionType.PIERRE.getBattleMap()) return new BossRewardChest(ExpeditionType.PIERRE, 8900103);
        if (map == ExpeditionType.CQ.getBattleMap()) return new BossRewardChest(ExpeditionType.CQ, 8920106);
        return null;
    }

    boolean matches(EventInstanceManager event, int id) {
        return (id == type.getFinalMob() || id == chest) && sameBattle(event);
    }

    // 这两个战场的换装怪沿用本体血量。提前击倒只让脚本恢复 1 HP 的本体。
    boolean isIntermediate(EventInstanceManager event, int id) {
        boolean form = switch (type) {
            case PIERRE -> id == 8900101 || id == 8900102;
            case CQ -> id >= 8920101 && id <= 8920103;
            default -> false;
        };
        return form && sameBattle(event);
    }

    private boolean sameBattle(EventInstanceManager event) {
        if (event == null) return false;
        var manager = event.getEm();
        return manager != null && type.battleScript().equals(manager.getName());
    }

    boolean isChest(int id) {
        return id == chest;
    }

    record Snapshot(Rule rule, Set<Integer> contributors) {}

    synchronized boolean capture(EventInstanceManager event, Rule rule, List<Character> players) {
        if (source == event || event.isEventDisposed() || event.isEventCleared() || event.getTimeLeft() <= 0) return false;
        source = event;
        pending = new Snapshot(rule, players.stream().map(Character::getId).collect(Collectors.toUnmodifiableSet()));
        return true;
    }

    synchronized Snapshot consume(EventInstanceManager event) {
        if (event != source || pending == null || event.isEventDisposed() || !event.isEventCleared()) return null;
        Snapshot saved = pending;
        pending = null;
        return saved;
    }
}
