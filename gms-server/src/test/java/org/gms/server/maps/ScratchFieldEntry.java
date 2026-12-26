package org.gms.server.maps;

import com.mybatisflex.core.BaseMapper;
import com.mybatisflex.core.mybatis.FlexConfiguration;
import com.mybatisflex.core.mybatis.FlexSqlSessionFactoryBuilder;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.InventoryType;
import org.gms.dao.mapper.ArtisanValueMapper;
import org.gms.dao.mapper.CharactersMapper;
import org.gms.manager.ServerManager;
import org.gms.net.packet.InPacket;
import org.gms.net.server.PlayerBuffStorage;
import org.gms.net.server.PlayerStorage;
import org.gms.net.server.Server;
import org.gms.net.server.channel.Channel;
import org.gms.net.server.channel.handlers.PlayerLoggedinHandler;
import org.gms.net.server.world.World;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.server.ItemInformationProvider;
import org.gms.server.Storage;
import org.gms.server.TimerManager;
import org.gms.server.artisan.ArtisanPayouts;
import org.gms.server.artisan.ArtisanStore;
import org.gms.server.quest.Quest;
import org.gms.service.AccountService;
import org.gms.service.CharacterService;
import org.gms.service.NewYearCardService;
import org.gms.service.NoteService;
import org.gms.service.QuestService;
import org.gms.support.OfflineGameContext;
import org.gms.util.ThreadLocalUtil;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.awt.Point;
import java.lang.reflect.Field;
import java.sql.Connection;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 独立 JVM 中仅提供地图、世界和受控服务容器。角色从临时库经生产服务和频道处理器进入地图。 */
final class ScratchFieldEntry {
    private static ApplicationContext context;
    private static CharacterService characters;
    private static AccountService accounts;
    private static NoteService notes;
    private static QuestService quests;

    static final class Init implements BeforeAllCallback {
        @Override public void beforeAll(ExtensionContext extension) throws Exception {
            if (!Boolean.getBoolean("maple.login")) {
                new OfflineGameContext().beforeAll(extension);
                return;
            }
            OfflineGameContext.initialize(app -> {
                context = app;
                var history = new org.gms.dao.entity.GameConfigDO();
                history.setConfigType("server");
                history.setConfigSubType("Core");
                history.setConfigClazz("java.lang.Integer");
                history.setConfigCode("map_visited_size");
                history.setConfigValue("5");
                when(app.getBean(org.gms.service.ConfigService.class).loadGameConfigs()).thenReturn(List.of(history));
                characters = mock(CharacterService.class, withSettings().stubOnly().defaultAnswer(CALLS_REAL_METHODS));
                accounts = mock(AccountService.class, withSettings().stubOnly().defaultAnswer(CALLS_REAL_METHODS));
                notes = mock(NoteService.class, withSettings().stubOnly().defaultAnswer(CALLS_REAL_METHODS));
                quests = mock(QuestService.class, withSettings().stubOnly().defaultAnswer(CALLS_REAL_METHODS));
                when(app.getBean(CharacterService.class)).thenReturn(characters);
                when(app.getBean(AccountService.class)).thenReturn(accounts);
                when(app.getBean(NoteService.class)).thenReturn(notes);
                var cards = mock(NewYearCardService.class, withSettings().stubOnly().defaultAnswer(CALLS_REAL_METHODS));
                when(app.getBean(NewYearCardService.class)).thenReturn(cards);
                when(app.getBean(QuestService.class)).thenReturn(quests);
            });
        }
    }

