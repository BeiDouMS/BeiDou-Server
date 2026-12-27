package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.client.inventory.Item;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.scripting.event.EventManager;
import org.gms.scripting.npc.NPCConversationManager;
import org.gms.server.life.LifeFactory;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterInformationProvider;
import org.gms.util.I18nUtil;

import java.util.concurrent.atomic.AtomicInteger;

/** The one-shot quest field and the public rematch have different spawn schedules. */
public final class NightMarketTrial {
    private static final int STREET = 741020100, TRIAL = 741020101, REMATCH = 741020102;
    private static final int QUEST = 8626, NECKLACE = 4031354, STALL = 9410014, FINAL = 9410015;
    private static final int GUIDE = 9330028, EXIT = 9330032;
    private static final String EVENT = "NightMarketTrial";
    private static final String PHASE = "nightMarketPhase";
    private static final long LIMIT = 15 * 60 * 1000L;

    private NightMarketTrial() {}

    private static boolean atGate(Character p) {
        MapleMap map = p.getMap();
        return map != null && map.getId() == STREET && p.getMapId() == STREET
                && map.containsNPC(GUIDE) && p.getLevel() >= 30 && TownTravelDialog.available(p, map);
    }

    private static boolean owns(EventInstanceManager run, Character p) {
        return run != null && p != null && p.getEventInstance() == run && run.getLeader() == p
                && run.getObjectProperty(PHASE) instanceof AtomicInteger;
    }

    /** Called twice: once to quote the destination and again at confirmation. */
    public static int offer(NPCConversationManager cm) {
        Character p = cm.getPlayer();
        if (cm.getNpc() == EXIT) {
            int from = p.getMapId();
            if (from != TRIAL && from != REMATCH && from != 741020110) return 0;
            if (!p.isLoggedInWorld() || !p.isAlive() || p.isChangingMaps() || p.getTrade() != null
                    || p.channelActivity() != null || p.getMap().getId() != from || !p.getMap().containsNPC(EXIT)) return 0;
            if (p.getEventInstance() != null && !owns(p.getEventInstance(), p)) return 0;
            return STREET;
        }
        if (cm.getNpc() != GUIDE || !atGate(p)) return 0;
        return switch (p.getQuestStatus(QUEST)) {
            case 1 -> p.getItemQuantity(NECKLACE, false) > 0 ? 0 : TRIAL;
            case 2 -> REMATCH;
            default -> 0;
        };
    }

    public static void present(NPCConversationManager cm, int offer) {
        String key = switch (offer) {
            case TRIAL -> "trial";
            case REMATCH -> "rematch";
            case STREET -> "exit";
            default -> "condition";
        };
        String text = I18nUtil.getMessage("NightMarket." + key);
        if (offer == 0) {
            cm.sendOk(text);
            cm.dispose();
        } else cm.sendYesNo(text);
    }

    public static void confirm(NPCConversationManager cm, int quoted) {
        if (quoted == 0 || offer(cm) != quoted) {
            cm.dispose();
            return;
        }
        Character p = cm.getPlayer();
        boolean ok = false;
        try {
            if (quoted == STREET) {
                if (p.getEventInstance() != null) finish(p.getEventInstance(), p, true);
                else move(p, STREET);
                ok = p.getMapId() == STREET;
            } else if (quoted == REMATCH) {
                if (LifeFactory.getMonster(FINAL) != null && LifeFactory.getMonster(STALL) != null) {
                    move(p, REMATCH);
                    ok = p.getMapId() == REMATCH;
                }
            } else {
                EventManager em = cm.getEventManager(EVENT);
                if (em != null && EVENT.equals(em.getName()) && LifeFactory.getMonster(FINAL) != null && atGate(p)
                        && p.getQuestStatus(QUEST) == 1 && em.startInstance(p)) {
                    ok = p.getMapId() == TRIAL && owns(p.getEventInstance(), p);
                }
            }
            if (!ok) cm.sendOk(I18nUtil.getMessage("NightMarket.unavailable"));
        } finally {
            cm.dispose();
        }
    }

    private static void move(Character p, int target) {
        MapleMap to = FieldPassage.destination(p, target);
        if (to == null || to.getEventInstance() != null || p.getEventInstance() != null
                || p.isChangingMaps() || p.getTrade() != null || p.channelActivity() != null
                || !p.isAlive() || !p.isLoggedInWorld() || (target == STREET
                && (p.getMapId() != TRIAL && p.getMapId() != REMATCH && p.getMapId() != 741020110))) return;
        Portal spawn = to.getPortal(0);
        if (FieldPassage.usable(spawn) && spawn.getType() == 0 && "sp".equals(spawn.getName())
                && (target == STREET ? to.containsNPC(GUIDE) : atGate(p)
                && p.getQuestStatus(QUEST) == 2 && to.containsNPC(EXIT))) p.changeMap(to, spawn);
    }

