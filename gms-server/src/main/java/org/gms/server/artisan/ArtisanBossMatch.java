package org.gms.server.artisan;

import org.gms.client.BuffStat;
import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.net.server.channel.Channel;
import org.gms.net.server.world.Party;
import org.gms.server.TimerManager;
import org.gms.server.artisan.ArtisanBossHall.Route;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * 只撮合同频道、同目标的角色。每次合入一人，原队伍可继续招募。
 * 不创建远征、不处理传送、费用或奖励。确认后仍由原入口核验报名。
 * 队列锁仅保护预约与状态转换，地图、次数查询、原生组队与消息均在锁外执行。
 */
public final class ArtisanBossMatch {
    private static final ArtisanBossMatch LIVE = new ArtisanBossMatch(
            () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));
    private static final long WAIT_MS = 180_000;
    private static final long CONFIRM_MS = 30_000;
    private static final int PARTY_MAX = 6;
    private static final int PAIRED = 0, ENDED = 1, JOINED = 2, ACCEPTED = 3;

    private final LongSupplier clock;
    private final Map<Integer, Room> rooms = new LinkedHashMap<>();
    private final Map<Integer, Room> accounts = new HashMap<>();
    private int sequence;
    private boolean timerPending;

    ArtisanBossMatch(LongSupplier clock) {
        this.clock = clock;
    }

    private record Member(Character player, int account) {}
    private record Team(Character lead, Channel channel, Party party, List<Member> members,
                        String[] messages, boolean mayLead) {}
    private static final class Room {
        final int id;
        final Route route;
        final Team owner;
        final Team guest;
        final boolean auto;
        final long deadline;
        volatile Character accepted;
        volatile boolean committing;

        Room(int id, Route route, Team owner, Team guest, boolean auto, long deadline) {
            this.id = id;
            this.route = route;
            this.owner = owner;
            this.guest = guest;
            this.auto = auto;
            this.deadline = deadline;
        }

        boolean participant(Character p) {
            return owner.lead == p || (guest != null && guest.lead == p);
        }

        void notifyBoth(int message) {
            notifyLead(owner, message);
            if (guest != null) notifyLead(guest, message);
        }

        private static void notifyLead(Team t, int message) {
            // 通知使用各自 NPC 脚本提供的本地化文案，断线不影响结算。
            try {
                if (t.lead.isLoggedInWorld() && t.lead.getClient().isSessionActive())
                    t.lead.dropMessage(5, t.messages[message]);
            } catch (RuntimeException ignored) {
                // The original session may have closed after the snapshot.
            }
        }
    }

    /** 频道活动在占位前后各检查一次，建队中的角色也仍保留预约。 */
    public static boolean reserved(Character player) {
        return player != null && LIVE.held(player.getAccountId());
    }

    synchronized boolean held(int account) {
        return accounts.containsKey(account);
    }

    public static String request(Character p, String code, String mode, int target, String[] messages) {
        return LIVE.enter(p, code, mode, target, messages);
    }

    public static String confirm(Character p, int ticket) {
        return LIVE.accept(p, ticket);
    }

    public static String cancel(Character p, int ticket) {
        return LIVE.withdraw(p, ticket);
    }

    /** 仅处理第二次对话明确确认的当前队伍。离队沿用原生移交队长及组队搜索通知。 */
    public static boolean leave(Character p, int expectedParty) {
        if (p == null || p.getClient() == null || reserved(p)
                || !active(p, p.getClient().getChannelServer())) return false;
        Party party = p.getParty();
        if (party == null || party.getId() != expectedParty) return false;
        synchronized (party) {
            if (p.getParty() != party || reserved(p)) return false;
            var members = p.getPartyMembersOnline();
            if (!p.leaveParty()) return false;
            p.updatePartySearchAvailability(true);
            p.partyOperationUpdate(party, members);
            return true;
        }
    }

    /** 状态、首领、预约号、剩余秒数、队长、等级、已有队员数、申请人、等级、对方已确认。 */
    public static String[] status(Character p) {
        return LIVE.view(p);
    }

    public static String[][] browse(Character p, String code) {
        return LIVE.board(p, code);
    }

    private static boolean active(Character p, Channel channel) {
        if (p == null || p.getId() <= 0 || p.getAccountId() <= 0 || p.getClient() == null
                || p.getClient().getPlayer() != p || !p.getClient().isSessionActive()
                || !p.isLoggedInWorld() || !p.isAlive() || p.isChangingMaps()
                || p.getClient().getChannelServer() != channel || channel == null
                || channel.getPlayerStorage().getCharacterById(p.getId()) != p
                || p.getMapId() != 910001000 || p.getMap() == null || p.getMap().isEventMap()
                || p.getEventInstance() != null || p.channelActivity() != null || p.getTrade() != null
                || p.getPartyQuest() != null || p.getMonsterCarnival() != null || p.getAriantColiseum() != null)
            return false;
        var event = channel.getEvent();
        if (event != null && event.contains(p.getId())) return false;
        var matches = p.getWorldServer().getMatchCheckerCoordinator();
        return (matches == null || !matches.isMatchConfirmationActive(p.getId()))
                && channel.getExpeditions().stream().noneMatch(expedition -> expedition.contains(p));
    }

    private static Team snapshot(Character p, String[] messages, Route route) {
        if (p == null || p.getClient() == null || messages == null || messages.length != 4) return null;
        Channel channel = p.getClient().getChannelServer();
        if (!active(p, channel)) return null;
        Party party = p.getParty();
        List<Member> members = new ArrayList<>();
        members.add(new Member(p, p.getAccountId()));
        if (party != null) {
            if (party.getLeaderId() != p.getId()) return null;
            for (var slot : party.getMembers()) {
                if (slot.getId() == p.getId()) continue;
                Character ally = slot.getPlayer();
                if (ally == null || members.stream().anyMatch(m -> m.account == ally.getAccountId())) return null;
                members.add(new Member(ally, ally.getAccountId()));
            }
        }
        boolean canCreate = party != null || p.getLevel() >= 10 || GameConfig.getServerBoolean("use_party_for_starters");
        return new Team(p, channel, party, List.copyOf(members), messages.clone(), canCreate && hasLeaderItem(p, route));
    }

    private static boolean current(Team t, Party expected) {
        if (expected != null && (expected.getLeaderId() != t.lead.getId()
                || t.lead.getWorldServer().getParty(expected.getId()) != expected
                || expected.getMembers().size() != t.members.size())) return false;
        for (Member member : t.members) {
            var p = member.player;
            if (p.getParty() != expected || !active(p, t.channel) || member.account != p.getAccountId()) return false;
            if (expected != null) {
                var slot = expected.getMemberById(p.getId());
                if (slot == null || slot.getPlayer() != p || !slot.isOnline()) return false;
            }
        }
        return true;
    }

    private static boolean hasLeaderItem(Character p, Route route) {
        return switch (route) {
            case SCARGA -> p.haveItem(4032246);
            case LATANICA -> p.haveItem(4000381);
            default -> true;
        };
    }

    /** 报名前置只读检查。原脚本涉及的剧情分支不能被当作正式首领路线。 */
    static boolean gate(Character p, Route route, boolean leader) {
        if (ArtisanBossHall.destination(p, route.name()) <= 0 || leader && !hasLeaderItem(p, route)) return false;
        return switch (route) {
            case ZAKUM -> (p.getQuestStatus(100200) == 1 || p.getQuestStatus(100200) == 2)
                    && p.getQuestStatus(100201) == 2 && p.haveItem(4001017);
            case HORNTAIL -> p.haveItem(4001086) || p.getBuffSource(BuffStat.MORPH) == 2210003;
            case PAPULATUS -> !(p.getQuestStatus(6361) == 1 && p.haveItem(4031870))
                    && !(p.getQuestStatus(6361) == 2 && p.getQuestStatus(6363) != 2);
            case VONBON -> p.getQuestStatus(30009) != 1;
            case PIERRE -> p.getQuestStatus(30010) != 1;
            case CQ -> p.getQuestStatus(30011) != 1;
            case VELLUM -> p.getQuestStatus(30012) != 1;
            default -> true;
        };
    }

    private static boolean eligible(Team t, Route route, boolean leader) {
        if (!current(t, t.party) || t.members.size() >= PARTY_MAX) return false;
        if (leader && t.party == null && t.lead.getLevel() < 10 && !GameConfig.getServerBoolean("use_party_for_starters"))
            return false;
        for (Member m : t.members)
            if (!gate(m.player, route, leader && t.lead == m.player)) return false;
        return true;
    }

    private boolean stale(Room r) {
        if (clock.getAsLong() >= r.deadline) return true;
        try {
            return !current(r.owner, r.owner.party) || r.guest != null && !current(r.guest, null);
        } catch (RuntimeException offline) {
            return true;
        }
    }

    private synchronized List<Room> snapshotRooms() {
        return List.copyOf(rooms.values());
    }

    void sweep() {
        for (var room : snapshotRooms()) {
            if (!room.committing && stale(room) && remove(room, false)) room.notifyBoth(ENDED);
        }
    }

    // 在有预约时使用服务器既有定时器。最后一人离开后不再调度。
    private synchronized void arm() {
        if (this != LIVE || timerPending) return;
        TimerManager.getInstance().schedule(() -> {
            try {
                sweep();
            } finally {
                synchronized (this) {
                    timerPending = false;
                    if (!rooms.isEmpty()) arm();
                }
            }
        }, 2_000);
        timerPending = true;
    }

    private synchronized boolean remove(Room r, boolean commit) {
        if (r.committing != commit || !rooms.remove(r.id, r)) return false;
        for (Member member : r.owner.members) accounts.remove(member.account, r);
        if (r.guest != null) accounts.remove(r.guest.members.getFirst().account, r);
        return true;
    }

    private Room put(Route route, Team owner, Team guest, boolean auto) {
        do {
            sequence = sequence == Integer.MAX_VALUE ? 1 : sequence + 1;
        } while (rooms.containsKey(sequence));
        Room room = new Room(sequence, route, owner, guest, auto,
                clock.getAsLong() + (guest == null ? WAIT_MS : CONFIRM_MS));
        rooms.put(room.id, room);
        for (Member member : owner.members) accounts.put(member.account, room);
        if (guest != null) accounts.put(guest.members.getFirst().account, room);
        return room;
    }

    private static boolean open(Room r, Route route, Channel channel) {
        return r.route == route && r.owner.channel == channel && r.guest == null;
    }

    String enter(Character p, String code, String mode, int target, String[] messages) {
        Route route = Route.find(code);
        boolean manual = "JOIN".equals(mode), auto = "AUTO".equals(mode);
        if (route == null || (!manual && !auto && !"POST".equals(mode))) return "INVALID";
        sweep();
        Team applicant = snapshot(p, messages, route);
        if (applicant == null || (manual && applicant.party != null)) return "BUSY";
        // 单人自动匹配允许只做队员。无队长道具者不作为公开招募的队长。
        boolean mustLead = !manual && (!auto || applicant.party != null);
        if (mustLead && !applicant.mayLead || !eligible(applicant, route, mustLead)) return "GATE";
        Room created;
        synchronized (this) {
            for (Member m : applicant.members) if (accounts.containsKey(m.account)) return "BUSY";
            Room found = null;
            for (Room r : rooms.values()) {
                if (!open(r, route, applicant.channel) || r.deadline <= clock.getAsLong()) continue;
                if (manual ? r.id != target : !auto && !r.auto) continue;
                if (!r.owner.mayLead && (manual || !applicant.mayLead)) continue;
                if (!manual && !auto && r.owner.party != null) continue;
                if (applicant.party != null && (r.owner.party != null || !r.auto)) continue;
                found = r;
                break;
            }
            if (found == null && manual) return "STALE";
            arm();
            if (found == null) created = put(route, applicant, null, auto);
            else {
                remove(found, false);
                // 只有自动匹配的单人可以转为申请人。公开招募永远是队长。
                boolean reverse = mustLead || !found.owner.mayLead;
                created = reverse ? put(route, applicant, found.owner, false)
                        : put(route, found.owner, applicant, false);
            }
        }
        if (stale(created)) {
            if (remove(created, false)) created.notifyBoth(ENDED);
            return "BUSY";
        }
        if (created.guest == null) return "WAITING";
        created.notifyBoth(PAIRED);
        return "PAIRED";
    }

    String withdraw(Character p, int ticket) {
        Room r;
        synchronized (this) {
            r = rooms.get(ticket);
            if (r == null || !r.participant(p) || !remove(r, false)) return "STALE";
        }
        r.notifyBoth(ENDED);
        return "CANCELLED";
    }

    String accept(Character p, int ticket) {
        sweep();
        Room r;
        boolean last;
        synchronized (this) {
            r = rooms.get(ticket);
            if (r == null || r.guest == null || r.committing || !r.participant(p)
                    || clock.getAsLong() >= r.deadline) return "STALE";
            if (r.accepted == p) return "CONFIRMED";
            last = r.accepted != null;
            if (!last) r.accepted = p;
            else r.committing = true;
        }
        if (!last) {
            Room.notifyLead(p == r.owner.lead ? r.guest : r.owner, ACCEPTED);
            return "CONFIRMED";
        }
        boolean done = false;
        try {
            if (!eligible(r.owner, r.route, true) || !eligible(r.guest, r.route, false)) return "GATE";
            done = assemble(r);
            return done ? "JOINED" : "CHANGED";
        } finally {
            remove(r, true);
            r.notifyBoth(done ? JOINED : ENDED);
        }
    }

    private boolean assemble(Room room) {
        Team owner = room.owner;
        var leader = owner.lead;
        var guest = room.guest.lead;
        if (stale(room)) return false;
        if (owner.party == null) {
            try {
                if (!Party.createParty(leader, true)) return false;
            } catch (RuntimeException interrupted) {
                // 原生创建可能已对其他玩家发布。不能根据一次人数快照擅自解散真实队伍。
                return false;
            }
        }
        Party party = leader.getParty();
        if (party == null) return false;
        synchronized (party) {
            if ((owner.party != null && party != owner.party) || !current(owner, party) || !current(room.guest, null)
                    || clock.getAsLong() >= room.deadline) return false;
            var field = guest.getMap();
            try {
                if (!Party.joinParty(guest, party.getId(), true)) return false;
            } catch (RuntimeException interrupted) {
                // 原生实现先登记地图成员，再执行 World.JOIN 和后续通知。仅清理未入队的地图占位。
                if (guest.getParty() == null && party.getMemberById(guest.getId()) == null) {
                    field.removePartyMember(guest, party.getId());
                    return false;
                }
            }
            // 中途通知失败时以已发布的成员为准。解散/退出只由角色主动确认。
            var member = party.getMemberById(guest.getId());
            return guest.getParty() == party && leader.getParty() == party
                    && leader.getWorldServer().getParty(party.getId()) == party
                    && member != null && member.getPlayer() == guest
                    && party.getLeaderId() == leader.getId() && party.getMembers().size() <= PARTY_MAX;
        }
    }

    private static String[] describe(Room r, Character p, long now) {
        var host = r.owner.lead;
        var guest = r.guest == null ? null : r.guest.lead;
        String phase = r.committing ? "COMMIT" : guest == null ? !r.owner.mayLead ? "APPLY" : r.auto ? "AUTO" : "POST"
                : p == r.accepted ? "ACCEPTED" : "PAIR";
        return new String[]{phase, r.route.name(), Integer.toString(r.id),
                Long.toString(Math.max(0, r.deadline - now + 999) / 1000),
                host.getName(), Integer.toString(host.getLevel()), Integer.toString(r.owner.members.size()),
                guest == null ? "" : guest.getName(), guest == null ? "" : Integer.toString(guest.getLevel()),
                r.accepted != null && r.accepted != p ? "1" : "0"};
    }

    String[] view(Character p) {
        sweep();
        Room r;
        synchronized (this) {
            r = accounts.get(p.getAccountId());
        }
        return r != null && r.participant(p) ? describe(r, p, clock.getAsLong()) : new String[0];
    }

    String[][] board(Character p, String code) {
        Route route = Route.find(code);
        sweep();
        Channel channel = p.getClient().getChannelServer();
        if (!active(p, channel)) return new String[0][];
        return snapshotRooms().stream().filter(r -> open(r, route, channel) && r.owner.mayLead && r.owner.lead != p)
                .map(r -> describe(r, p, clock.getAsLong())).toArray(String[][]::new);
    }
}