    static void bindData(Connection db, PooledDataSource pool, int players) throws Exception {
        assertNull(ServerManager.getApplicationContext());
        MapleMapNetworkCombatTest.verifyInstance(db);
        String name = db.getCatalog();
        assertTrue(name.matches("bd_wire_[0-9a-f]{32}"));
        assertEquals(MapleMapNetworkCombatTest.scratchDataSource().getUrl().replace("/?", "/" + name + "?"), pool.getUrl());
        for (String file : List.of("V1.11.81__create_skilltints",
                "V1.11.69__create_coloring_prism_dye", "V1.9.6__add_characters_damage_skin", "V1.11.23__damage_skin_catalog_inventory", "V1.0.7__create_cooldowns", "V1.0.9__create_dueyi", "V1.0.11__create_famelog",
                "V1.0.26__create_newyear", "V1.0.27__create_notes", "V1.0.30__create_playerdiseases",
                "V1.1.2__create_extend_value", "V1.9.13__create_talent", "V1.11.32__vcore",
                "V1.11.33__arcane_force", "V1.11.41__arcane_force_level", "V1.11.44__vcore_initial_seed")) {
            var script = new ResourceDatabasePopulator(new ClassPathResource("db/migration/" + file + ".sql"));
            script.setCommentPrefixes("--", "#");
            script.populate(db);
        }
        try (var stmt = db.createStatement()) {
            var tint = new ClassPathResource("db/migration/V1.11.72__add_colorprism_tint_columns.sql");
            for (String alter : tint.getContentAsString(java.nio.charset.StandardCharsets.UTF_8).lines()
                    .map(String::strip).filter(line -> line.startsWith("ALTER TABLE ")).toList()) stmt.execute(alter);
            assertEquals(players, stmt.executeUpdate("""
                    UPDATE characters SET partySearch=0,map=100000000,level=150,job=222,gender=0,skincolor=0,hair=30000,
                    face=20000,hp=5000,mp=5000,maxhp=5000,maxmp=5000,dataString=CONCAT('field-',id)
                    """));
        }
        var config = new FlexConfiguration(new Environment("entry", new SpringManagedTransactionFactory(), pool));
        config.setMapUnderscoreToCamelCase(true);
        var session = new SqlSessionTemplate(new FlexSqlSessionFactoryBuilder().build(config));
        var extended = org.gms.dao.mapper.ExtendValueMapper.class;
        config.addMapper(extended);
        when(context.getBean(extended)).thenReturn(session.getMapper(extended));
        config.addMapper(ArtisanValueMapper.class);
        config.addMapper(CharactersMapper.class);
        var artisanStore = new ArtisanStore(session.getMapper(CharactersMapper.class), session.getMapper(ArtisanValueMapper.class));
        when(context.getBean(ArtisanPayouts.class)).thenReturn(mock(ArtisanPayouts.class, withSettings().stubOnly()));
        when(context.getBean(ArtisanStore.class)).thenReturn(artisanStore);
        for (var type : List.of(CharacterService.class, AccountService.class, QuestService.class, NoteService.class, NewYearCardService.class)) {
            var target = context.getBean(type);
            for (Field member : type.getDeclaredFields()) {
                Class<?> contract = member.getType();
                if (BaseMapper.class.isAssignableFrom(contract)) {
                    if (!config.hasMapper(contract)) config.addMapper(contract);
                    member.setAccessible(true);
                    member.set(target, session.getMapper(contract));
                } else if (contract == QuestService.class || contract == ApplicationContext.class) {
                    member.setAccessible(true);
                    member.set(target, contract == QuestService.class ? quests : context);
                }
            }
        }
    }

    private final MapleMapBroadcastFixture scene;
    private final PlayerStorage inWorld = new PlayerStorage();
    private final PlayerStorage inChannel = new PlayerStorage();
    private final AtomicInteger completed = new AtomicInteger();
    private final int players;
    private final PlayerLoggedinHandler handler;
    private final ItemInformationProvider items;
    private final TimerManager timers;
    private final DataProvider assets;
    private final EncryptedSkillScene skills;
    private final EncryptedSaveFixture extra;

    ScratchFieldEntry(Server server, World world, MapleMapBroadcastFixture scene, int players,
                      EncryptedSkillScene skills, EncryptedSaveFixture extra) throws Exception {
        this.scene = scene;
        this.players = players;
        this.skills = skills;
        this.extra = extra;
        try (var scope = mockStatic(ServerManager.class)) {
            scope.when(ServerManager::getApplicationContext).thenReturn(context);
            Class.forName(Channel.class.getName());
            Class.forName(MapManager.class.getName());
        }
        var channel = mock(Channel.class, withSettings().stubOnly());
        var maps = mock(MapManager.class, withSettings().stubOnly());
        var portal = mock(Portal.class, withSettings().stubOnly());
        when(portal.getPosition()).thenReturn(new Point(50, 40));
        scene.map.addPortal(portal);
        scene.map.setOnUserEnter("");
        scene.map.setOnFirstUserEnter("");
        when(maps.getMap(scene.map.getId())).thenReturn(scene.map);
        when(channel.getMapFactory()).thenReturn(maps);
        when(channel.getPlayerStorage()).thenReturn(inChannel);
        when(world.getPlayerStorage()).thenReturn(inWorld);
        when(world.getChannel(1)).thenReturn(channel);
        when(world.getExpRate()).thenReturn(1f);
        when(world.getDropRate()).thenReturn(1f);
        when(world.getMesoRate()).thenReturn(1f);
        when(world.multiBuddyFind(anyInt(), any(int[].class)))
                .thenReturn(new org.gms.net.server.channel.CharacterIdChannelPair[0]);
        doReturn(channel).when(server).getChannel(0, 1);
        doReturn(new PlayerBuffStorage()).when(server).getPlayerBuffStorage();
        doAnswer(call -> { inWorld.addPlayer(call.getArgument(0)); return null; }).when(world).addPlayer(any());
        doAnswer(call -> { inChannel.addPlayer(call.getArgument(0)); return null; }).when(channel).addPlayer(any());
        when(world.getAccountStorage(anyInt())).thenAnswer(call -> Storage.loadOrCreateFromDB(call.getArgument(0), 0));
        // 旧夹具只负责构造战斗模板。清空其在图登记，保留三只目标怪。
        for (var client : scene.clients) {
            var template = client.getPlayer();
            assertTrue(((Collection<?>) field(scene.map, "characters")).remove(template));
            assertSame(template, ((Map<?, ?>) field(scene.map, "mapobjects")).remove(template.getId()));
        }
        assertTrue(scene.map.getMapPlayers().isEmpty());
        items = mock(ItemInformationProvider.class, withSettings().stubOnly());
        timers = mock(TimerManager.class, withSettings().stubOnly());
        assets = mock(DataProvider.class, withSettings().stubOnly());
        var directory = mock(org.gms.provider.DataDirectoryEntry.class, withSettings().stubOnly());
        when(assets.getRoot()).thenReturn(directory);
        try (var app = mockStatic(ServerManager.class)) {
            app.when(ServerManager::getApplicationContext).thenReturn(context);
            handler = new PlayerLoggedinHandler(notes);
        }
    }

