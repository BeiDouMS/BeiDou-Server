/*
This file is part of the OdinMS Maple Story Server
Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
Matthias Butz <matze@odinms.de>
Jan Christian Meyer <vimes@odinms.de>

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU Affero General Public License as
published by the Free Software Foundation version 3 as published by
the Free Software Foundation. You may not use, modify or distribute
this program under any other version of the GNU Affero General Public
License.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU Affero General Public License for more details.

You should have received a copy of the GNU Affero General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.gms.client;

import org.gms.net.server.services.task.world.CharacterSaveService;
import org.gms.net.server.coordinator.session.SessionCoordinator.AccountSession;
import org.gms.exception.BizException;
import org.gms.exception.BizExceptionEnum;
import java.util.concurrent.CompletableFuture;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicBoolean;


import lombok.Getter;
import org.gms.client.inventory.InventoryType;
import org.gms.config.GameConfig;
import org.gms.constants.game.GameConstants;
import org.gms.constants.id.MapId;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.timeout.IdleStateEvent;
import org.gms.net.PacketHandler;
import org.gms.net.PacketProcessor;
import org.gms.net.netty.InvalidPacketHeaderException;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.net.packet.logging.LoggingUtil;
import org.gms.net.packet.logging.MonitoredChrLogger;
import org.gms.net.server.Server;
import org.gms.net.server.channel.Channel;
import org.gms.net.server.coordinator.login.LoginBypassCoordinator;
import org.gms.net.server.coordinator.session.Hwid;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.net.server.coordinator.session.SessionCoordinator.AntiMulticlientResult;
import org.gms.net.server.guild.Guild;
import org.gms.net.server.guild.GuildCharacter;
import org.gms.net.server.guild.GuildPackets;
import org.gms.net.server.world.MessengerCharacter;
import org.gms.net.server.world.Party;
import org.gms.net.server.world.PartyCharacter;
import org.gms.net.server.world.PartyOperation;
import org.gms.net.server.world.World;
import org.gms.server.SystemRescue;
import org.gms.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.scripting.AbstractPlayerInteraction;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.scripting.event.EventManager;
import org.gms.scripting.npc.NPCConversationManager;
import org.gms.scripting.npc.NPCScriptManager;
import org.gms.scripting.quest.QuestActionManager;
import org.gms.scripting.quest.QuestScriptManager;
import org.gms.server.MapleLeafLogger;
import org.gms.server.ThreadManager;
import org.gms.server.TimerManager;
import org.gms.server.life.Monster;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.MiniDungeonInfo;

import javax.script.ScriptEngine;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import static java.util.concurrent.TimeUnit.SECONDS;

public class Client extends ChannelInboundHandlerAdapter {
    private static final Logger log = LoggerFactory.getLogger(Client.class);

    public static final int INITIAL_FIELD_KEY = 1;

    public static final int LOGIN_NOTLOGGEDIN = 0;
    public static final int LOGIN_SERVER_TRANSITION = 1;
    public static final int LOGIN_LOGGEDIN = 2;

    private final Type type;
    private static final AtomicLong LAST_LOGIN_TIME = new AtomicLong();
    private final long loginTime = LAST_LOGIN_TIME.updateAndGet(previous -> Math.max(System.currentTimeMillis(), previous + 1));
    private volatile CharacterSaveService.Session characterSaveSession;
    private volatile boolean inMemoryTransition;
    private final long sessionId;
    private final PacketProcessor packetProcessor;

    private Hwid hwid;
    private String remoteAddress;
    private volatile boolean inTransition;

    private io.netty.channel.Channel ioChannel;
    private Character player;
    private final Object fieldMovementLock = new Object();
    private int fieldMovementGeneration = INITIAL_FIELD_KEY;
    private boolean fieldMovementReady = true;
    private int channel = 1;
    private int accId = -4;
    private boolean loggedIn = false;
    private boolean serverTransition = false;
    private Calendar birthday = null;
    private String accountName = null;
    private int world;
    private volatile long lastPong;
    private int gmlevel;
    private Set<String> macs = new HashSet<>();
    private Map<String, ScriptEngine> engines = new HashMap<>();
    private byte characterSlots = 3;
    private byte loginattempt = 0;
    private String pin = "";
    private int pinattempt = 0;
    private String pic = "";
    private int picattempt = 0;
    private byte csattempt = 0;
    private byte gender = -1;
    private volatile boolean disconnecting = false;
    private static final Set<Client> pendingDisconnects = ConcurrentHashMap.newKeySet();
    private static final ScheduledExecutorService DISCONNECT_RETRIES = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("disconnect-save-retry").factory());
    private final AtomicBoolean disconnectPersistenceAttempting = new AtomicBoolean();
    private final AtomicBoolean disconnectPersistenceRetryScheduled = new AtomicBoolean();
    private enum DisconnectPersistencePhase { NONE, CHARACTER_PENDING, RELEASE_PENDING, ACCOUNT_PENDING, COMPLETE }
    private volatile DisconnectPersistencePhase disconnectPersistencePhase = DisconnectPersistencePhase.NONE;
    private volatile Character disconnectingCharacter;
    private final CompletableFuture<Void> disconnectCleanupFinished = new CompletableFuture<>();
    private final CompletableFuture<Void> disconnectPersistenceFinished = new CompletableFuture<>();
    private long disconnectRetryDelay = 1_000L;

    private final Semaphore actionsSemaphore = new Semaphore(7);
    private final Lock lock = new ReentrantLock(true);
    private final Lock encoderLock = new ReentrantLock(true);
    private final Lock announcerLock = new ReentrantLock(true);
    // thanks Masterrulax & try2hack for pointing out a bottleneck issue with shared locks, shavit for noticing an opportunity for improvement
    private Calendar tempBanCalendar;
    private int votePoints;
    private int voteTime = -1;
    private int visibleWorlds;
    private long lastNpcClick;
    private long lastPacket = System.currentTimeMillis();
    private int lang = 0;
    // 提供公共方法来获取 sysRescue
    @Getter
    private static SystemRescue sysRescue;

    public enum Type {
        LOGIN,
        CHANNEL
    }

    public Client(Type type, long sessionId, String remoteAddress, PacketProcessor packetProcessor, int world, int channel) {
        this.type = type;
        this.sessionId = sessionId;
        this.remoteAddress = remoteAddress;
        this.packetProcessor = packetProcessor;
        this.world = world;
        this.channel = channel;
    }

    public static Client createLoginClient(long sessionId, String remoteAddress, PacketProcessor packetProcessor,
                                           int world, int channel) {
        return new Client(Type.LOGIN, sessionId, remoteAddress, packetProcessor, world, channel);
    }

    public static Client createChannelClient(long sessionId, String remoteAddress, PacketProcessor packetProcessor,
                                             int world, int channel) {
        return new Client(Type.CHANNEL, sessionId, remoteAddress, packetProcessor, world, channel);
    }

    public static Client createMock() {
        return new Client(null, -1, null, null, -123, -123);
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        final io.netty.channel.Channel channel = ctx.channel();
        if (!Server.getInstance().isOnline()) {
            channel.close();
            return;
        }

        this.remoteAddress = getRemoteAddress(channel);
        this.ioChannel = channel;
    }

    private static String getRemoteAddress(io.netty.channel.Channel channel) {
        String remoteAddress = "null";
        try {
            remoteAddress = ((InetSocketAddress) channel.remoteAddress()).getAddress().getHostAddress();
        } catch (NullPointerException npe) {
            log.warn(I18nUtil.getLogMessage("Client.getRemoteAddress.warn1"), npe);
        }

        return remoteAddress;
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        if (disconnecting || inTransition || (characterSaveSession != null
                && CharacterSaveService.getInstance().isClosing(characterSaveSession))) return;
        if (!(msg instanceof InPacket packet)) {
            log.warn(I18nUtil.getLogMessage("Client.channelRead.warn1"), msg);
            return;
        }

        short opcode = packet.readShort();
        final PacketHandler handler = packetProcessor.getHandler(opcode);

        if (GameConfig.getServerBoolean("use_debug_show_rcvd_packet") && !LoggingUtil.isIgnoredRecvPacket(opcode)) {
            log.info(I18nUtil.getLogMessage("Client.channelRead.info1"), String.format("0x%02X", opcode),packet);
        }

        if (handler != null && handler.validateState(this)) {
            try {
                ThreadLocalUtil.setCurrentClient(this);
                MonitoredChrLogger.logPacketIfMonitored(this, opcode, packet.getBytes());
                handler.handlePacket(packet, this);
            } catch (final Throwable t) {
                final String chrInfo = player != null ? player.getName() + " " + I18nUtil.getLogMessage("Client.channelRead.chrInfo", player.getMap().getMapName(), player.getMapId()) : "?";
                log.warn(I18nUtil.getLogMessage("Client.channelRead.warn2"), handler.getClass().getSimpleName(),
                        getAccountName(), chrInfo, packet, t);
                enableActions();//解除客户端假死
            } finally {
                ThreadLocalUtil.removeCurrentClient();
            }
        }

        updateLastPacket();
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object event) {
        if (event instanceof IdleStateEvent idleEvent) {
            checkIfIdle(idleEvent);
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) throws Exception {
        if (player != null && !player.isLoggedInWorld()) {  //判断玩家不为空且不在线才进行救援
            String MapName = player.getMap().getMapName().isEmpty() ? I18nUtil.getLogMessage("SystemRescue.info.map.message1") : player.getMap().getMapName();  //读取出错地图名称，这里是读取服务端String.wz地图名称，不存在则设为 未知地图
            log.warn(I18nUtil.getLogMessage("Client.warn.map.message1"), player, MapName , player.getMapId(), cause);
            sysRescue.setMapChange(player);   // 尝试解救那些卡地图的倒霉蛋。
        }

        if (cause instanceof InvalidPacketHeaderException) {
            SessionCoordinator.getInstance().closeSession(this, true);
        } else if (cause instanceof IOException) {
            closeMapleSession();
        }
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        closeMapleSession();
    }

    private void closeMapleSession() {
        try {
            if (type == Type.LOGIN) SessionCoordinator.getInstance().closeLoginSession(this);
            // 同世界迁移的源连接在目标交接前保留 HWID，不能提前清掉共享设备名额。
            if (!inTransition) disconnect(false, false);
        } catch (Throwable failure) {
            log.warn(I18nUtil.getLogMessage("CharacterSave.disconnectFailed"), getAccID(), sessionId, failure);
        } finally { closeSession(); }
    }

    public void updateLastPacket() {
        lastPacket = System.currentTimeMillis();
    }

    public long getLastPacket() {
        return lastPacket;
    }

    public void closeSession() {
        if (ioChannel != null) ioChannel.close();
    }

    public void disconnectSession() {
        ioChannel.disconnect();
    }

    public Hwid getHwid() {
        return hwid;
    }

    public void setHwid(Hwid hwid) {
        this.hwid = hwid;
    }

    public String getRemoteAddress() {
        return remoteAddress;
    }

    public boolean isInTransition() {
        return inTransition;
    }

    public EventManager getEventManager(String event) {
        return getChannelServer().getEventSM().getEventManager(event);
    }

    public Character getPlayer() {
        return player;
    }

    /**
     * 设置角色
     * @param player
     */
    public void setPlayer(Character player) {
        this.player = player;
        this.sysRescue = new SystemRescue();
    }

    public AbstractPlayerInteraction getAbstractPlayerInteraction() {
        return new AbstractPlayerInteraction(this);
    }

    public void sendCharList(int server) {
        this.sendPacket(PacketCreator.getCharList(this, server, 0));
    }

    public List<Character> loadCharacters(int serverId) {
        List<Character> chars = new ArrayList<>(15);
        try {
            for (CharNameAndId cni : loadCharactersInternal(serverId)) {
                chars.add(Character.loadCharFromDB(cni.id, this, false));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return chars;
    }

    public List<String> loadCharacterNames(int worldId) {
        List<String> chars = new ArrayList<>(15);
        for (CharNameAndId cni : loadCharactersInternal(worldId)) {
            chars.add(cni.name);
        }
        return chars;
    }

    private List<CharNameAndId> loadCharactersInternal(int worldId) {
        List<CharNameAndId> chars = new ArrayList<>(15);
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT id, name FROM characters WHERE accountid = ? AND world = ?")) {
            ps.setInt(1, this.getAccID());
            ps.setInt(2, worldId);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    chars.add(new CharNameAndId(rs.getString("name"), rs.getInt("id")));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return chars;
    }

    public boolean isLoggedIn() {
        return loggedIn;
    }

    public boolean hasBannedIP() {
        boolean ret = false;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM ipbans WHERE ? LIKE CONCAT(ip, '%')")) {
            ps.setString(1, remoteAddress);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                if (rs.getInt(1) > 0) {
                    ret = true;
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return ret;
    }

    public int getVoteTime() {
        if (voteTime != -1) {
            return voteTime;
        }

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT date FROM bit_votingrecords WHERE UPPER(account) = UPPER(?)")) {
            ps.setString(1, accountName);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return -1;
                }
                voteTime = rs.getInt("date");
            }
        } catch (SQLException e) {
            log.error(I18nUtil.getLogMessage("Client.getVoteTime.error1"));
            return -1;
        }
        return voteTime;
    }

    public void resetVoteTime() {
        voteTime = -1;
    }

    public boolean hasVotedAlready() {
        Date currentDate = new Date();
        int timeNow = (int) (currentDate.getTime() / 1000);
        int difference = (timeNow - getVoteTime());
        return difference < 86400 && difference > 0;
    }

    public boolean hasBannedHWID() {
        if (hwid == null) {
            return false;
        }

        boolean ret = false;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM hwidbans WHERE hwid LIKE ?")) {
            ps.setString(1, hwid.hwid());

            try (ResultSet rs = ps.executeQuery()) {
                if (rs != null && rs.next()) {
                    if (rs.getInt(1) > 0) {
                        ret = true;
                    }
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }

        return ret;
    }

    public boolean hasBannedMac() {
        if (macs.isEmpty()) {
            return false;
        }
        boolean ret = false;
        int i;
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM macbans WHERE mac IN (");
        for (i = 0; i < macs.size(); i++) {
            sql.append("?");
            if (i != macs.size() - 1) {
                sql.append(", ");
            }
        }
        sql.append(")");

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql.toString())) {
            i = 0;
            for (String mac : macs) {
                ps.setString(++i, mac);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                if (rs.getInt(1) > 0) {
                    ret = true;
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return ret;
    }

    private void loadHWIDIfNescessary() throws SQLException {
        if (hwid == null) {
            try (Connection con = DatabaseConnection.getConnection();
                 PreparedStatement ps = con.prepareStatement("SELECT hwid FROM accounts WHERE id = ?")) {
                ps.setInt(1, accId);

                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        hwid = new Hwid(rs.getString("hwid"));
                    }
                }
            }
        }
    }

    // TODO: Recode to close statements...
    private void loadMacsIfNescessary() throws SQLException {
        if (macs.isEmpty()) {
            try (Connection con = DatabaseConnection.getConnection();
                 PreparedStatement ps = con.prepareStatement("SELECT macs FROM accounts WHERE id = ?")) {
                ps.setInt(1, accId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        for (String mac : rs.getString("macs").split(", ")) {
                            if (!mac.equals("")) {
                                macs.add(mac);
                            }
                        }
                    }
                }
            }
        }
    }

    public void banHWID() {
        try {
            loadHWIDIfNescessary();

            try (Connection con = DatabaseConnection.getConnection();
                 PreparedStatement ps = con.prepareStatement("INSERT INTO hwidbans (hwid) VALUES (?)")) {
                ps.setString(1, hwid.hwid());
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public void banMacs() {
        try {
            loadMacsIfNescessary();

            List<String> filtered = new LinkedList<>();
            try (Connection con = DatabaseConnection.getConnection()) {
                try (PreparedStatement ps = con.prepareStatement("SELECT filter FROM macfilters");
                     ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        filtered.add(rs.getString("filter"));
                    }
                }

                try (PreparedStatement ps = con.prepareStatement("INSERT INTO macbans (mac, aid) VALUES (?, ?)")) {
                    for (String mac : macs) {
                        boolean matched = false;
                        for (String filter : filtered) {
                            if (mac.matches(filter)) {
                                matched = true;
                                break;
                            }
                        }
                        if (!matched) {
                            ps.setString(1, mac);
                            ps.setString(2, String.valueOf(getAccID()));
                            ps.executeUpdate();
                        }
                    }
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public int finishLogin() {
        lockClient();
        try {
            if (getLoginState() != LOGIN_NOTLOGGEDIN || !beginAccountSession()) return 7;
        } finally { unlockClient(); }
        SessionCoordinator.getInstance().updateOnlineClient(this);
        return 0;
    }

    private boolean beginAccountSession() {
        AccountSession account = SessionCoordinator.getInstance().getAccountSession(getAccID());
        synchronized (account) {
            if (disconnecting || Server.getInstance().isShuttingDown() || !account.canBegin(loginTime)
                    || CharacterSaveService.getInstance().hasUnfinishedSession(getAccID())) return false;
            try (Connection con = DatabaseConnection.getConnection();
                 PreparedStatement ps = con.prepareStatement("UPDATE accounts SET loggedin=?, lastlogin=? WHERE id=? AND loggedin=0")) {
                ps.setInt(1, LOGIN_LOGGEDIN); ps.setTimestamp(2, new Timestamp(System.currentTimeMillis())); ps.setInt(3, getAccID());
                if (ps.executeUpdate() != 1) return false;
                account.claim(loginTime);
                loggedIn = true;
                serverTransition = false;
                return true;
            } catch (SQLException failure) {
                log.error(I18nUtil.getLogMessage("CharacterSave.loginStateFailed"), getAccID(), sessionId, failure);
                return false;
            }
        }
    }

    public boolean hasActiveConnection() { return ioChannel != null && ioChannel.isActive(); }

    public void sendLoginFailure(int reason) {
        if (reason == 7 && getAccID() > 0) {
            CharacterSaveService.PendingFinalSave pending = CharacterSaveService.getInstance().pendingFinalSave(getAccID());
            if (pending != null) {
                log.info(I18nUtil.getLogMessage("CharacterSave.loginWaiting"), getAccID(), sessionId, pending);
            }
        }
        sendPacket(PacketCreator.getLoginFailed(reason));
    }

    public long getLoginTime() { return loginTime; }
    public CharacterSaveService.Session getCharacterSaveSession() { return characterSaveSession; }
    public void acquireCharacterSaveSession(int accountId, int characterId) {
        characterSaveSession = CharacterSaveService.getInstance().openSession(accountId, characterId, loginTime, sessionId);
    }

    public boolean isInMemoryTransition() { return inMemoryTransition && inTransition && serverTransition && !disconnecting; }

    public void acquireMigratingCharacterSession(Client source, Character character) {
        AccountSession account = SessionCoordinator.getInstance().getAccountSession(getAccID());
        synchronized (account) {
            if (source == this || character.getClient() != source || source.player != character
                    || source.getAccID() != getAccID() || source.world != world || !source.isInMemoryTransition()
                    || !account.owns(source.loginTime) || !account.canClaim(loginTime)) {
                throw new BizException(BizExceptionEnum.CHARACTER_SAVE_UNAVAILABLE);
            }
            characterSaveSession = CharacterSaveService.getInstance().openMigrationSession(
                    source.characterSaveSession, getAccID(), character.getId(), loginTime, sessionId);
            account.claim(loginTime);
            birthday = source.birthday == null ? null : (Calendar) source.birthday.clone();
            loggedIn = true;
            serverTransition = false;
        }
    }


    public void setPin(String pin) {
        this.pin = pin;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("UPDATE accounts SET pin = ? WHERE id = ?")) {
            ps.setString(1, pin);
            ps.setInt(2, accId);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public String getPin() {
        return pin;
    }

    public boolean checkPin(String other) {
        if (!(GameConfig.getServerBoolean("enable_pin") && !canBypassPin())) {
            return true;
        }

        pinattempt++;
        if (pinattempt > 5) {
            SessionCoordinator.getInstance().closeSession(this, false);
        }
        if (pin.equals(other)) {
            pinattempt = 0;
            LoginBypassCoordinator.getInstance().registerLoginBypassEntry(hwid, accId, false);
            return true;
        }
        return false;
    }

    public void setPic(String pic) {
        this.pic = pic;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("UPDATE accounts SET pic = ? WHERE id = ?")) {
            ps.setString(1, pic);
            ps.setInt(2, accId);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public String getPic() {
        return pic;
    }

    public boolean checkPic(String other) {
        if (!(GameConfig.getServerBoolean("enable_pic") && !canBypassPic())) {
            return true;
        }

        picattempt++;
        if (picattempt > 5) {
            SessionCoordinator.getInstance().closeSession(this, false);
        }
        if (pic.equals(other)) {    // thanks ryantpayton (HeavenClient) for noticing null pics being checked here
            picattempt = 0;
            LoginBypassCoordinator.getInstance().registerLoginBypassEntry(hwid, accId, true);
            return true;
        }
        return false;
    }

    public int login(String login, String pwd, Hwid hwid) {
        int loginok = 5;

        loginattempt++;
        if (loginattempt > 4) {
            loggedIn = false;
            SessionCoordinator.getInstance().closeSession(this, false);
            return 6;   // thanks Survival_Project for finding out an issue with AUTOMATIC_REGISTER here
        }

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT id, password, gender, banned, pin, pic, characterslots, tos, language FROM accounts WHERE name = ?")) {
            ps.setString(1, login);

            try (ResultSet rs = ps.executeQuery()) {
                accId = -2;
                if (rs.next()) {
                    accId = rs.getInt("id");
                    if (accId <= 0) {
                        log.warn(I18nUtil.getLogMessage("Client.login.warn1"), accId);
                        return 15;
                    }

                    boolean banned = (rs.getByte("banned") == 1);
                    gmlevel = 0;
                    pin = rs.getString("pin");
                    pic = rs.getString("pic");
                    gender = rs.getByte("gender");
                    characterSlots = rs.getByte("characterslots");
                    lang = rs.getInt("language");
                    String passhash = rs.getString("password");
                    byte tos = rs.getByte("tos");

                    if (banned) {
                        return 3;
                    }

                    if (getLoginState() > LOGIN_NOTLOGGEDIN) { // already loggedin
                        loggedIn = false;
                        loginok = 7;
                    } else if (GameConfig.getServerBoolean("use_debug") && GameConfig.getServerBoolean("no_password")) {
                        return 0;
                    } else if (passhash.charAt(0) == '$' && passhash.charAt(1) == '2' && BCrypt.checkpw(pwd, passhash)) {
                        loginok = (tos == 0) ? 23 : 0;
                    } else if (pwd.equals(passhash) || checkHash(passhash, "SHA-1", pwd) || checkHash(passhash, "SHA-512", pwd)) {
                        // thanks GabrielSin for detecting some no-bcrypt inconsistencies here
                        loginok = (tos == 0) ? (!GameConfig.getServerBoolean("bcrypt_migration") ? 23 : -23) : (!GameConfig.getServerBoolean("bcrypt_migration") ? 0 : -10); // migrate to bcrypt
                    } else {
                        loggedIn = false;
                        loginok = 4;
                    }
                } else {
                    accId = -3;
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }

        if (loginok == 0 || loginok == 4) {
            AntiMulticlientResult res = SessionCoordinator.getInstance().attemptLoginSession(this, hwid, accId, loginok == 4);  //loginok == 4，但是会导致限制多开参数 deterred_multi_client == true 时密码错误一次返回REMOTE_REACHED_LIMIT，需要重开客户端

            return switch (res) {
                case SUCCESS -> {
                    if (loginok == 0) {
                        loginattempt = 0;
                    }
                    yield loginok;
                }
                case REMOTE_LOGGEDIN -> 17;
                case REMOTE_REACHED_LIMIT -> 13;
                case REMOTE_PROCESSING -> 10;
                case MANY_ACCOUNT_ATTEMPTS -> 16;
                default -> 8;
            };
        } else {
            return loginok;
        }
    }

    public Calendar getTempBanCalendarFromDB() {
        final Calendar lTempban = Calendar.getInstance();

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT `tempban` FROM accounts WHERE id = ?")) {
            ps.setInt(1, getAccID());

            final Timestamp tempban;
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }

                tempban = rs.getTimestamp("tempban");
                if (tempban.toLocalDateTime().equals(DefaultDates.getTempban())) {
                    return null;
                }
            }

            lTempban.setTimeInMillis(tempban.getTime());
            tempBanCalendar = lTempban;
            return lTempban;
        } catch (SQLException e) {
            e.printStackTrace();
        }

        return null;//why oh why!?!
    }

    public Calendar getTempBanCalendar() {
        return tempBanCalendar;
    }

    public boolean hasBeenBanned() {
        return tempBanCalendar != null;
    }

    public static long dottedQuadToLong(String dottedQuad) throws RuntimeException {
        String[] quads = dottedQuad.split("\\.");
        if (quads.length != 4) {
            throw new RuntimeException(I18nUtil.getExceptionMessage("Client.dottedQuadToLong.exception1"));
        }
        long ipAddress = 0;
        for (int i = 0; i < 4; i++) {
            int quad = Integer.parseInt(quads[i]);
            ipAddress += (long) (quad % 256) * (long) Math.pow(256, 4 - i);
        }
        return ipAddress;
    }

    public void updateHwid(Hwid hwid) {
        this.hwid = hwid;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("UPDATE accounts SET hwid = ? WHERE id = ?")) {
            ps.setString(1, hwid.hwid());
            ps.setInt(2, accId);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public void updateMacs(String macData) {
        macs.addAll(Arrays.asList(macData.split(", ")));
        StringBuilder newMacData = new StringBuilder();
        Iterator<String> iter = macs.iterator();
        while (iter.hasNext()) {
            String cur = iter.next();
            newMacData.append(cur);
            if (iter.hasNext()) {
                newMacData.append(", ");
            }
        }

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("UPDATE accounts SET macs = ? WHERE id = ?")) {
            ps.setString(1, newMacData.toString());
            ps.setInt(2, accId);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public void setAccID(int id) {
        this.accId = id;
    }

    public int getAccID() {
        return accId;
    }

    public boolean updateLoginState(int newState) {
        if (getAccID() <= 0) return false;
        AccountSession account = SessionCoordinator.getInstance().getAccountSession(getAccID());
        synchronized (account) {
            boolean handoff = newState == LOGIN_LOGGEDIN && type == Type.CHANNEL
                    && account.canClaim(loginTime)
                    && !CharacterSaveService.getInstance().hasOtherUnfinishedSession(getAccID(), loginTime);
            if (!account.owns(loginTime) && !handoff) return false;
            if (newState == LOGIN_NOTLOGGEDIN && CharacterSaveService.getInstance().hasUnfinishedSession(getAccID())) return false;
            if (newState == LOGIN_LOGGEDIN && characterSaveSession != null
                    && !CharacterSaveService.getInstance().isCurrentSession(characterSaveSession)) return false;
            try (Connection con = DatabaseConnection.getConnection();
                 PreparedStatement ps = con.prepareStatement("UPDATE accounts SET loggedin=?, lastlogin=? WHERE id=?" + (handoff ? " AND loggedin=1" : ""))) {
                ps.setInt(1, newState); ps.setTimestamp(2, new Timestamp(System.currentTimeMillis())); ps.setInt(3, getAccID());
                if (ps.executeUpdate() != 1) return false;
            } catch (SQLException failure) {
                log.error(I18nUtil.getLogMessage("CharacterSave.loginStateFailed"), getAccID(), sessionId, failure);
                return false;
            }
            if (handoff) account.claim(loginTime);
            if (newState == LOGIN_NOTLOGGEDIN) {
                account.retire(); loggedIn = false; serverTransition = false; setAccID(0);
            } else { serverTransition = newState == LOGIN_SERVER_TRANSITION; loggedIn = !serverTransition; }
        }
        if (newState == LOGIN_LOGGEDIN) SessionCoordinator.getInstance().updateOnlineClient(this);
        return true;
    }

    public int getLoginState() {
        // 快速门控不等待持有账号锁的旧 SQL，避免慢保存阻塞新的登录事件循环。
        CharacterSaveService saves = CharacterSaveService.getInstance();
        if (getAccID() > 0 && (type == Type.LOGIN ? saves.hasUnfinishedSession(getAccID())
                : saves.hasOtherUnfinishedSession(getAccID(), loginTime))) return LOGIN_LOGGEDIN;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT loggedin, lastlogin, birthday FROM accounts WHERE id=?")) {
            ps.setInt(1, getAccID());
            int state;
            Timestamp lastLogin;
            try (ResultSet rows = ps.executeQuery()) {
                if (!rows.next()) throw new BizException(BizExceptionEnum.CHARACTER_SAVE_UNAVAILABLE);
                state = rows.getInt("loggedin"); lastLogin = rows.getTimestamp("lastlogin");
                birthday = Calendar.getInstance();
                if (rows.getDate("birthday") != null) birthday.setTime(rows.getDate("birthday"));
            }
            if (state == LOGIN_SERVER_TRANSITION && type == Type.LOGIN
                    && (lastLogin == null || lastLogin.getTime() + 30_000L < System.currentTimeMillis())
                    && !saves.hasUnfinishedSession(getAccID())) {
                AccountSession account = SessionCoordinator.getInstance().getAccountSession(getAccID());
                synchronized (account) {
                    if ((account.owns(loginTime) || account.canClaim(loginTime)) && !saves.hasUnfinishedSession(getAccID())) {
                        try (PreparedStatement reset = con.prepareStatement("UPDATE accounts SET loggedin=0 WHERE id=? AND loggedin=1 AND (lastlogin IS NULL OR lastlogin < ?)")) {
                            reset.setInt(1, getAccID()); reset.setTimestamp(2, new Timestamp(System.currentTimeMillis()-30_000L));
                            if (reset.executeUpdate() == 1) { account.retire(); state = LOGIN_NOTLOGGEDIN; }
                        }
                    }
                }
            }
            loggedIn = state == LOGIN_LOGGEDIN;
            return state;
        } catch (SQLException failure) {
            log.error(I18nUtil.getLogMessage("CharacterSave.loginStateFailed"), getAccID(), sessionId, failure);
            throw new BizException(BizExceptionEnum.CHARACTER_SAVE_UNAVAILABLE, failure);
        }
    }

    public boolean checkBirthDate(Calendar date) {
        return date.get(Calendar.YEAR) == birthday.get(Calendar.YEAR) && date.get(Calendar.MONTH) == birthday.get(Calendar.MONTH) && date.get(Calendar.DAY_OF_MONTH) == birthday.get(Calendar.DAY_OF_MONTH);
    }

    private void removePartyPlayer(World wserv, Character disconnected) {
        MapleMap map = disconnected.getMap();
        final Party party = disconnected.getParty();
        final int idz = disconnected.getId();

        if (party != null) {
            final PartyCharacter chrp = new PartyCharacter(disconnected);
            chrp.setOnline(false);
            wserv.updateParty(party.getId(), PartyOperation.LOG_ONOFF, chrp);
            if (party.getLeader().getId() == idz && map != null) {
                PartyCharacter lchr = null;
                for (PartyCharacter pchr : party.getMembers()) {
                    if (pchr != null && pchr.getId() != idz && (lchr == null || lchr.getLevel() <= pchr.getLevel()) && map.getCharacterById(pchr.getId()) != null) {
                        lchr = pchr;
                    }
                }
                if (lchr != null) {
                    wserv.updateParty(party.getId(), PartyOperation.CHANGE_LEADER, lchr);
                }
            }
        }
    }

    private void removePartyAndEvent(World world, List<Runnable> deferredCallbacks) {
        Character disconnected = player;
        EventInstanceManager event = disconnected.getEventInstance();
        if (event == null) {
            removePartyPlayer(world, disconnected);
            return;
        }
        deferredCallbacks.add(() -> {
            if (player != disconnected || disconnected.getClient() != this) return;
            try {
                removePartyPlayer(world, disconnected);
            } catch (Throwable failure) {
                log.error(I18nUtil.getLogMessage("Client.removePlayer.error1"), failure);
            } finally {
                if (player == disconnected && disconnected.getClient() == this) {
                    event.playerDisconnected(disconnected);
                }
            }
        });
    }

    private void removePlayer(World wserv, boolean serverTransition, List<Runnable> deferredCallbacks) {
        try {
            player.setDisconnectedFromChannelWorld();
            player.notifyMapTransferToPartner(-1);
            player.removeIncomingInvites();
            player.cancelAllBuffs(true);

            player.closePlayerInteractions();
            player.closePartySearchInteractions();

            if (!serverTransition) {    // thanks MedicOP for detecting an issue with party leader change on changing channels
                removePartyAndEvent(wserv, deferredCallbacks);

                if (player.getMonsterCarnival() != null) {
                    player.getMonsterCarnival().playerDisconnected(getPlayer().getId());
                }

                if (player.getAriantColiseum() != null) {
                    player.getAriantColiseum().playerDisconnected(getPlayer());
                }
            }

        } catch (final Throwable t) {
            log.error(I18nUtil.getLogMessage("Client.removePlayer.error1"), t);
        }

        // 地图移除必须独立保证执行：即便上面的清理抛异常，也要把玩家从地图摘除并触发怪物 controller 重分配，
        // 否则会留下"PlayerStorage 已移除、MapleMap 仍持有"的幽灵玩家，导致该图怪物 controller 卡死、怪物不动。
        try {
            if (player.getMap() != null) {
                int mapId = player.getMapId();
                player.getMap().removePlayer(player);
                if (MapId.isDojo(mapId)) {
                    this.getChannelServer().freeDojoSectionIfEmpty(mapId);
                }
                
                if (player.getMap().getHPDec() > 0) {
                    getWorldServer().removePlayerHpDecrease(player);
                }
            }

        } catch (final Throwable t) {
            log.error(I18nUtil.getLogMessage("Client.removePlayer.error2"), t);
        }
    }

    public final void disconnect(final boolean shutdown, final boolean cashshop) {
        if (canDisconnect()) scheduleDisconnect(shutdown, cashshop);
    }

    private void scheduleDisconnect(boolean shutdown, boolean cashshop) {
        pendingDisconnects.add(this);
        Runnable task = () -> disconnectInternal(shutdown, cashshop);
        try {
            ThreadManager.getInstance().newTask(task);
        } catch (RuntimeException rejected) {
            if (holdsDisconnectLocks()) {
                Thread.startVirtualThread(task);
            } else {
                task.run();
            }
        }
    }

    public final void forceDisconnect() {
        if (canDisconnect()) {
            disconnectInternal(true, false);
        }
    }

    public void timeoutDisconnect() {
        disconnect(false, true);
    }

    private synchronized boolean canDisconnect() {
        if (disconnecting) {
            return false;
        }

        disconnecting = true;
        return true;
    }

    private boolean holdsDisconnectLocks() {
        Character current = player;
        return ((ReentrantLock) lock).isHeldByCurrentThread()
                || current != null && (current.getClientBindingLock().isHeldByCurrentThread() || Thread.holdsLock(current));
    }

    private void disconnectInternal(boolean shutdown, boolean cashshop) {
        if (holdsDisconnectLocks()) {
            scheduleDisconnect(shutdown, cashshop);
            return;
        }
        pendingDisconnects.add(this);
        List<Runnable> deferredCallbacks = new ArrayList<>(1);
        lockClient();
        try {
            Character current = player;
            if (current == null) {
                if (inTransition) {
                    Server.getInstance().freeCharacteridInTransition(this);
                    inTransition = false; serverTransition = false;
                }
                releaseUnusedLoad();
                disconnectInternalOwned(shutdown, cashshop, deferredCallbacks);
            } else {
                current.getClientBindingLock().lock();
                try {
                    if (!loggedIn && !serverTransition && characterSaveSession != null
                            && CharacterSaveService.getInstance().abandonLoad(characterSaveSession)) {
                        releaseUnusedLoad();
                        if (current.getClient() == this) current.setLoggedIn(false);
                    }
                    if (current.getClient() != this) {
                        releaseSupersededClient(current);
                        return;
                    }
                    if (inMemoryTransition) {
                        // 强制断开无人接管的源连接必须改走最终保存；正常源 socket 关闭不会进入此分支。
                        Server.getInstance().freeCharacteridInTransition(this);
                        inMemoryTransition = false; inTransition = false; serverTransition = false; loggedIn = true;
                    }
                    disconnectInternalOwned(shutdown, cashshop, deferredCallbacks);
                } finally {
                    current.getClientBindingLock().unlock();
                }
            }
        } catch (Throwable failure) {
            log.error(I18nUtil.getLogMessage("CharacterSave.disconnectFailed"), getAccID(), sessionId, failure);
        } finally {
            unlockClient();
            try {
                // 副本回调必须在会话锁和归属锁外执行。
                for (Runnable callback : deferredCallbacks) {
                    try {
                        callback.run();
                    } catch (Throwable failure) {
                        log.error(I18nUtil.getLogMessage("CharacterSave.disconnectFailed"), getAccID(), sessionId, failure);
                    }
                }
            } finally {
                disconnectCleanupFinished.complete(null);
                if (disconnectPersistencePhase == DisconnectPersistencePhase.NONE) {
                    pendingDisconnects.remove(this);
                    disconnectPersistenceFinished.complete(null);
                }
            }
        }
        if (hasPendingDisconnectPersistence()) {
            closeSession();
            attemptDisconnectPersistence();
        }
    }

    private void releaseSupersededClient(Character current) {
        Client owner = current.getClient();
        if (owner != null && Objects.equals(getHwid(), owner.getHwid())) setHwid(null);
        SessionCoordinator.getInstance().closeSession(this, true);
        Server.getInstance().unregisterLoginState(this);
        player = null;
    }

    private void releaseUnusedLoad() {
        CharacterSaveService saves = CharacterSaveService.getInstance();
        if (characterSaveSession != null && !saves.abandonLoad(characterSaveSession)) return;
        int accountId = getAccID() > 0 ? getAccID() : characterSaveSession == null ? 0 : characterSaveSession.accountId();
        if (accountId <= 0) return;
        AccountSession account = SessionCoordinator.getInstance().getAccountSession(accountId);
        synchronized (account) {
            if ((!account.owns(loginTime) && !account.canClaim(loginTime)) || saves.hasUnfinishedSession(accountId)) return;
            try (Connection con = DatabaseConnection.getConnection();
                 PreparedStatement ps = con.prepareStatement("UPDATE accounts SET loggedin=0 WHERE id=? AND loggedin=1")) {
                ps.setInt(1, accountId);
                if (ps.executeUpdate() == 1) { account.claim(loginTime); account.retire(); loggedIn = false; }
            } catch (SQLException failure) {
                log.error(I18nUtil.getLogMessage("CharacterSave.loginStateFailed"), accountId, sessionId, failure);
            }
        }
    }

    private void attemptDisconnectPersistence() {
        if (!disconnectPersistenceAttempting.compareAndSet(false, true)) return;
        Character current = disconnectingCharacter;
        if (current != null) current.getClientBindingLock().lock();
        try {
            // 进入账号阶段时角色引用可能已经清空。
            if (current != null && disconnectPersistencePhase != DisconnectPersistencePhase.ACCOUNT_PENDING
                    && current.getClient() != this) {
                releaseSupersededClient(current);
                finishDisconnectPersistence();
                return;
            }
            if (disconnectPersistencePhase == DisconnectPersistencePhase.CHARACTER_PENDING) {
                Character.SaveResult result = current == null ? Character.SaveResult.SAVED : current.saveForSessionHandoff();
                if (result == Character.SaveResult.FAILED) { scheduleDisconnectRetry(); return; }
                if (result == Character.SaveResult.DISCARDED) log.error(I18nUtil.getLogMessage("CharacterSave.finalDiscarded"), getAccID(), sessionId);
                if (current != null) {
                    current.logOff();
                    if (result == Character.SaveResult.SAVED && GameConfig.getServerBoolean("instant_name_change")) current.doPendingNameChange();
                }
                // 先释放本连接的设备名额，再允许下一次登录读取 loggedin=0。
                SessionCoordinator.getInstance().closeSession(this, false);
                disconnectPersistencePhase = DisconnectPersistencePhase.RELEASE_PENDING;
            }
            if (disconnectPersistencePhase == DisconnectPersistencePhase.RELEASE_PENDING) {
                // 共享家族等内存引用清理完再解锁，避免新角色读档后被旧 empty() 清成离线。
                clear();
                disconnectPersistencePhase = DisconnectPersistencePhase.ACCOUNT_PENDING;
            }
            if (disconnectPersistencePhase == DisconnectPersistencePhase.ACCOUNT_PENDING) {
                if (!persistDisconnectLoginState()) { scheduleDisconnectRetry(); return; }
                finishDisconnectPersistence();
            }
        } catch (Throwable failure) {
            log.error(I18nUtil.getLogMessage("CharacterSave.disconnectFailed"), getAccID(), sessionId, failure);
            scheduleDisconnectRetry();
        } finally {
            if (current != null) current.getClientBindingLock().unlock();
            disconnectPersistenceAttempting.set(false);
        }
    }

    private void finishDisconnectPersistence() {
        loggedIn = false;
        serverTransition = false;
        setAccID(0);
        disconnectingCharacter = null;
        disconnectPersistencePhase = DisconnectPersistencePhase.COMPLETE;
        pendingDisconnects.remove(this);
        disconnectPersistenceFinished.complete(null);
    }

    private boolean persistDisconnectLoginState() {
        if (getAccID() <= 0) return true;
        AccountSession account = SessionCoordinator.getInstance().getAccountSession(getAccID());
        synchronized (account) {
            if (!account.owns(loginTime)) return true;
            if (CharacterSaveService.getInstance().hasUnfinishedSession(getAccID())) return false;
            try (Connection con = DatabaseConnection.getConnection();
                 PreparedStatement ps = con.prepareStatement("UPDATE accounts SET loggedin=0, lastlogin=? WHERE id=? AND loggedin IN (1,2)")) {
                ps.setTimestamp(1, new Timestamp(System.currentTimeMillis())); ps.setInt(2, getAccID());
                if (ps.executeUpdate() == 1) { account.retire(); return true; }
                try (PreparedStatement check = con.prepareStatement("SELECT loggedin FROM accounts WHERE id=?")) {
                    check.setInt(1, getAccID());
                    try (ResultSet rows = check.executeQuery()) {
                        if (rows.next() && rows.getInt(1) == 0) { account.retire(); return true; }
                    }
                }
                return false;
            } catch (SQLException failure) {
                log.error(I18nUtil.getLogMessage("CharacterSave.loginStateFailed"), getAccID(), sessionId, failure);
                return false;
            }
        }
    }

    private void scheduleDisconnectRetry() {
        if (!hasPendingDisconnectPersistence()
                || !disconnectPersistenceRetryScheduled.compareAndSet(false, true)) return;
        long delay = disconnectRetryDelay;
        disconnectRetryDelay = Math.min(60_000L, delay * 2L);
        DISCONNECT_RETRIES.schedule(() -> {
            disconnectPersistenceRetryScheduled.set(false);
            Thread.startVirtualThread(this::attemptDisconnectPersistence);
        }, delay, TimeUnit.MILLISECONDS);
    }

    public boolean hasPendingDisconnectPersistence() {
        return disconnectPersistencePhase != DisconnectPersistencePhase.NONE
                && disconnectPersistencePhase != DisconnectPersistencePhase.COMPLETE;
    }

    public static boolean hasPendingDisconnectForAccount(int accountId) {
        return pendingDisconnects.stream().anyMatch(client -> client.getAccID() == accountId);
    }

    public static void flushPendingDisconnectsForMaintenance() {
        for (Client client : List.copyOf(pendingDisconnects)) {
            try {
                client.disconnectCleanupFinished.get(15, TimeUnit.SECONDS);
                client.attemptDisconnectPersistence();
                client.disconnectPersistenceFinished.get(15, TimeUnit.SECONDS);
            } catch (Exception failure) {
                log.error(I18nUtil.getLogMessage("CharacterSave.disconnectFailed"), client.getAccID(), client.sessionId, failure);
            }
        }
    }

    private void disconnectInternalOwned(boolean shutdown, boolean cashshop, List<Runnable> deferredCallbacks) {//once per Client instance
        if (!serverTransition && isLoggedIn() && disconnectPersistencePhase == DisconnectPersistencePhase.NONE) {
            disconnectingCharacter = player;
            disconnectPersistencePhase = DisconnectPersistencePhase.CHARACTER_PENDING;
        }
        if (player != null && player.isLoggedIn() && player.getClient() != null) {
            final int messengerid = player.getMessenger() == null ? 0 : player.getMessenger().getId();
            //final int fid = player.getFamilyId();
            final BuddyList bl = player.getBuddylist();
            final MessengerCharacter chrm = new MessengerCharacter(player, 0);
            final GuildCharacter chrg = player.getMGC();
            final Guild guild = player.getGuild();

            player.cancelMagicDoor();

            final World wserv = getWorldServer();   // obviously wserv is NOT null if this player was online on it
            try {
                // 保存在线时间
                player.updateOnlineTime();
                removePlayer(wserv, this.serverTransition, deferredCallbacks);

                if (!(channel == -1 || shutdown)) {
                    if (!cashshop) {
                        if (!this.serverTransition) { // meaning not changing channels
                            if (messengerid > 0) {
                                wserv.leaveMessenger(messengerid, chrm);
                            }
                                                        /*      
                                                        if (fid > 0) {
                                                                final Family family = worlda.getFamily(fid);
                                                                family.
                                                        }
                                                        */

                            player.forfeitExpirableQuests();    //This is for those quests that you have to stay logged in for a certain amount of time

                            if (guild != null) {
                                final Server server = Server.getInstance();
                                server.setGuildMemberOnline(player, false, player.getClient().getChannel());
                                player.sendPacket(GuildPackets.showGuildInfo(player));
                            }
                            if (bl != null) {
                                wserv.loggedOff(player.getName(), player.getId(), channel, player.getBuddylist().getBuddyIds());
                            }
                        }
                    } else {
                        if (!this.serverTransition) { // if dc inside of cash shop.
                            if (bl != null) {
                                wserv.loggedOff(player.getName(), player.getId(), channel, player.getBuddylist().getBuddyIds());
                            }
                        }
                    }
                }
            } catch (final Exception e) {
                log.error(I18nUtil.getLogMessage("Client.disconnectInternalOwned.error1"), e);
            } finally {
                if (!this.serverTransition) {
                    if (chrg != null) {
                        chrg.setCharacter(null);
                    }
                    if (wserv != null) wserv.removePlayer(player);
                    //getChannelServer().removePlayer(player); already being done

                    player.saveCooldowns();
                    player.cancelAllDebuffs();

                } else {
                    getChannelServer().removePlayer(player);

                    player.saveCooldowns();
                    player.cancelAllDebuffs();

                }
            }
        }

        if (hasPendingDisconnectPersistence()) return;
        if (player == null || deferredCallbacks.isEmpty()) {
            finishDisconnectWithoutSave();
        } else {
            Character disconnected = player;
            deferredCallbacks.add(() -> {
                lockClient();
                try {
                    disconnected.getClientBindingLock().lock();
                    try {
                        if (player == disconnected && disconnected.getClient() == this) {
                            finishDisconnectWithoutSave();
                        } else if (player == disconnected) {
                            releaseSupersededClient(disconnected);
                        }
                    } finally {
                        disconnected.getClientBindingLock().unlock();
                    }
                } finally {
                    unlockClient();
                }
            });
        }
    }

    private void finishDisconnectWithoutSave() {
        SessionCoordinator.getInstance().closeSession(this, true);
        if (!serverTransition && !Server.getInstance().hasCharacteridInTransition(this)) updateLoginState(LOGIN_NOTLOGGEDIN);
    }

    private void clear() {
        // player hard reference removal thanks to Steve (kaito1410)
        if (this.player != null) {
            this.player.empty(true); // clears schedules and stuff
        }

        Server.getInstance().unregisterLoginState(this);

        this.accountName = null;
        this.macs = null;
        this.hwid = null;
        this.birthday = null;
        this.engines = null;
        this.player = null;
    }

    public void setCharacterOnSessionTransitionState(int cid) {
        setCharacterOnSessionTransitionState(cid, true);
    }

    public void setCharacterOnSessionTransitionState(int cid, boolean reuseMemory) {
        setCharacterOnSessionTransitionState(cid, reuseMemory, getChannel());
    }

    private void setCharacterOnSessionTransitionState(int cid, boolean reuseMemory, int targetChannel) {
        Character current = player;
        if (current != null && type == Type.CHANNEL && reuseMemory) {
            current.getClientBindingLock().lock();
            try {
                if (current.getClient() != this || disconnecting || !current.prepareSaveForMigration()) {
                    disconnect(false, false);
                    throw new BizException(BizExceptionEnum.CHARACTER_SAVE_UNAVAILABLE);
                }
                inMemoryTransition = true; inTransition = true; serverTransition = true;
                try {
                    Server.getInstance().setCharacteridInTransition(this, cid, targetChannel);
                } catch (RuntimeException failure) {
                    inMemoryTransition = false; inTransition = false; serverTransition = false; loggedIn = true;
                    disconnect(false, false);
                    throw failure;
                }
            } finally {
                current.getClientBindingLock().unlock();
            }
        } else {
            if (player != null && player.saveForSessionHandoff() != Character.SaveResult.SAVED) {
                forceDisconnect();
                throw new BizException(BizExceptionEnum.CHARACTER_SAVE_UNAVAILABLE);
            }
            if (!updateLoginState(LOGIN_SERVER_TRANSITION)) {
                disconnect(false, false);
                throw new BizException(BizExceptionEnum.CHARACTER_SAVE_UNAVAILABLE);
            }
            inTransition = true;
            Server.getInstance().setCharacteridInTransition(this, cid, targetChannel);
        }
    }

    public void expireUnclaimedTransition(int cid) {
        Character current = player;
        if (current != null) {
            current.getClientBindingLock().lock();
            try {
                if (current.getId() != cid || current.getClient() != this) return;
                inMemoryTransition = false; inTransition = false; serverTransition = false; loggedIn = true;
            } finally {
                current.getClientBindingLock().unlock();
            }
        } else { inTransition = false; serverTransition = false; }
        disconnect(false, false);
    }

    public int getChannel() {
        return channel;
    }

    public Channel getChannelServer() {
        return Server.getInstance().getChannel(world, channel);
    }

    public World getWorldServer() {
        return Server.getInstance().getWorld(world);
    }

    public Channel getChannelServer(byte channel) {
        return Server.getInstance().getChannel(world, channel);
    }

    public boolean deleteCharacter(int cid, int senderAccId) {
        try {
            Character chr = Character.loadCharFromDB(cid, this, false);

            Integer partyid = chr.getWorldServer().getCharacterPartyid(cid);
            if (partyid != null) {
                this.setPlayer(chr);

                Party party = chr.getWorldServer().getParty(partyid);
                chr.setParty(party);
                chr.getMPC();
                chr.leaveParty();   // thanks Vcoc for pointing out deleted characters would still stay in a party

                this.setPlayer(null);
            }

            return Character.deleteCharFromDB(chr, senderAccId);
        } catch (Exception ex) {
            ex.printStackTrace();
            return false;
        }
    }

    public String getAccountName() {
        return accountName;
    }

    public void setAccountName(String a) {
        this.accountName = a;
    }

    public void setChannel(int channel) {
        this.channel = channel;
    }

    public int getWorld() {
        return world;
    }

    public void setWorld(int world) {
        this.world = world;
    }

    public void pongReceived() {
        lastPong = System.currentTimeMillis();
    }

    public void checkIfIdle(final IdleStateEvent event) {
        final long pingedAt = System.currentTimeMillis();
        sendPacket(PacketCreator.getPing());
        TimerManager.getInstance().schedule(() -> {
            try {
                if (lastPong < pingedAt) {
                    if (ioChannel.isActive()) {
                        log.info(I18nUtil.getLogMessage("Client.checkIfIdle.info1"), remoteAddress, event.state());
//                        updateLoginState(Client.LOGIN_NOTLOGGEDIN);
//                        disconnectSession();
                        // 按正常的规则去移除这个客户端，避免client被close了，但是对象还在内存中引发后续报错
                        closeMapleSession();
                    }
                }
            } catch (NullPointerException e) {
                e.printStackTrace();
            }
        }, SECONDS.toMillis(15));
    }

    public Set<String> getMacs() {
        return Collections.unmodifiableSet(macs);
    }

    public int getGMLevel() {
        return gmlevel;
    }

    public void setGMLevel(int level) {
        gmlevel = level;
    }

    public void setScriptEngine(String name, ScriptEngine e) {
        engines.put(name, e);
    }

    public ScriptEngine getScriptEngine(String name) {
        return engines.get(name);
    }

    public void removeScriptEngine(String name) {
        engines.remove(name);
    }

    public NPCConversationManager getCM() {
        return NPCScriptManager.getInstance().getCM(this);
    }

    public QuestActionManager getQM() {
        return QuestScriptManager.getInstance().getQM(this);
    }

    public boolean acceptToS() {
        if (accountName == null) {
            return true;
        }

        boolean disconnect = false;
        try (Connection con = DatabaseConnection.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement("SELECT `tos` FROM accounts WHERE id = ?")) {
                ps.setInt(1, accId);

                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        if (rs.getByte("tos") == 1) {
                            disconnect = true;
                        }
                    }
                }
            }

            try (PreparedStatement ps = con.prepareStatement("UPDATE accounts SET tos = 1 WHERE id = ?")) {
                ps.setInt(1, accId);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return disconnect;
    }

    public void checkChar(int accid) {  /// issue with multiple chars from same account login found by shavit, resinate
        if (!GameConfig.getServerBoolean("use_character_account_check")) {
            return;
        }

        for (World w : Server.getInstance().getWorlds()) {
            for (Character chr : w.getPlayerStorage().getAllCharacters()) {
                if (accid == chr.getAccountId()) {
                    log.warn(I18nUtil.getLogMessage("Client.checkChar.warn1"), chr.getName(), GameConstants.WORLD_NAMES[w.getId()]);
                    chr.getClient().forceDisconnect();
                    w.getPlayerStorage().removePlayer(chr.getId());
                }
            }
        }
    }

    public int getVotePoints() {
        int points = 0;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT `votepoints` FROM accounts WHERE id = ?")) {
            ps.setInt(1, accId);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    points = rs.getInt("votepoints");
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        votePoints = points;
        return votePoints;
    }

    public void addVotePoints(int points) {
        votePoints += points;
        saveVotePoints();
    }

    public void useVotePoints(int points) {
        if (points > votePoints) {
            //Should not happen, should probably log this
            return;
        }
        votePoints -= points;
        saveVotePoints();
        MapleLeafLogger.log(player, false, Integer.toString(points));
    }

    private void saveVotePoints() {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("UPDATE accounts SET votepoints = ? WHERE id = ?")) {
            ps.setInt(1, votePoints);
            ps.setInt(2, accId);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public void lockClient() {
        lock.lock();
    }

    public void unlockClient() {
        lock.unlock();
    }

    public boolean tryacquireClient() {
        if (actionsSemaphore.tryAcquire()) {
            lockClient();
            return true;
        } else {
            return false;
        }
    }

    public void releaseClient() {
        unlockClient();
        actionsSemaphore.release();
    }

    public boolean tryacquireEncoder() {
        if (actionsSemaphore.tryAcquire()) {
            encoderLock.lock();
            return true;
        } else {
            return false;
        }
    }

    public void unlockEncoder() {
        encoderLock.unlock();
        actionsSemaphore.release();
    }

    private static class CharNameAndId {

        public String name;
        public int id;

        public CharNameAndId(String name, int id) {
            super();
            this.name = name;
            this.id = id;
        }
    }

    private static boolean checkHash(String hash, String type, String password) {
        try {
            MessageDigest digester = MessageDigest.getInstance(type);
            digester.update(password.getBytes(StandardCharsets.UTF_8), 0, password.length());
            return HexTool.toHexString(digester.digest()).replace(" ", "").toLowerCase().equals(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(I18nUtil.getExceptionMessage("Client.checkHash.exception1"), e);
        }
    }

    public short getAvailableCharacterSlots() {
        return (short) Math.max(0, characterSlots - Server.getInstance().getAccountCharacterCount(accId));
    }

    public short getAvailableCharacterWorldSlots() {
        return (short) Math.max(0, characterSlots - Server.getInstance().getAccountWorldCharacterCount(accId, world));
    }

    public short getAvailableCharacterWorldSlots(int world) {
        return (short) Math.max(0, characterSlots - Server.getInstance().getAccountWorldCharacterCount(accId, world));
    }

    public short getCharacterSlots() {
        return characterSlots;
    }

    public void setCharacterSlots(byte slots) {
        characterSlots = slots;
    }

    public boolean canGainCharacterSlot() {
        return characterSlots < 15;
    }

    public synchronized boolean gainCharacterSlot() {
        if (canGainCharacterSlot()) {
            try (Connection con = DatabaseConnection.getConnection();
                 PreparedStatement ps = con.prepareStatement("UPDATE accounts SET characterslots = ? WHERE id = ?")) {
                ps.setInt(1, this.characterSlots += 1);
                ps.setInt(2, accId);
                ps.executeUpdate();

            } catch (SQLException e) {
                e.printStackTrace();
            }
            return true;
        }
        return false;
    }

    public final byte getGReason() {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("SELECT `greason` FROM `accounts` WHERE id = ?")) {
            ps.setInt(1, accId);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getByte("greason");
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return 0;
    }

    public byte getGender() {
        return gender;
    }

    public void setGender(byte m) {
        this.gender = m;

        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement("UPDATE accounts SET gender = ? WHERE id = ?")) {
            ps.setByte(1, gender);
            ps.setInt(2, accId);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private void announceDisableServerMessage() {
        if (!this.getWorldServer().registerDisabledServerMessage(player.getId())) {
            sendPacket(PacketCreator.serverMessage(""));
        }
    }

    public void announceServerMessage() {
        sendPacket(PacketCreator.serverMessage(this.getChannelServer().getServerMessage()));
    }

    public synchronized void announceBossHpBar(Monster mm, final int mobHash, Packet packet) {
        long timeNow = System.currentTimeMillis();
        int targetHash = player.getTargetHpBarHash();

        if (mobHash != targetHash) {
            if (timeNow - player.getTargetHpBarTime() >= SECONDS.toMillis(5)) {
                // is there a way to INTERRUPT this annoying thread running on the client that drops the boss bar after some time at every attack?
                announceDisableServerMessage();
                sendPacket(packet);

                player.setTargetHpBarHash(mobHash);
                player.setTargetHpBarTime(timeNow);
            }
        } else {
            announceDisableServerMessage();
            sendPacket(packet);

            player.setTargetHpBarTime(timeNow);
        }
    }

    /**
     * 切图前关闭移动入口；完整序号用于嵌套切图，仅低 8 位写入 v83 协议。
     */
    public int beginFieldMovementTransition() {
        synchronized (fieldMovementLock) {
            fieldMovementReady = false;
            return ++fieldMovementGeneration;
        }
    }

    public void finishFieldMovementTransition(int generation) {
        synchronized (fieldMovementLock) {
            if (fieldMovementGeneration == generation) {
                fieldMovementReady = true;
            }
        }
    }

    /**
     * 校验与坐标更新、广播使用同一把锁，避免校验后又切到另一张地图。
     */
    public void applyFieldMovement(Character mover, int fieldKey, Runnable movement) {
        synchronized (fieldMovementLock) {
            if (!fieldMovementReady || fieldKey != (fieldMovementGeneration & 0xFF)
                    || mover == null || mover != player || mover.getClient() != this || mover.getMap() == null) {
                return;
            }
            movement.run();
        }
    }

    public void sendPacket(Packet packet) {
        announcerLock.lock();
        try {
            ioChannel.writeAndFlush(packet);
        } finally {
            announcerLock.unlock();
        }
    }

    public void announceHint(String msg, int length) {
        sendPacket(PacketCreator.sendHint(msg, length, 10));
        enableActions();
    }

    public void changeChannel(int channel) {
        Server server = Server.getInstance();
        if (player.isBanned()) {
            disconnect(false, false);
            return;
        }
        if (!player.isAlive() || FieldLimit.CANNOTMIGRATE.check(player.getMap().getFieldLimit())) {
            enableActions();
            return;
        } else if (MiniDungeonInfo.isDungeonMap(player.getMapId())) {
            sendPacket(PacketCreator.serverNotice(5, I18nUtil.getMessage("Client.changeChannel.message1")));
            enableActions();
            return;
        }

        String[] socket = Server.getInstance().getInetSocket(this, getWorld(), channel);
        if (socket == null) {
            sendPacket(PacketCreator.serverNotice(1, I18nUtil.getMessage("Client.changeChannel.message2", channel)));
            enableActions();
            return;
        }

        player.closePlayerInteractions();
        player.closePartySearchInteractions();

        player.unregisterChairBuff();
        server.getPlayerBuffStorage().addBuffsToStorage(player.getId(), player.getAllBuffs());
        server.getPlayerBuffStorage().addDiseasesToStorage(player.getId(), player.getAllDiseases());
        player.setDisconnectedFromChannelWorld();
        player.notifyMapTransferToPartner(-1);
        player.removeIncomingInvites();
        player.cancelAllBuffs(true);
        player.cancelAllDebuffs();
        player.cancelBuffExpireTask();
        player.cancelDiseaseExpireTask();
        player.cancelSkillCooldownTask();
        player.cancelQuestExpirationTask();
        //Cancelling magicdoor? Nope
        //Cancelling mounts? Noty

        player.getInventory(InventoryType.EQUIPPED).checked(false); //test
        player.getMap().removePlayer(player);
        player.clearBanishPlayerData();
        player.getClient().getChannelServer().removePlayer(player);

        /*
         saveCharToDB后，数据库中的地图已经保存为ForcedReturnId，如果在当前地图下线，再上线，就会传送到ForcedReturnId对应的地图
         因为玩家登录时会优先取内存中的数据，没有才加载数据库，所以玩家切换频道取的是内存中的数据，而导致没有切换到ForcedReturnId对应的地图
         玩家反馈切换频道不传送ForcedReturnId对应的地图反而比较友好，所以该参数默认为false，想贴近官方可以设置为true
         */
        if (GameConfig.getServerBoolean("change_channel_force_return")) {
            int returnedMapId;
            MapleMap map = player.getMap();
            if (map.getForcedReturnId() != MapId.NONE) {
                returnedMapId = player.getMap().getForcedReturnId();
            } else {
                returnedMapId = player.getHp() < 1 ? map.getReturnMapId() : map.getId();
            }
            player.setMap(getChannelServer((byte) channel).getMapFactory().getMap(returnedMapId));
        }

        setCharacterOnSessionTransitionState(player.getId(), true, channel);
        try {
            sendPacket(PacketCreator.getChannelChange(InetAddress.getByName(socket[0]), Integer.parseInt(socket[1])));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public long getSessionId() {
        return this.sessionId;
    }

    public boolean canRequestCharlist() {
        return lastNpcClick + 877 < Server.getInstance().getCurrentTime();
    }

    public boolean canClickNPC() {
        return lastNpcClick + 500 < Server.getInstance().getCurrentTime();
    }

    public void setClickedNPC() {
        lastNpcClick = Server.getInstance().getCurrentTime();
    }

    public void removeClickedNPC() {
        lastNpcClick = 0;
    }

    public int getVisibleWorlds() {
        return visibleWorlds;
    }

    public void requestedServerlist(int worlds) {
        visibleWorlds = worlds;
        setClickedNPC();
    }

    public void closePlayerScriptInteractions() {
        this.removeClickedNPC();
        NPCScriptManager.getInstance().dispose(this);
        QuestScriptManager.getInstance().dispose(this);
    }

    public boolean attemptCsCoupon() {
        if (csattempt > 2) {
            resetCsCoupon();
            return false;
        }

        csattempt++;
        return true;
    }

    public void resetCsCoupon() {
        csattempt = 0;
    }

    public void enableCSActions() {
        sendPacket(PacketCreator.enableCSUse(player));
    }

    public boolean canBypassPin() {
        return LoginBypassCoordinator.getInstance().canLoginBypass(hwid, accId, false);
    }

    public boolean canBypassPic() {
        return LoginBypassCoordinator.getInstance().canLoginBypass(hwid, accId, true);
    }

    public int getLanguage() {
        return lang;
    }

    public void setLanguage(int lingua) {
        this.lang = lingua;
    }

    /**
     * 通知客户端启用操作，防止假死
     */
    public void enableActions() {
        sendPacket(PacketCreator.enableActions());
    }
}
