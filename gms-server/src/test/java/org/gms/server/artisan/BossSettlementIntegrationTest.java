package org.gms.server.artisan;

import com.alibaba.fastjson2.JSON;
import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.manager.ServerManager;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.scripting.event.EventManager;
import org.gms.server.SoulBossDrops;
import org.gms.server.artisan.ArtisanBossHall.Route;
import org.gms.server.artisan.ArtisanLedger.Hunt;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.util.I18nUtil;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.ApplicationContext;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 运行实际战斗脚本、死亡回调、结算队列与材料账本。测试环境不读取 WZ 或连接数据库。 */
class BossSettlementIntegrationTest {
    private static final Path MODULE = Files.isDirectory(Path.of("scripts-zh-CN")) ? Path.of("") : Path.of("gms-server");

    private static void set(Object receiver, String name, Object value) throws Exception {
        var field = EventInstanceManager.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(receiver, value);
    }

    private static final class Store extends ArtisanStore {
        private final Map<Integer, ArtisanFlowTest.MemoryStore> accounts = new HashMap<>();
        Store() { super(null, null); }

        ArtisanFlowTest.MemoryStore account(int id) {
            return accounts.computeIfAbsent(id, ignored -> new ArtisanFlowTest.MemoryStore());
        }

        @Override public ArtisanLedger load(int account, int role, Instant at) {
            return account(account).load(account, role, at);
        }

        @Override public ArtisanPayouts.Receipt settle(ArtisanPayouts.Ticket ticket, int operator, String reason) {
            return account(ticket.accountId()).settle(ticket, operator, reason);
        }

        void select(int account, Hunt hunt) {
            var ledger = load(account, account, Instant.now());
            assertEquals(ArtisanLedger.Result.OK, ledger.select(hunt));
            int[] data = JSON.parseObject(ledger.account(), int[].class);
            data[ArtisanLedger.OFFSET + 3 * hunt.ordinal()] = hunt.pity - 1;
            account(account).account = JSON.toJSONString(data);
        }
    }