    private static Object field(Object object, String name) throws Exception {
        Field f = object.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(object);
    }

    void enter(Client peer, int id, InPacket input) throws Exception {
        var template = scene.clients[id - 1].getPlayer();
        try (var app = mockStatic(ServerManager.class);
             var templates = mockStatic(Quest.class);
             var timer = mockStatic(TimerManager.class);
             var data = mockStatic(DataProviderFactory.class);
             var provider = mockStatic(ItemInformationProvider.class)) {
            app.when(ServerManager::getApplicationContext).thenReturn(context);
            timer.when(TimerManager::getInstance).thenReturn(timers);
            data.when(() -> DataProviderFactory.getDataProvider(any())).thenReturn(assets);
            provider.when(ItemInformationProvider::getInstance).thenReturn(items);
            templates.when(() -> Quest.getInstance(anyInt())).thenAnswer(call -> {
                int qid = call.getArgument(0);
                var quest = mock(Quest.class, withSettings().stubOnly());
                when(quest.getId()).thenReturn((short) qid);
                return quest;
            });
            ThreadLocalUtil.setCurrentClient(peer);
            try {
                assertTrue(handler.validateState(peer));
                handler.handlePacket(input, peer);
            } finally {
                ThreadLocalUtil.removeCurrentClient();
            }
            assertEquals(0, input.available());
            Character player = peer.getPlayer();
            assertNotNull(player, "Field entry " + id);
            assertNotSame(template, player);
            assertEquals(id, player.getId());
            assertEquals(id, player.getAccountId());
            assertEquals("actor" + id, player.getName());
            assertEquals("field-" + id, field(player, "dataString"));
            assertSame(player, inWorld.getCharacterById(id));
            assertSame(player, inChannel.getCharacterById(id));
            assertSame(scene.map, player.getMap());
            assertSame(player, scene.map.getMapPlayers().get(id));
            assertTrue((long) field(player, "loginTime") > 0, "Incomplete login handler " + id);
            // 进图后注入战斗与存档压测的物品、任务和两种技能。始终使用从数据库加载的同一个角色。
            // 隔离库初始无任务及技能，登录生成的引导任务依赖资源目录。切换到固定的存档样本。
            player.getQuests().clear();
            player.getQuests().putAll(template.getQuests());
            player.getEditableSkills().clear();
            player.getAreaInfos().putAll(template.getAreaInfos());
            player.getKeymap().clear();
            player.getKeymap().putAll(template.getKeymap());
            player.getTrockMaps().set(0, scene.map.getId());
            MapleMapSustainedCombatTest.assign(player, "monsterBook", field(template, "monsterBook"));
            for (var type : List.of(InventoryType.EQUIP, InventoryType.USE)) {
                for (var item : template.getInventory(type).list()) player.getInventory(type).addItemFromDB(item);
            }
            scene.clients[id - 1] = new MapleMapBroadcastFixture.Sink(player);
            skills.prepareEntered(player);
            extra.attach(player, id);
        }
    }

    boolean last() throws Exception {
        if (completed.incrementAndGet() != players) return false;
        assertEquals(players, inWorld.getSize());
        assertEquals(players, inChannel.getSize());
        assertEquals(players, scene.map.getMapPlayers().size());
        assertEquals(players + 3, scene.map.getMapObjects().size());
        for (int index = players; index < scene.clients.length; index++) {
            var observer = scene.clients[index].getPlayer();
            @SuppressWarnings("unchecked")
            var audience = (Collection<Character>) field(scene.map, "characters");
            assertTrue(audience.add(observer));
        }
        var recipients = MapleMap.class.getDeclaredField("recipients");
        recipients.setAccessible(true);
        recipients.set(scene.map, null);
        return true;
    }
}
