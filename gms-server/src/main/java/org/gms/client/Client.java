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

import lombok.Getter;
import org.gms.client.inventory.InventoryType;
import org.gms.config.GameConfig;
import org.gms.constants.game.GameConstants;
import org.gms.constants.id.MapId;
import org.gms.constants.string.ExtendType;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.GameLoginMapper;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.timeout.IdleStateEvent;
import org.gms.net.PacketHandler;
import org.gms.net.PacketProcessor;
import org.gms.net.netty.InvalidPacketHeaderException;
import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.net.netty.ChannelIngress;
import org.gms.net.netty.ChannelOutbox;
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
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.function.Function;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import static java.util.concurrent.TimeUnit.SECONDS;

public class Client extends ChannelInboundHandlerAdapter {
    private static final Logger log = LoggerFactory.getLogger(Client.class);

    public static final int LOGIN_NOTLOGGEDIN = 0;
    public static final int LOGIN_SERVER_TRANSITION = 1;
    public static final int LOGIN_LOGGEDIN = 2;

    private final Type type;
    private final long sessionId;
    private final PacketProcessor packetProcessor;

    private Hwid hwid;
    private String remoteAddress;
    private volatile boolean inTransition;

    private volatile io.netty.channel.Channel ioChannel;
    private volatile ChannelIngress ingress;
    private final ReentrantLock exitLock = new ReentrantLock();
    private Character player;
    private int bossHpTemplateId;
    // 离开视野只影响本观察者，无须持有已销毁的怪物及其所属地图。
    private final Set<Monster> hiddenBossGauges = Collections.newSetFromMap(new WeakHashMap<>());
    private int channel = 1;
    private int accId = -4;
    private InitialLogin initialLogin;
    private volatile boolean loggedIn = false;
    private boolean serverTransition = false;
    private Calendar birthday = null;
    private String accountName = null;
    private int world;
    private volatile long lastPong;
    private int gmlevel;
    private Set<String> macs = new HashSet<>();
    private Map<String, ScriptEngine> engines = new ConcurrentHashMap<>(); // 2026-12-05 热重载线程安全
    private volatile byte characterSlots = 3;
    private volatile long lastSlotPurchaseNanos;
    private byte loginattempt = 0;
    private String pin = "";
    private int pinattempt = 0;
    private String pic = "";
    private int picattempt = 0;
    private byte csattempt = 0;
    private byte gender = -1;
    private boolean disconnecting = false;
    private record DisconnectRequest(boolean shutdown, boolean cashshop) {}
    private volatile DisconnectRequest requestedDisconnect;
    private final Semaphore actionsSemaphore = new Semaphore(7);
    private final Lock lock = new ReentrantLock(true);
    private final Lock encoderLock = new ReentrantLock(true);
    private volatile ChannelOutbox outbox;
    private final Lock announcerLock = new ReentrantLock(true);
    // thanks Masterrulax & try2hack for pointing out a bottleneck issue with shared locks, shavit for noticing an opportunity for improvement
    private Calendar tempBanCalendar;
    private int votePoints;
    private int voteTime = -1;
    private int visibleWorlds;
    private long lastNpcClick;
    private volatile long lastPacket = System.currentTimeMillis();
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

    /** 在事件循环完成协议和出站管道装配，业务线程不再依赖可能已经移除的上下文。 */
    public void bindTransport(ChannelHandlerContext ctx, ChannelIngress ingress) {
        final io.netty.channel.Channel channel = ctx.channel();
        this.ingress = ingress;
        this.remoteAddress = getRemoteAddress(channel);
        this.ioChannel = channel;
        if (type == Type.CHANNEL) {
            var queue = new ChannelOutbox(channel);
            ctx.pipeline().addBefore(ctx.name(), "ChannelOutbox", queue);
            outbox = queue;
        }
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        if (!ctx.channel().isActive()) return;
        if (ioChannel == null) bindTransport(ctx, null);
        if (!Server.getInstance().isOnline()) {
            closeSession();
            return;
        }

        // 2026-12-10：握手完成、ioChannel 绑定后立刻下发登录配置（CLIENT_CONFIG 0x37A0）。
        // 此时 pipeline 已装好 PacketCodec（initChannel 早于 channelActive），包会被正常加密；
        // 登录页 4 个按钮在用户认证前即可用服务端下发的 URL / 商城开关。
        sendPacket(PacketCreator.getClientConfig());
    }

    private static String getRemoteAddress(io.netty.channel.Channel channel) {
        String remoteAddress = "null";
        try {
            remoteAddress = ((InetSocketAddress) channel.remoteAddress()).getAddress().getHostAddress();
        } catch (NullPointerException npe) {
            log.warn("无法获取客户端的远程地址", npe);
        }

        return remoteAddress;
    }