    @ParameterizedTest(name="{0} 通关回放")
    @EnumSource(Route.class)
    void replay(Route route, @TempDir Path root) throws Exception {
        var store = new Store();
        var beans = mock(ApplicationContext.class);
        var journal = new ArtisanPayouts(store, root);
        when(beans.getBean(ArtisanStore.class)).thenReturn(store);
        when(beans.getBean(ArtisanPayouts.class)).thenReturn(journal);
        try (var app = mockStatic(ServerManager.class); var config = mockStatic(GameConfig.class);
             var messages = mockStatic(I18nUtil.class);
             var js = Context.newBuilder("js").allowHostAccess(HostAccess.ALL)
                     .option("engine.WarnInterpreterOnly", "false").build()) {
            app.when(ServerManager::getApplicationContext).thenReturn(beans);
            var room = new Room(route, js);
            if (route.hunt != null) store.select(1, route.hunt);
            var leader = room.join(1);
            room.event.setLeader(leader);
            assertSame(leader, room.event.getLeader());
            var member = room.join(2);
            var left = room.join(3);
            room.join(4); // 在场未参战
            if (route.hunt != null) store.select(2, route.hunt); // 进入后改选，本场不能领取追货
            int body = route.mobs[0];
            // 先让整队参战十秒，避免模拟重连期间的类加载和文件系统延迟占满实测战斗时间。
            if (route.hunt != null) room.run.contribute(leader.getId(), System.nanoTime() - 10_000_000_000L);
            room.run.hit(leader, room.mapId, body, 10);
            room.run.hit(member, room.mapId, body, 12);
            room.run.hit(left, room.mapId, body, 8);
            room.leave(left);
            room.leave(member);
            var relog = room.join(2);
            room.event.unregisterPlayer(member); // 旧连接的延迟退出不能移除新角色对象
            assertTrue(room.event.getPlayers().contains(relog));
            room.run.hit(relog, room.mapId, body, 4);
            var late = room.join(5);
            room.run.hit(late, room.mapId, body, 4);
            room.fire(body, false);
            assertFalse(room.cleared(), "无击杀者的清图");
            for (String invalid : List.of("remaining=0", "wrongRoom=true", "disposed=true", "alive=true")) {
                js.eval("js", invalid);
                room.fire(body, true);
                assertFalse(room.cleared(), invalid);
                js.eval("js", "remaining=60000; wrongRoom=disposed=alive=false;");
            }
            if (route == Route.SCARGA) {
                room.fire(9420549, true);
                room.fire(9420549, true);
                assertFalse(room.cleared(), "联合战同一只重复死亡");
            }
            if (route == Route.BALROG_NORMAL) {
                js.eval("js", "afterSetup(eim)");
                assertEquals(8830000, js.eval("js", "fakeBody.getId()").asInt());
                assertEquals("8830002,8830006", js.eval("js", "spawns.join(',')").asString());
                room.fire(8830002, true);
                room.fire(8830002, true);
                assertEquals(0, js.eval("js", "released.length").asInt(), "同一只爪不能解封");
                js.eval("js", "releaseLeftClaw(eim)");
                room.fire(8830006, false);
                int revived = js.eval("js", "spawns[2]").asInt();
                assertEquals(8830001, revived);
                room.fire(revived, true);
                room.fire(revived, true);
                assertEquals("8830000", js.eval("js", "released.join(',')").asString(), "只解封一次");
                assertFalse(room.cleared(), "两爪不等于本体");
                room.leave(leader);
                assertNull(room.event.getLeader(), "队长离开后队员仍能完成战斗");
            }
            int chest = route == Route.PIERRE ? 8900103 : route == Route.CQ ? 8920106 : 0;
            if (chest != 0) {
                room.event.setIntProperty("bossPhase", 1);
                room.fire(body + 1, true);
                assertFalse(room.cleared());
                assertEquals(body, js.eval("js", "spawns[0]").asInt(), "变身后仍须击杀本体");
            }
            room.fire(body, true);
            assertTrue(room.cleared(), "有效击杀");
            room.fire(body, true);
            if (chest != 0) {
                room.fire(chest, true);
                assertEquals(1, js.eval("js", "spawns.filter(x=>x===" + chest + ").length").asInt());
            }
            verify(room.event, times(1)).setEventCleared();
            if (route == Route.BALROG_NORMAL) {
                assertEquals(0, js.eval("js", "victories.length").asInt());
                assertEquals(1, js.eval("js", "timers.length").asInt());
                assertEquals("spawnSealedBalrog", js.eval("js", "timers[0].method").asString());
                assertEquals(10000, js.eval("js", "timers[0].delay").asInt());
                js.eval("js", "spawnSealedBalrog(eim)");
                assertEquals(1, js.eval("js", "spawns.filter(x=>x===8830003).length").asInt());
                verify(leader, never()).awardQuestPoint(anyInt());
            } else {
                verify(leader, times(1)).awardQuestPoint(anyInt());
            }
            verify(relog, times(1)).awardQuestPoint(anyInt());
            verify(left, never()).awardQuestPoint(anyInt());
            verify(member, never()).awardQuestPoint(anyInt());
            boolean extra = route.hunt != null || route == Route.ZAKUM || route == Route.PINKBEAN;
            assertTrue(SoulBossDrops.forKill(leader, -1, body, List.of()).isEmpty());
            assertEquals(extra ? 3 : 0, SoulBossDrops.forKill(leader, room.mapId, body, List.of()).size());
            assertTrue(SoulBossDrops.forKill(leader, room.mapId, body, List.of()).isEmpty());
            if (route.hunt == null) {
                assertTrue(store.accounts.isEmpty());
                return;
            }
            Hunt hunt = route.hunt;
            var restored = new ArtisanPayouts(store, root);
            for (int i = 1; i <= 5; i++) {
                var state = store.load(i, i, Instant.now());
                assertEquals(i <= 2 ? 1 : 0, restored.audit(i, i, 10).size(), "角色 " + i);
                assertEquals(i <= 2 ? 30 : 0, state.activity());
                assertEquals(i == 1 ? 1 : 0, state.material(hunt));
                assertEquals(i == 1 ? 1 : 0, state.papers(hunt));
            }
            var ledger = store.load(1, 1, Instant.now());
            assertTrue(ledger.locked(hunt));
            assertEquals(ArtisanLedger.Result.LIMIT, ledger.select(hunt));
            var once = ledger.account();
            ArtisanWorkshop.clear(leader, hunt, Instant.now(), true);
            assertEquals(once, store.load(1, 1, Instant.now()).account(), "第二场同日不重复发放");
        }
    }