    public static void enter(EventInstanceManager run, Character p) {
        if (run.getLeader() != p || p.getEventInstance() != run || run.getObjectProperty(PHASE) != null) return;
        run.setObjectProperty(PHASE, new AtomicInteger());
        try {
            if (p.getMapId() != STREET || p.getQuestStatus(QUEST) != 1 || !p.isAlive()
                    || !p.isLoggedInWorld() || p.getLevel() < 30 || !p.getMap().containsNPC(GUIDE)
                    || p.getTrade() != null || p.channelActivity() != null || p.isChangingMaps()
                    || p.getItemQuantity(NECKLACE, false) != 0) return;
            MapleMap instance = run.getMapInstance(TRIAL);
            if (instance == null || instance.getId() != TRIAL || instance.getEventInstance() != run
                    || !instance.containsNPC(EXIT) || instance.countMonster(STALL) != 1) return;
            Portal spawn = instance.getPortal(0);
            if (FieldPassage.usable(spawn) && spawn.getType() == 0 && "sp".equals(spawn.getName())) {
                p.changeMap(instance, spawn);
            }
        } finally {
            if (p.getMapId() != TRIAL || p.getMap().getEventInstance() != run) {
                run.unregisterPlayer(p);
            }
        }
    }

    public static void started(EventInstanceManager run) {
        Character p = run.getLeader();
        if (!owns(run, p) || p.getMapId() != TRIAL) {
            run.dispose();
            return;
        }
        run.startEventTimer(LIMIT);
    }

    public static void killed(Monster mob, EventInstanceManager run, boolean byPlayer) {
        Character owner = run.getLeader();
        if (!byPlayer || !owns(run, owner) || run.getTimeLeft() <= 0 || owner.getMapId() != TRIAL
                || mob.getMap() != owner.getMap() || mob.getMap().getEventInstance() != run
                || !owner.isAlive() || owner.getQuestStatus(QUEST) != 1) return;
        if (!(run.getObjectProperty(PHASE) instanceof AtomicInteger phase)) return;
        if (mob.getId() == STALL) {
            phase.compareAndSet(0, 1);
        } else if (mob.getId() == FINAL && !mob.dropsDisabled() && phase.compareAndSet(1, 2)
                && owner.getItemQuantity(NECKLACE, false) == 0) {
            // Keep configured drops authoritative. The quest fallback never adds equipment, money or XP.
            MapleMap room = mob.getMap();
            if (!room.dropsEnabled() || FieldLimit.DROP_LIMIT.check(room.getFieldLimit())
                    || room.getDroppedItemsCountById(NECKLACE) != 0
                    || !MonsterInformationProvider.getInstance().hasNoDropSource(TRIAL, NECKLACE, STALL, FINAL)
                    || phase.get() != 2 || !owns(run, owner) || owner.getMap() != room
                    || run.getTimeLeft() <= 0 || owner.getQuestStatus(QUEST) != 1) return;
            room.spawnItemDrop(mob, owner, new Item(NECKLACE, (short) 0, (short) 1),
                    mob.getPosition(), false, false);
        }
    }

    /** EventInstanceManager.exitPlayer has already removed membership. */
    public static void detached(EventInstanceManager run, Character p) {
        if (p == null || p.getId() != run.getLeaderId() || p.getEventInstance() != null
                || !(run.getObjectProperty(PHASE) instanceof AtomicInteger phase) || phase.getAndSet(-1) < 0) return;
        try {
            if (p.getMapId() == TRIAL && p.getMap().getEventInstance() == run && p.isLoggedInWorld()) {
                if (p.isAlive()) p.changeMap(STREET, 0);
                else p.respawn(STREET);
            }
        } finally {
            run.dispose();
        }
    }

    public static void finish(EventInstanceManager run, Character p, boolean warp) {
        if (!owns(run, p)) return;
        if (!(run.getObjectProperty(PHASE) instanceof AtomicInteger phase) || phase.getAndSet(-1) < 0) return;
        try {
            run.unregisterPlayer(p);
            if (warp && p.getMapId() == TRIAL && p.isLoggedInWorld()) {
                if (p.isAlive()) p.changeMap(STREET, 0);
                else p.respawn(STREET);
            }
        } finally {
            run.dispose();
        }
    }
}