    // 0x0E 包含开店或现金交易的生日验证。任何长度都不能落入明文调试、监控与异常日志。
    static boolean containsTradeBirthday(short opcode, InPacket packet) {
        if (opcode != RecvOpcode.PLAYER_INTERACTION.getValue() || packet.available() == 0) return false;
        int pos = packet.getPosition();
        byte mode = packet.readByte();
        packet.seek(pos);
        return mode == 0x0E;
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        Character current = player;
        if (current != null && current.requiresMerchantReload()) {
            closeSession();
            return;
        }
        if (!(msg instanceof InPacket packet)) {
            log.warn("收到无效封包: {}", msg);
            return;
        }

        short opcode = packet.readShort();
        final PacketHandler handler = packetProcessor.getHandler(opcode);

        final boolean privatePacket = containsTradeBirthday(opcode, packet);
        if (!privatePacket && GameConfig.getServerBoolean("use_debug_show_rcvd_packet") && !LoggingUtil.isIgnoredRecvPacket(opcode)) {
            log.info("收到封包 包头ID [{}] 内容： {}", String.format("0x%02X", opcode),packet);
        }

        if (handler != null && handler.validateState(this)) {
            try {
                ThreadLocalUtil.setCurrentClient(this);
                if (!privatePacket) MonitoredChrLogger.logPacketIfMonitored(this, opcode, packet.getBytes());
                handler.handlePacket(packet, this);
            } catch (final Throwable t) {
                final String chrInfo = player != null ? player.getName() + " 地图 [" + player.getMap().getMapName() + "] (" + player.getMapId() + ")" : "?";
                log.warn("封包处理器 {} 出错. 账号 {}, 玩家 {}. 封包: {}", handler.getClass().getSimpleName(),
                        getAccountName(), chrInfo, privatePacket ? "[redacted]" : packet, t);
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
            closeSession();
        }
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        closeMapleSession();
    }

    private void closeMapleSession() {
        // 若管理员正在同步强退，此回调必须等其离线存档结束，频道才可释放地图。
        exitLock.lock();
        try {
            finishMapleSession();
        } finally {
            exitLock.unlock();
        }
    }

    private void finishMapleSession() {
        switch (type) {
            case LOGIN -> SessionCoordinator.getInstance().closeLoginSession(this);
            case CHANNEL -> SessionCoordinator.getInstance().closeSession(this, null);
        }

        try {
            // client freeze issues on session transition states found thanks to yolinlin, Omo Oppa, Nozphex
            var request = requestedDisconnect;
            boolean shutdown = ingress != null && ingress.shuttingDown();
            if ((!inTransition || request != null) && ioChannel != null) {
                // 正式入口已在独立消费者中，离线存档也占用本会话名额直到完成。
                if (ingress != null) {
                    if (canDisconnect()) {
                        disconnectInternal(shutdown || request != null && request.shutdown(), request != null && request.cashshop());
                    }
                } else {
                    disconnect(false, false);
                }
            }
        } catch (Throwable t) {
            log.warn("账号卡住", t);
        } finally {
            closeSession();
        }
    }

    public void updateLastPacket() {
        lastPacket = System.currentTimeMillis();
    }

    public long getLastPacket() {
        return lastPacket;
    }

    private void stopIngress() {
        var input = ingress;
        if (input != null) input.stopAccepting();
    }

    public void closeSession() {
        stopIngress();
        var queue = outbox;
        if (queue != null) queue.finish();
        else if (ioChannel != null) ioChannel.close();
    }

    public void disconnectSession() {
        stopIngress();
        if (ioChannel != null) ioChannel.disconnect();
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
        bossHpTemplateId = 0;
        this.sysRescue = new SystemRescue();
    }

    public AbstractPlayerInteraction getAbstractPlayerInteraction() {
        return new AbstractPlayerInteraction(this);
    }

    public void sendCharList(int server) {
        this.sendPacket(PacketCreator.getCharList(this, server, 0));
    }

    /** 列表查询失败或某个完整存档加载失败时，不能把空列表或部分角色发给选角页。 */
    public Optional<List<Character>> loadCharacters(int serverId) {
        List<GameLoginMapper.CharacterRow> rows =
                accountData("characters", mapper -> mapper.characters(getAccID(), serverId), null);
        if (rows == null) return Optional.empty();

        List<Character> chars = new ArrayList<>(rows.size());
        for (var row : rows) {
            var character = Character.loadCharFromDB(row.id(), this, false);
            if (character == null) return Optional.empty();
            chars.add(character);
        }
        return Optional.of(chars);
    }

    public List<String> loadCharacterNames(int worldId) {
        List<String> chars = new ArrayList<>(15);
        for (var cni : loadCharactersInternal(worldId)) {
            chars.add(cni.name());
        }
        return chars;
    }

    // 独立读写沿用原有短连接边界。首次登录和换线的复合操作显式传入同一连接。
    private static <T> T accountData(String operation, Function<GameLoginMapper, T> action, T onFailure) {
        try (Connection con = DatabaseConnection.getConnection()) {
            return BorrowedMapper.call(con, GameLoginMapper.class, action);
        } catch (SQLException e) {
            log.warn(I18nUtil.getLogMessage("GameStore.failure"), operation, e.getSQLState());
            return onFailure;
        }
    }

    private List<GameLoginMapper.CharacterRow> loadCharactersInternal(int worldId) {
        return accountData("characters", mapper -> mapper.characters(getAccID(), worldId), List.of());
    }

    public boolean isLoggedIn() {
        return loggedIn;
    }

    public boolean hasBannedIP() {
        return accountData("bannedIp", mapper -> mapper.bannedIp(remoteAddress), false);
    }

    public int getVoteTime() {
        if (voteTime == -1) {
            Integer value = accountData("voteTime", mapper -> mapper.voteTime(accountName), null);
            if (value != null) voteTime = value;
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
        return hwid != null && accountData("bannedHwid", mapper -> mapper.bannedHwid(hwid.hwid()), false);
    }

    public boolean hasBannedMac() {
        return !macs.isEmpty() && accountData("bannedMac", mapper -> mapper.bannedMac(macs), false);
    }

    public void banHWID() {
        accountData("banHwid", mapper -> {
            if (hwid == null) {
                String stored = mapper.hwid(accId);
                if (stored == null || stored.isBlank()) return 0;
                hwid = new Hwid(stored);
            }
            return mapper.banHwid(hwid.hwid());
        }, 0);
    }

    public void banMacs() {
        accountData("banMacs", mapper -> {
            if (macs.isEmpty()) {
                String stored = mapper.macs(accId);
                if (stored == null || stored.isBlank()) return 0;
                for (String mac : stored.split(", ")) {
                    if (!mac.isEmpty()) macs.add(mac);
                }
            }
            var filters = mapper.macFilters();
            var denied = macs.stream().filter(mac -> filters.stream().noneMatch(mac::matches)).toList();
            return denied.isEmpty() ? 0 : mapper.banMacs(String.valueOf(getAccID()), denied);
        }, 0);
    }

    public int finishLogin() {
        encoderLock.lock();
        try {
            InitialLogin verified = initialLogin;
            initialLogin = null;
            var coordinator = SessionCoordinator.getInstance();
            if (type != Type.LOGIN || verified == null || loggedIn || !coordinator.reserveInitialLogin(this)) return 7;
            try (Connection con = DatabaseConnection.getConnection()) {
                if (!verified.claim(con, accId, Server.getInstance().getCurrentTime())) return 7;
                serverTransition = false;
                loggedIn = true;
                return 0;
            } catch (SQLException e) {
                log.warn("首次登录状态提交失败，SQLState={}", e.getSQLState());
                loggedIn = false;
                return 7;
            } finally {
                if (!loggedIn) coordinator.releaseOnlineClient(this);
            }
        } finally {
            encoderLock.unlock();
        }
    }

    public boolean migrateLoginPassword(String newHash) {
        InitialLogin verified = initialLogin;
        initialLogin = null;
        if (verified == null) return false;
        try (Connection con = DatabaseConnection.getConnection()) {
            initialLogin = verified.migrate(con, accId, newHash);
            return initialLogin != null;
        } catch (SQLException e) {
            initialLogin = null;
            log.warn("首次登录口令升级失败，SQLState={}", e.getSQLState());
            return false;
        }
    }

    public void cancelInitialLogin() {
        initialLogin = null;
    }

    public void setPin(String pin) {
        this.pin = pin;
        accountData("changePin", mapper -> mapper.changePin(accId, pin), 0);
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
        accountData("changePic", mapper -> mapper.changePic(accId, pic), 0);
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
        initialLogin = null;
        InitialLogin verified = null;
        int loginok = 5;

        loginattempt++;
        if (loginattempt > 4) {
            loggedIn = false;
            SessionCoordinator.getInstance().closeSession(this, false);
            return 6;   // thanks Survival_Project for finding out an issue with AUTOMATIC_REGISTER here
        }

        GameLoginMapper.Login row;
        accId = -2;
        try (Connection con = DatabaseConnection.getConnection()) {
            row = BorrowedMapper.call(con, GameLoginMapper.class, mapper -> mapper.lookup(login));
            if (row != null) {
                accId = row.getId();
                if (accId <= 0) return 15;
                if (row.getBanned() == 1) return 3;
                // 首次登录不调用换线用的 getLoginState，不能消费其他客户端正在使用的过渡状态。
                int state = row.getState();
                if (state != LOGIN_NOTLOGGEDIN
                        && !SessionCoordinator.getInstance().isAccountOnline(accId)
                        && !Server.getInstance().hasActiveLogin(accId)
                        && InitialLogin.releaseStale(con, accId, state, row.getLastLogin(),
                                Server.getInstance().getCurrentTime())) {
                    row.setState(LOGIN_NOTLOGGEDIN);
                }
            }
        } catch (SQLException e) {
            log.warn(I18nUtil.getLogMessage("GameStore.failure"), "lookup", e.getSQLState());
            return 8;
        }

        // 口令校验不占用连接，后续认领以初始快照再次校验账号状态、口令和资料版本。
        if (row == null) {
            accId = -3;
        } else {
            gmlevel = 0;
            pin = row.getPin();
            pic = row.getPic();
            gender = row.getGender();
            characterSlots = row.getSlots();
            lang = row.getLanguage();
            String passhash = row.getPassword();
            byte tos = row.getTos();
            birthday = Calendar.getInstance();
            if (row.getBirthday() != null) birthday.setTime(row.getBirthday());
            int priorState = row.getState();
            if (priorState > LOGIN_NOTLOGGEDIN) { // already loggedin
                loggedIn = false;
                loginok = 7;
            } else if (passhash == null || passhash.isEmpty()) {
                return 4;
            } else if (GameConfig.getServerBoolean("use_debug") && GameConfig.getServerBoolean("no_password")) {
                initialLogin = new InitialLogin(accId, passhash, row.getProfileVersion());
                return 0;
            } else if (passhash.startsWith("$2")) {
                var input = ingress;
                if (input != null && (type != Type.LOGIN || !isSessionActive())) return 8;
                LoginVerification.Result check = LoginVerification.verify(input, pwd, passhash);
                if (check == LoginVerification.Result.BUSY
                        || input != null && (!isSessionActive() || input.shuttingDown())) return 8;
                if (check == LoginVerification.Result.MATCH) {
                    loginok = (tos == 0) ? 23 : 0;
                } else {
                    loggedIn = false;
                    loginok = 4;
                }
            } else if (pwd.equals(passhash) || checkHash(passhash, "SHA-1", pwd) || checkHash(passhash, "SHA-512", pwd)) {
                // thanks GabrielSin for detecting some no-bcrypt inconsistencies here
                loginok = (tos == 0) ? (!GameConfig.getServerBoolean("bcrypt_migration") ? 23 : -23) : (!GameConfig.getServerBoolean("bcrypt_migration") ? 0 : -10); // migrate to bcrypt
            } else {
                loggedIn = false;
                loginok = 4;
            }
            if (loginok == 0 || loginok == 23 || loginok == -10 || loginok == -23) {
                verified = new InitialLogin(accId, passhash, row.getProfileVersion());
            }
        }

        if (loginok == 0 || loginok == 4) {
            AntiMulticlientResult res = SessionCoordinator.getInstance().attemptLoginSession(this, hwid, accId, loginok == 4);  //loginok == 4，但是会导致限制多开参数 deterred_multi_client == true 时密码错误一次返回REMOTE_REACHED_LIMIT，需要重开客户端

            return switch (res) {
                case SUCCESS -> {
                    if (loginok == 0) {
                        loginattempt = 0;
                        initialLogin = verified;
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
            initialLogin = verified;
            return loginok;
        }
    }

    public Calendar getTempBanCalendarFromDB() {
        final Calendar lTempban = Calendar.getInstance();

        Timestamp tempban = accountData("tempBan", mapper -> mapper.tempBan(getAccID()), null);
        if (tempban == null || tempban.toLocalDateTime().equals(DefaultDates.getTempban())) return null;
        lTempban.setTimeInMillis(tempban.getTime());
        tempBanCalendar = lTempban;
        return lTempban;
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
            throw new RuntimeException("IP地址格式无效。");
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

        accountData("changeHwid", mapper -> mapper.changeHwid(accId, hwid.hwid()), 0);
    }

    public void updateMacs(String macData) {
        macs.addAll(Arrays.asList(macData.split(", ")));
        accountData("changeMacs", mapper -> mapper.changeMacs(accId, String.join(", ", macs)), 0);
    }

    public void setAccID(int id) {
        this.accId = id;
    }

    public int getAccID() {
        return accId;
    }

    public void updateLoginState(int newState) {
        // rules out possibility of multiple account entries
        if (newState == LOGIN_LOGGEDIN) {
            SessionCoordinator.getInstance().updateOnlineClient(this);
        }

        // 登录/频道断开可能先收到 Netty 回调，再异步落盘。旧连接无权清掉新连接已取得的登录态。
        boolean orphan = newState == LOGIN_NOTLOGGEDIN && !SessionCoordinator.getInstance().ownsOnlineClient(this);
        // 保留游戏时钟，以免数据库时间与客户端换线超时判定不一致。
        accountData("changeState", mapper -> mapper.changeState(getAccID(), newState,
                new Timestamp(Server.getInstance().getCurrentTime()), orphan), 0);

        if (newState == LOGIN_NOTLOGGEDIN) {
            loggedIn = false;
            serverTransition = false;
            SessionCoordinator.getInstance().releaseOnlineClient(this);
            setAccID(0);
        } else {
            serverTransition = (newState == LOGIN_SERVER_TRANSITION);
            loggedIn = !serverTransition;
        }
    }

    public int getLoginState() {  // 0 = LOGIN_NOTLOGGEDIN, 1= LOGIN_SERVER_TRANSITION, 2 = LOGIN_LOGGEDIN
        try (Connection con = DatabaseConnection.getConnection()) {
            int id = getAccID();
            var row = BorrowedMapper.call(con, GameLoginMapper.class, mapper -> mapper.session(id));
            if (row == null) throw new RuntimeException("获取登录状态-客户端账号：" + id);
            birthday = Calendar.getInstance();
            if (row.getBirthday() != null) birthday.setTime(row.getBirthday());

            int state = row.getState();
            if (state == LOGIN_SERVER_TRANSITION) {
                Timestamp observed = row.getLastLogin();
                long now = Server.getInstance().getCurrentTime();
                if (observed == null || observed.getTime() + 30_000 < now) {
                    if (InitialLogin.releaseStale(con, id, state, observed, now)) {
                        serverTransition = false;
                        SessionCoordinator.getInstance().releaseOnlineClient(this);
                    }
                    state = LOGIN_NOTLOGGEDIN;
                } else {
                    // 只消费读取到的那次换线。直接占用在线态，避免先置 0 留出并发登录窗口。
                    int claimed = BorrowedMapper.call(con, GameLoginMapper.class,
                            mapper -> mapper.claimTransition(id, observed, new Timestamp(now)));
                    if (claimed != 1) state = LOGIN_NOTLOGGEDIN;
                }
            }
            // 仍由频道握手调用 updateLoginState 完成本客户端的内存注册。
            loggedIn = state == LOGIN_LOGGEDIN;
            return state;
        } catch (SQLException e) {
            loggedIn = false;
            log.warn(I18nUtil.getLogMessage("GameStore.failure"), "session", e.getSQLState());
            throw new RuntimeException("登录状态");
        }
    }

    public boolean checkBirthDate(Calendar date) {
        return date.get(Calendar.YEAR) == birthday.get(Calendar.YEAR) && date.get(Calendar.MONTH) == birthday.get(Calendar.MONTH) && date.get(Calendar.DAY_OF_MONTH) == birthday.get(Calendar.DAY_OF_MONTH);
    }

    private void removePartyPlayer(World wserv) {
        MapleMap map = player.getMap();
        final Party party = player.getParty();
        final int idz = player.getId();

        if (party != null) {
            final PartyCharacter chrp = new PartyCharacter(player);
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

    private void removePlayer(World wserv, boolean serverTransition) {
        try {
            player.setDisconnectedFromChannelWorld();
            player.notifyMapTransferToPartner(-1);
            player.removeIncomingInvites();
            player.cancelAllBuffs(true);

            player.closePlayerInteractions();
            player.closePartySearchInteractions();

            if (!serverTransition) {    // thanks MedicOP for detecting an issue with party leader change on changing channels
                removePartyPlayer(wserv);

                EventInstanceManager eim = player.getEventInstance();
                if (eim != null) {
                    eim.playerDisconnected(player);
                }

                if (player.getMonsterCarnival() != null) {
                    player.getMonsterCarnival().playerDisconnected(getPlayer().getId());
                }

                if (player.getAriantColiseum() != null) {
                    player.getAriantColiseum().playerDisconnected(getPlayer());
                }
            }

        } catch (final Throwable t) {
            log.error("账号卡住 (玩家清理)", t);
        }

        player.exitChannelActivity(player.channelActivity());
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
            log.error("账号卡住 (地图移除)", t);
        }
    }

    public final void disconnect(final boolean shutdown, final boolean cashshop) {
        if (ingress != null) {
            // 业务主动下线同样经过 channelInactive，避免另一任务与当前封包并发清角色。
            synchronized (this) {
                if (disconnecting || requestedDisconnect != null) return;
                requestedDisconnect = new DisconnectRequest(shutdown, cashshop);
            }
            closeSession();
            return;
        }
        if (canDisconnect()) {
            ThreadManager.getInstance().newTask(() -> disconnectInternal(shutdown, cashshop));
        }
    }

    public final void forceDisconnect() {
        var input = ingress;
        if (input != null) {
            // 旧连接若仍在结算，保留它的账号名额直到本次业务和离线存档真正结束。
            input.stopAccepting();
            if (input.hasInFlight()) {
                disconnect(true, false);
                return;
            }
        }
        if (!exitLock.tryLock()) return;
        try {
            if (canDisconnect()) {
                try {
                    disconnectInternal(true, false);
                } finally {
                    if (ingress != null) closeSession();
                }
            }
        } finally {
            exitLock.unlock();
        }
    }

    /**
     * 2026-12-20: 该 Client 的底层 Netty 会话是否仍然活跃。
     * 用于判断 onlineClients 里存的会话是真在线还是陈旧残留（客户端进程已退出但
     * onlineClients 未清理）。ioChannel.isActive() 是 Netty 权威连接状态。
     */
    public boolean isSessionActive() {
        return ioChannel != null && ioChannel.isActive();
    }

    public void timeoutDisconnect() {
        if (ingress != null) disconnect(false, true);
        else disconnectInternal(false, true);
    }

    private synchronized boolean canDisconnect() {
        if (disconnecting) {
            return false;
        }

        disconnecting = true;
        stopIngress();
        return true;
    }

    private void disconnectInternal(boolean shutdown, boolean cashshop) {//once per Client instance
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
                removePlayer(wserv, this.serverTransition);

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
                log.error("账号卡住", e);
            } finally {
                if (!this.serverTransition) {
                    if (chrg != null) {
                        chrg.setCharacter(null);
                    }
                    wserv.removePlayer(player);
                    //getChannelServer().removePlayer(player); already being done

                    player.saveCooldowns();
                    player.cancelAllDebuffs();
                    // [TMS282] 双爆/双倍经验卡重登保持：rate 本体写入 extend_value，
                    // 与 Character.applySavedRateOrElse(:6762) 读取口径一致（覆盖式恢复，不重复叠加）。
                    String rateExtendId = String.valueOf(player.getId());
                    String rateExtendType = ExtendType.CHARACTER_EXTEND.getType();
                    ExtendUtil.saveOrUpdateExtendValue(rateExtendId, rateExtendType, "expRate", String.valueOf(player.getExpRate()));
                    ExtendUtil.saveOrUpdateExtendValue(rateExtendId, rateExtendType, "mesoRate", String.valueOf(player.getMesoRate()));
                    ExtendUtil.saveOrUpdateExtendValue(rateExtendId, rateExtendType, "dropRate", String.valueOf(player.getDropRate()));
                    // [TMS282] 全职业主动技能 buff 重登保持：下线前把 character 的所有来源 buff
                    // （含队友加的）序列化到 extend_value。getAllBuffs() 按 sourceid 去重，
                    // getBuffSourceId() 为带符号值（技能 buff 为正、道具 buff 为负）；
                    // 本需求仅覆盖职业主动技能，故跳过 sourceid<=0（道具/无效项）。
                    // 格式：extendName="all_buffs", extendValue="sourceid:usedTime|sourceid:usedTime|..."
                    try {
                        StringBuilder allBuffsValue = new StringBuilder();
                        for (org.gms.net.server.PlayerBuffValueHolder holder : player.getAllBuffs()) {
                            int srcId = holder.effect.getBuffSourceId();
                            if (srcId <= 0) {
                                continue; // 跳过道具 buff / 无效 sourceid，仅存主动技能 buff
                            }
                            if (allBuffsValue.length() > 0) {
                                allBuffsValue.append('|');
                            }
                            allBuffsValue.append(srcId).append(':').append(holder.usedTime);
                        }
                        ExtendUtil.saveOrUpdateExtendValue(rateExtendId, rateExtendType, "all_buffs", allBuffsValue.toString());
                    } catch (Exception e) {
                        log.warn("[TMS282] 保存全职业 buff 到 extend_value 失败", e);
                    }
                    player.saveCharToDB(true);
                    // 2026-12-24 元素属性伤害系统：下线清理元素内存缓存（DB 已持久化）
                    try {
                        var elementalService = org.gms.combat.element.ElementalEnchantService.getInstance();
                        if (elementalService != null) elementalService.onLogout(player.getId());
                    } catch (Exception ignored) {
                    }

                    player.logOff();
                    if (GameConfig.getServerBoolean("instant_name_change")) {
                        player.doPendingNameChange();
                    }
                    clear();
                } else {
                    getChannelServer().removePlayer(player);

                    player.saveCooldowns();
                    player.cancelAllDebuffs();
                    player.saveCharToDB();
                }
            }
        }

        SessionCoordinator.getInstance().closeSession(this, false);

        if (!serverTransition && isLoggedIn()) {
            updateLoginState(Client.LOGIN_NOTLOGGEDIN);

            clear();
        } else {
            // 未取得会话的登录端断开，不能把其他客户端已提交的登录状态清零。
            if ((type != Type.LOGIN || serverTransition) && !Server.getInstance().hasCharacteridInTransition(this)) {
                updateLoginState(Client.LOGIN_NOTLOGGEDIN);
            }

            engines = null; // thanks Tochi for pointing out a NPE here
        }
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
        this.updateLoginState(Client.LOGIN_SERVER_TRANSITION);
        this.inTransition = true;
        Server.getInstance().setCharacteridInTransition(this, cid);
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
                        log.info("由于空闲而断开连接 {}。原因：{}", remoteAddress, event.state());
//                        updateLoginState(Client.LOGIN_NOTLOGGEDIN);
//                        disconnectSession();
                        // 按正常的规则去移除这个客户端，避免client被close了，但是对象还在内存中引发后续报错
                        // 定时器只请求关闭，离线逻辑与在途业务由同一消费者依序完成。
                        closeSession();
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
        // 2026-12-06: ConcurrentHashMap禁止null key/value；脚本不存在时engine为null,直接put会NPE。
        if (name == null || e == null || engines == null) return;
        engines.put(name, e);
    }

    public ScriptEngine getScriptEngine(String name) {
        return engines.get(name);
    }

    public void removeScriptEngine(String name) {
        engines.remove(name);
    }

    // 2026-12-05 NPC脚本热重载：按前缀移除缓存的GraalJS引擎（keySet().removeIf线程安全）。
    public void removeScriptEnginesByPrefix(String prefix) {
        engines.keySet().removeIf(k -> k.startsWith(prefix));
    }

    public NPCConversationManager getCM() {
        return NPCScriptManager.getInstance().getCM(this);
    }

    public QuestActionManager getQM() {
        return QuestScriptManager.getInstance().getQM(this);
    }

    public boolean acceptToS() {
        if (accountName == null || initialLogin == null) return true;
        try (Connection con = DatabaseConnection.getConnection()) {
            if (initialLogin.acceptTerms(con, accId)) return false;
        } catch (SQLException e) {
            log.warn("首次登录确认条款失败，SQLState={}", e.getSQLState());
        }
        initialLogin = null;
        return true;
    }

    public void checkChar(int accid) {  /// issue with multiple chars from same account login found by shavit, resinate
        if (!GameConfig.getServerBoolean("use_character_account_check")) {
            return;
        }

        for (World w : Server.getInstance().getWorlds()) {
            for (Character chr : w.getPlayerStorage().getAllCharacters()) {
                if (accid == chr.getAccountId()) {
                    log.warn("玩家 {} 已从世界 {} 中删除。可能存在重复尝试。", chr.getName(), GameConstants.WORLD_NAMES[w.getId()]);
                    chr.getClient().forceDisconnect();
                    w.getPlayerStorage().removePlayer(chr.getId());
                }
            }
        }
    }

    public int getVotePoints() {
        Integer points = accountData("votePoints", mapper -> mapper.votePoints(accId), null);
        votePoints = points == null ? 0 : points;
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
        accountData("changeVotePoints", mapper -> mapper.changeVotePoints(accId, votePoints), 0);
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

    private static boolean checkHash(String hash, String type, String password) {
        try {
            MessageDigest digester = MessageDigest.getInstance(type);
            digester.update(password.getBytes(StandardCharsets.UTF_8), 0, password.length());
            return HexTool.toHexString(digester.digest()).replace(" ", "").toLowerCase().equals(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("对字符串进行编码失败", e);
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
        return characterSlots < GameConstants.MAX_CHARACTER_SLOTS;
    }

    /** 083 扩栏包没有请求号，避免同一连接紧邻的重复点击。持久化另有账户原值校验。 */
    public boolean slotPurchaseReady() {
        long last = lastSlotPurchaseNanos;
        return (last == 0 || System.nanoTime() - last >= 1_500_000_000L)
                && SessionCoordinator.getInstance().ownsOnlineClient(this);
    }

    public void recordSlotPurchase() {
        lastSlotPurchaseNanos = System.nanoTime();
    }

    public final byte getGReason() {
        Byte reason = accountData("banReason", mapper -> mapper.banReason(accId), null);
        return reason == null ? 0 : reason;
    }

    public byte getGender() {
        return gender;
    }

    public void setGender(byte m) {
        this.gender = m;

        accountData("changeGender", mapper -> mapper.changeGender(accId, gender), 0);
    }

    private void announceDisableServerMessage() {
        if (!this.getWorldServer().registerDisabledServerMessage(player.getId())) {
            sendPacket(PacketCreator.serverMessage(""));
        }
    }

    public void announceServerMessage() {
        sendPacket(PacketCreator.serverMessage(this.getChannelServer().getServerMessage()));
    }

    public synchronized void showBossHpBarOnSpawn(Monster mm) {
        hiddenBossGauges.remove(mm);
        announceBossHpBar(mm, mm.hashCode(), mm.makeBossHPBarPacket());
    }

    public synchronized void hideBossHpBar(Monster mm) {
        if (player == null || (mm.getMap() != null && mm.getMap() != player.getMap())) return;
        hiddenBossGauges.add(mm);
        sendPacket(mm.makeBossHPClearPacket());
    }

    // 保留旧广播接口。进入本客户端锁之前的快照可能早于重入视野、后续伤害或治疗。
    public synchronized void announceBossHpBar(Monster mm, final int mobHash, Packet ignoredSnapshot) {
        if (player == null || (mm.getMap() != null && mm.getMap() != player.getMap())) return;
        // 广播前已生成的正血快照可能晚于死亡/清退到达。与清条共用本客户端锁，按当前状态重建零血包。
        if (!mm.isAlive() || mm.isBossGaugeRetired()) {
            sendPacket(mm.makeBossHPClearPacket());
            return;
        }
        if (hiddenBossGauges.contains(mm)) return;
        long timeNow = System.currentTimeMillis();
        int targetHash = player.getTargetHpBarHash();
        if (mobHash != targetHash) {
            int id = mm.getId();
            boolean phase = (id >= 8900100 && id <= 8900102) || (id >= 8920100 && id <= 8920103);
            if (!phase && timeNow - player.getTargetHpBarTime() < SECONDS.toMillis(5)) {
                // 同模板的其他实例只同步血条，不抢当前仇恨目标，不重置 5 秒窗口。
                if (mm.getObjectId() > 0 && id == bossHpTemplateId) sendPacket(mm.makeBossHPBarPacket());
                return;
            }
            player.setTargetHpBarHash(mobHash);
        }
        bossHpTemplateId = mm.getId();
        announceDisableServerMessage();
        sendPacket(mm.makeBossHPBarPacket());
        player.setTargetHpBarTime(timeNow);
    }

    public void sendPacket(Packet packet) {
        var queue = outbox;
        if (queue != null) {
            queue.offer(packet);
            return;
        }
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
            sendPacket(PacketCreator.serverNotice(5, "在迷你地牢内时，更改频道或进入现金商店或拍卖行将被禁用。"));
            enableActions();
            return;
        }

        String[] socket = Server.getInstance().getInetSocket(this, getWorld(), channel);
        if (socket == null) {
            sendPacket(PacketCreator.serverNotice(1, "频道 " + channel + " 当前已禁用。请尝试其他频道。"));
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
        player.exitChannelActivity(player.channelActivity());
        player.getMap().removePlayer(player);
        player.clearBanishPlayerData();
        player.getClient().getChannelServer().removePlayer(player);

        player.saveCharToDB();


        player.setSessionTransitionState();
        try {
            sendPacket(PacketCreator.getChannelChange(InetAddress.getByName(socket[0]), Integer.parseInt(socket[1])));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public long getSessionId() {
        return this.sessionId;
    }

    // 2026-11-29 NPC 对话提速：Server.getCurrentTime() 是每 tick 跳 update_interval
    // （默认 777ms）的量化时钟，用它做 500ms NPC 冷却门会把实际等待拖到 ~1.28s。
    // 统一改读 wall clock（System.currentTimeMillis()），与 dispose() 写 npcCd 的
    // 时钟基准一致（npcCd 也是 wall clock），消除量化 + 两套时钟混用。
    public boolean canRequestCharlist() {
        return lastNpcClick + 877 < System.currentTimeMillis();
    }

    public boolean canClickNPC() {
        return lastNpcClick + 500 < System.currentTimeMillis();
    }

    public void setClickedNPC() {
        lastNpcClick = System.currentTimeMillis();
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