    private static final class Room {
        final EventInstanceManager event = mock(EventInstanceManager.class);
        final MapleMap map = mock(MapleMap.class);
        final ArtisanRun run;
        final int mapId;

        Room(Route route, Context js) throws Exception {
            run = new ArtisanRun(route.event);
            set(event, "scriptLock", new ReentrantLock());
            set(event, "propertyLock", new ReentrantLock());
            set(event, "deathCountLock", new Object());
            set(event, "mobs", new ArrayList<Monster>());
            set(event, "props", new Properties());
            set(event, "eventStarted", true);
            set(event, "artisanRun", run);
            set(event, "em", mock(EventManager.class));
            set(event, "readLock", new ReentrantLock());
            set(event, "writeLock", new ReentrantLock());
            set(event, "chars", new HashMap<Integer, Character>());
            set(event, "exclusiveItems", Set.of());
            doCallRealMethod().when(event).getPlayers();
            doCallRealMethod().when(event).getLeader();
            doCallRealMethod().when(event).setLeader(any(Character.class));
            doCallRealMethod().when(event).registerPlayer(any(Character.class), anyBoolean());
            doCallRealMethod().when(event).unregisterPlayer(any(Character.class));
            doCallRealMethod().when(event).setIntProperty(anyString(), anyInt());
            doCallRealMethod().when(event).setProperty(anyString(), anyInt());
            doCallRealMethod().when(event).setProperty(anyString(), anyString());
            doCallRealMethod().when(event).setProperty(anyString(), anyString(), anyBoolean());
            doCallRealMethod().when(event).getIntProperty(anyString());
            doCallRealMethod().when(event).monsterKilled(any(Monster.class), anyBoolean());
            doCallRealMethod().when(event).clearPQ();
            doCallRealMethod().when(event).setEventCleared();
            doCallRealMethod().when(event).recordPartyQuestCompletion();
            doCallRealMethod().when(event).isEventCleared();
            event.setIntProperty("battleReady", 1);
            var bindings = js.getBindings("js");
            bindings.putMember("host", event);
            bindings.putMember("expedition", route.type);
            bindings.putMember("routeCode", route.name());
            var host = Files.readString(MODULE.resolve("src/test/js/boss-settlement-host.cjs"));
            var source = Files.readString(MODULE.resolve("scripts-zh-CN/event/" + route.event + ".js"));
            js.eval("js", host + "\n" + source);
            mapId = route == Route.HORNTAIL ? 240060200 : js.eval("js", "entryMap").asInt();
            bindings.putMember("currentMap", mapId);
            when(map.getId()).thenReturn(mapId);
            when(map.getEventInstance()).thenReturn(event);
            doAnswer(inv -> {
                var args = (Object[]) inv.getRawArguments()[1];
                js.getBindings("js").getMember("dispatch").executeVoid(inv.getArgument(0, String.class),
                        args[0] instanceof Monster mob ? mob.getId() : 0, args[args.length-1] == Boolean.TRUE);
                return null;
            }).when(event).invokeScriptFunction(anyString(), any(Object[].class));
        }

        Character join(int id) {
            var player = mock(Character.class);
            when(player.getId()).thenReturn(id);
            when(player.getAccountId()).thenReturn(id);
            when(player.getAreaInfos()).thenReturn(new HashMap<>());
            when(player.isLoggedInWorld()).thenReturn(true);
            when(player.getMap()).thenReturn(map);
            var current = new AtomicReference<EventInstanceManager>();
            when(player.getEventInstance()).thenAnswer(call -> current.get());
            doAnswer(call -> {
                current.set(call.getArgument(0));
                return null;
            }).when(player).setEventInstance(nullable(EventInstanceManager.class));
            event.registerPlayer(player, false);
            assertSame(event, player.getEventInstance());
            return player;
        }

        void leave(Character member) {
            event.unregisterPlayer(member);
            assertNull(member.getEventInstance());
            when(member.isLoggedInWorld()).thenReturn(false);
        }

        void fire(int id, boolean killer) {
            var mob = mock(Monster.class);
            when(mob.getId()).thenReturn(id);
            when(mob.getMap()).thenReturn(map);
            event.monsterKilled(mob, killer);
        }

        boolean cleared() { return event.isEventCleared(); }
    }
}
