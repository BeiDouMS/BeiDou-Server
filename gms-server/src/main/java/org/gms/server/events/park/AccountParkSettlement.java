package org.gms.server.events.park;

import org.gms.client.Character;
import org.gms.constants.game.ExpTable;
import org.gms.server.maps.MapleMap;
import org.gms.util.RuntimePaths;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.gms.server.events.park.ParkCourse.*;

/** 197 party rules. Course 954050000 cannot be admitted without its distinct boss trigger. */
@Component
public final class AccountParkSettlement implements ParkSettlement {
    private final ParkLedger ledger;

    public AccountParkSettlement(DataSource db) {
        ledger = new ParkLedger(db);
    }

    @Override public boolean supports(int course) {
        return course == SECOND && ParkGifts.ready()
                && Files.isRegularFile(RuntimePaths.getScriptsHome().resolve("map/onFirstUserEnter/mpark_mobRegen.js"))
                && ledger.installed();
    }

    private static boolean template(int course, int stage, MapleMap map) {
        if (course != SECOND || stage < 0 || stage >= STAGES || map == null || map.getEventInstance() == null
                || map.getSummonState() || !"mpark_mobRegen".equals(map.getOnFirstUserEnter())
                || !"mPark_stageEff".equals(map.getOnUserEnter())) return false;
        int slot = map.getId() - course - stage * 100;
        return slot >= 0 && slot < SLOTS;
    }

    @Override public boolean waveReady(int course, int stage, MapleMap map) {
        if (!template(course, stage, map)) return false;
        Map<Integer, Integer> live = new HashMap<>();
        for (var mob : map.getAllMonsters()) {
            if (!mob.isAlive() || mob.getMap() != map) return false;
            live.merge(mob.getId(), 1, Integer::sum);
        }
        return live.equals(population(stage));
    }

    /** 954060000's six one-shot waves. Variants must produce the identical template. */
    static Map<Integer, Integer> population(int stage) {
        return switch (stage) {
            case 0 -> Map.of(9800179, 17);
            case 1 -> Map.of(9800179, 8, 9800180, 9);
            case 2 -> Map.of(9800181, 17);
            case 3 -> Map.of(9800182, 17);
            case 4 -> Map.of(9800183, 12, 9800184, 1);
            case 5 -> Map.of(9800185, 11, 9800186, 1);
            default -> throw new IllegalArgumentException();
        };
    }

    @Override public boolean waveCleared(int course, int stage, MapleMap map) {
        return template(course, stage, map) && map.getAllMonsters().isEmpty();
    }

    @Override public int completed(int account, LocalDate day) {
        try {
            return ledger.count(account, day);
        } catch (SQLException ex) {
            return -1;
        }
    }

    @Override public boolean pending(Character player) {
        try {
            return ledger.find(player.getAccountId(), player.getId()) != null;
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static ParkLedger.Member member(Character player) {
        int level = player.getLevel();
        long bonus = level < 275 || level >= 300 ? 0 : ExpTable.getExpNeededForLevel(level) / 5;
        return new ParkLedger.Member(player.getAccountId(), player.getId(), level, bonus);
    }

    @Override public boolean complete(Completion result) {
        if (result == null || result.dailyLimit() != DAILY || result.quantity() != BOX_COUNT
                || !today().equals(result.day()) || result.rewardItem() != box(result.day())
                || !MonsterPark.authorized(result) || !supports(result.course())) return false;
        var players = result.roster().stream().map(AccountParkSettlement::member).toList();
        try {
            return ledger.record(result.runId(), result.course(), result.day(), players,
                    () -> today().equals(result.day()) && MonsterPark.authorized(result)
                            && players.equals(result.roster().stream().map(AccountParkSettlement::member).toList()));
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Override public String claim(Character player, UUID expectedRun) {
        synchronized (player) {
            if (!ParkDelivery.lobby(player)) return "PARTY";
            try {
                var ticket = ledger.find(player.getAccountId(), player.getId());
                if (ticket == null || expectedRun != null && !expectedRun.equals(ticket.run())) return "NONE";
                if (!ticket.valid() || !ParkGifts.ready(ticket.item())) return "BOX";
                return ParkDelivery.deliver(player, ticket);
            } catch (SQLException ex) {
                return "UNAVAILABLE";
            }
        }
    }
}
