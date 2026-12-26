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
package org.gms.net.server.handlers.login;

import org.gms.client.Client;
import org.gms.client.DefaultDates;
import org.gms.config.GameConfig;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.GameLoginMapper;
import org.gms.net.PacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.net.server.Server;
import org.gms.net.server.coordinator.session.Hwid;
import org.gms.util.BCrypt;
import org.gms.util.DatabaseConnection;
import org.gms.util.HexTool;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.slf4j.LoggerFactory;

import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Calendar;

public final class LoginPasswordHandler implements PacketHandler {

    @Override
    public boolean validateState(Client c) {
        return !c.isLoggedIn();
    }

    @Override
    public final void handlePacket(InPacket p, Client c) {
        String remoteHost = c.getRemoteAddress();
        if (remoteHost.contentEquals("null")) {
            c.sendPacket(PacketCreator.getLoginFailed(14));          // thanks Alchemist for noting remoteHost could be null
            return;
        }

        String login = p.readString();
        String pwd = p.readString();
        c.setAccountName(login);

        p.skip(6);   // localhost masked the initial part with zeroes...
        byte[] hwidNibbles = p.readBytes(4);
        Hwid hwid = new Hwid(HexTool.toCompactHexString(hwidNibbles));
        int loginok = c.login(login, pwd, hwid);

        if (GameConfig.getServerBoolean("automatic_register") && loginok == 5) {
            try {
                // 在获取连接前完成耗时的口令处理。并发注册同名账号后仍须重新走正常登录验证。
                String hash = GameConfig.getServerBoolean("bcrypt_migration")
                        ? BCrypt.hashpw(pwd, BCrypt.gensalt(12)) : BCrypt.hashpwSHA512(pwd);
                var account = new GameLoginMapper.NewAccount(login, hash, Date.valueOf(DefaultDates.getBirthday()),
                        Timestamp.valueOf(DefaultDates.getTempban()));
                try (Connection con = DatabaseConnection.getConnection()) {
                    int rows = BorrowedMapper.call(con, GameLoginMapper.class, mapper -> mapper.register(account));
                    c.setAccID(rows == 1 && account.getId() != null ? account.getId() : -1);
                }
            } catch (SQLException | NoSuchAlgorithmException e) {
                c.setAccID(-1);
                LoggerFactory.getLogger(LoginPasswordHandler.class).warn(I18nUtil.getLogMessage("GameStore.failure"),
                        "register", e instanceof SQLException sql ? sql.getSQLState() : e.getClass().getSimpleName());
            } finally {
                loginok = c.login(login, pwd, hwid);
            }
        }

        if (loginok == 8 && !c.isSessionActive()) {
            c.cancelInitialLogin();
            return;
        }

        if (GameConfig.getServerBoolean("bcrypt_migration") && (loginok <= -10)) { // -10 means migration to bcrypt, -23 means TOS wasn't accepted
            boolean migrated = c.migrateLoginPassword(BCrypt.hashpw(pwd, BCrypt.gensalt(12)));
            loginok = migrated ? (loginok == -10 ? 0 : 23) : 7;
        }

        if (c.hasBannedIP() || c.hasBannedMac()) {
            c.cancelInitialLogin();
            c.sendPacket(PacketCreator.getLoginFailed(3));
            return;
        }
        Calendar tempban = c.getTempBanCalendarFromDB();
        if (tempban != null) {
            if (tempban.getTimeInMillis() > Calendar.getInstance().getTimeInMillis()) {
                c.cancelInitialLogin();
                c.sendPacket(PacketCreator.getTempBan(tempban.getTimeInMillis(), c.getGReason()));
                return;
            }
        }
        if (loginok == 3) {
            c.sendPacket(PacketCreator.getPermBan(c.getGReason()));//crashes but idc :D
            return;
        } else if (loginok != 0) {
            c.sendPacket(PacketCreator.getLoginFailed(loginok));
            return;
        }
        if (c.finishLogin() == 0) {
            c.checkChar(c.getAccID());
            login(c);
        } else {
            c.sendPacket(PacketCreator.getLoginFailed(7));
        }
    }

    private static void login(Client c) {
        c.sendPacket(PacketCreator.getAuthSuccess(c));//why the fk did I do c.getAccountName()?
        // 2026-12-10：认证成功后再补发一次登录配置（CLIENT_CONFIG 0x37A0），
        // 兜底握手阶段下发可能丢失的时序；handler 幂等，重复覆盖同值无害。
        c.sendPacket(PacketCreator.getClientConfig());
        Server.getInstance().registerLoginState(c);
    }
}
