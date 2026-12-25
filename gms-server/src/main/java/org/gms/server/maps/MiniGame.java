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
package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.packet.Packet;
import org.gms.net.server.Server;
import org.gms.util.PacketCreator;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static java.util.concurrent.TimeUnit.MINUTES;

/**
 * @author Matze
 * @author Ronan (HeavenMS)
 */
public class MiniGame extends AbstractMapObject {
    private final Character owner;
    private final MapleMap roomMap;
    private volatile Character visitor;
    private volatile boolean closed;
    private boolean ready;
    private int turn;
    private Character tieRequester;
    private static final int SIZE = 15;
    private final int[] piece = new int[SIZE * SIZE];
    private int moves;
    private final int[] history = new int[SIZE * SIZE];
    private Character undoRequester;
    private int undoCount;
    private final List<Integer> cards = new ArrayList<>();
    private final boolean[] matched = new boolean[30];
    private final String password;
    private MiniGameType GameType = MiniGameType.UNDEFINED;
    private int piecetype;
    private volatile int inprogress;
    private final String description;
    private int loser = 1;
    private int firstslot = -1;
    private int visitorpoints = 0, visitorscore = 0, visitorforfeits = 0, lastvisitor = -1;
    private int ownerpoints = 0, ownerscore = 0, ownerforfeits = 0;
    private boolean visitorquit, ownerquit;
    private long nextavailabletie = 0;
    private int matchestowin = 0;

    public enum MiniGameType {
        UNDEFINED(0), OMOK(1), MATCH_CARD(2);
        private int value = 0;

        MiniGameType(int value) {
            this.value = value;
        }

        public int getValue() {
            return value;
        }
    }

    public enum MiniGameResult {
        WIN, LOSS, TIE
    }

    public MiniGame(Character owner, String description, String password) {
        this.owner = owner;
        this.roomMap = owner.getMap();
        this.description = description;
        this.password = password;
    }

    public String getPassword() {
        return this.password;
    }

    public boolean checkPassword(String sentPw) {
        return this.password.length() == 0 || sentPw.toLowerCase().contentEquals(this.password.toLowerCase());
    }

    public boolean hasFreeSlot() {
        return !closed && visitor == null;
    }

    public boolean isOwner(Character chr) {
        return owner == chr;
    }

    private boolean present(Character player) {
        // 断线、切图期间旧地图引用尚未清空。以登录/离场标记和切图完成回执共同判定。
        return roomMap != null && player.isLoggedInWorld() && !player.isChangingMaps() && player.getMap() == roomMap;
    }

    /** 争抢最后一个座位时，入座和两侧的入场通知必须是同一次操作。 */
    public synchronized boolean join(Character challenger) {
        if (!hasFreeSlot() || challenger == owner || challenger.getMiniGame() != null
                || challenger.getPlayerShop() != null || challenger.getHiredMerchant() != null
                || challenger.getTrade() != null || owner.getMiniGame() != this
                || !present(challenger) || !present(owner)) {
            return false;
        }
        visitor = challenger;
        challenger.setMiniGame(this);
        // 入座前后均检查，避免断开清理在写入引用之前已执行完毕。
        if (!present(challenger) || !present(owner)) {
            if (challenger.getMiniGame() == this) challenger.setMiniGame(null);
            visitor = null;
            return false;
        }
        ready = false;
        if (lastvisitor != challenger.getId()) {
            ownerscore = visitorscore = ownerforfeits = visitorforfeits = 0;
            lastvisitor = challenger.getId();
            loser = 1;
        }
        if (isOmok()) {
            owner.sendPacket(PacketCreator.getMiniGameNewVisitor(this, challenger, 1));
            sendOmok(challenger.getClient(), piecetype);
        } else {
            owner.sendPacket(PacketCreator.getMatchCardNewVisitor(this, challenger, 1));
            sendMatchCard(challenger.getClient(), piecetype);
        }
        updateMiniGameBox();
        return true;
    }

    public synchronized void closeRoom(boolean forceClose) {
        if (closed) return;
        // 主动退出和断线都按认输计算，避免结算时再次触发赛后退出。
        ownerquit = visitorquit = false;
        if (isMatchInProgress()) minigameMatchVisitorWins(true);
        closed = true;
        if (roomMap.getMapObject(getObjectId()) == this) roomMap.removeMapObject(this);
        roomMap.broadcastMessage(PacketCreator.removeMinigameBox(owner));
        if (forceClose) broadcastToOwner(PacketCreator.getMiniGameClose(false, 4));
        if (visitor != null && visitor.getMiniGame() == this) {
            broadcastToVisitor(PacketCreator.getMiniGameClose(true, 3));
            visitor.setMiniGame(null);
        }
        visitor = null;
        if (owner.getMiniGame() == this) owner.setMiniGame(null);
    }

    public synchronized void removeVisitor(boolean forceClose, Character challenger) {
        if (closed || visitor != challenger || challenger == null) return;
        visitorquit = false;
        if (isMatchInProgress()) minigameMatchOwnerWins(true);
        if (closed) return; // 房主已预约赛后关房
        if (challenger.getMiniGame() == this) {
            if (forceClose) challenger.sendPacket(PacketCreator.getMiniGameClose(true, 4));
            challenger.setMiniGame(null);
        }
        visitor = null;
        ready = false;
        owner.sendPacket(PacketCreator.getMiniGameRemoveVisitor());
        updateMiniGameBox();
    }

    public synchronized void expel(Character actor) {
        if (actor != owner || visitor == null || isMatchInProgress() || closed) return;
        Character guest = visitor;
        removeVisitor(false, guest);
        guest.sendPacket(PacketCreator.getMiniGameClose(true, 5));
    }

    public boolean isVisitor(Character challenger) {
        return visitor == challenger;
    }

    public void broadcastToOwner(Packet packet) {
        Client c = owner.getClient();
        if (c != null) {
            c.sendPacket(packet);
        }
    }

    public void broadcastToVisitor(Packet packet) {
        if (visitor != null) {
            visitor.sendPacket(packet);
        }
    }

    private boolean seated(Character actor) {
        return !closed && visitor != null && (actor == owner || actor == visitor)
                && owner.getMiniGame() == this && visitor.getMiniGame() == this
                && owner.getMap() == roomMap && visitor.getMap() == roomMap;
    }

    private boolean canPlay(Character actor) {
        return seated(actor) && isMatchInProgress() && (actor == owner ? 0 : 1) == turn;
    }

    private void updateMiniGameBox() {
        if (closed || owner.getMiniGame() != this) return;
        int count = visitor == null ? 1 : 2;
        int playing = isMatchInProgress() ? 1 : 0;
        roomMap.broadcastMessage(isOmok() ? PacketCreator.addOmokBox(owner, count, playing)
                : PacketCreator.addMatchCardBox(owner, count, playing));
    }

    public synchronized void ready(Character actor, boolean value) {
        if (!seated(actor) || actor != visitor || isMatchInProgress() || ready == value) return;
        ready = value;
        broadcast(ready ? PacketCreator.getMiniGameReady(this) : PacketCreator.getMiniGameUnReady(this));
    }

    public synchronized void start(Character actor) {
        if (actor != owner || !seated(actor) || !ready || isMatchInProgress()) return;
        ready = ownerquit = visitorquit = false;
        tieRequester = null;
        firstslot = -1;
        ownerpoints = visitorpoints = moves = 0;
        Arrays.fill(piece, 0);
        Arrays.fill(matched, false);
        turn = loser;
        inprogress = 1;
        if (isOmok()) {
            broadcast(PacketCreator.getMiniGameStart(this, turn));
        } else {
            Collections.shuffle(cards);
            broadcast(PacketCreator.getMatchCardStart(this, turn));
        }
        updateMiniGameBox();
    }

    public synchronized void giveUp(Character actor) {
        if (!seated(actor) || !isMatchInProgress()) return;
        if (actor == owner) minigameMatchVisitorWins(true);
        else minigameMatchOwnerWins(true);
    }

    public synchronized void skipTurn(Character actor) {
        if (!isOmok() || !canPlay(actor)) return;
        rejectUndo();
        turn ^= 1;
        broadcast(turn == 1 ? PacketCreator.getMiniGameSkipOwner(this) : PacketCreator.getMiniGameSkipVisitor(this));
    }

    // 北斗 0x6E41F9：允许退回本人上一手，至多连同对方刚走的一手一起撤销。
    // 跳过不占落子记录，不能按 moves 的奇偶推算申请者。
    public synchronized void requestUndo(Character actor) {
        if (!isOmok() || !seated(actor) || !isMatchInProgress() || undoRequester != null || tieRequester != null) return;
        int color = (actor == owner ? 0 : 1) == loser ? 1 : 2;
        for (int count = 1; count <= 2 && count <= moves; count++) {
            if (piece[history[moves - count]] != color) continue;
            undoRequester = actor;
            undoCount = count;
            if (actor == owner) broadcastToVisitor(PacketCreator.getMiniGameRequestUndo());
            else broadcastToOwner(PacketCreator.getMiniGameRequestUndo());
            return;
        }
        actor.sendPacket(PacketCreator.getMiniGameUndo(0, turn));
    }

    public synchronized void answerUndo(Character actor, int answer) {
        if (!seated(actor) || !isMatchInProgress() || undoRequester == null || undoRequester == actor) return;
        if (answer == 0) {
            rejectUndo();
        } else if (answer == 1) {
            for (int i = 0; i < undoCount; i++) piece[history[--moves]] = 0;
            turn = undoRequester == owner ? 0 : 1;
            undoRequester = null;
            broadcast(PacketCreator.getMiniGameUndo(undoCount, turn));
        }
    }

    private void rejectUndo() {
        if (undoRequester == null) return;
        undoRequester.sendPacket(PacketCreator.getMiniGameUndo(0, turn));
        undoRequester = null;
    }

    public synchronized void requestTie(Character actor) {
        if (!seated(actor) || !isMatchInProgress() || tieRequester != null || undoRequester != null || isTieDenied(actor)) return;
        tieRequester = actor;
        if (actor == owner) broadcastToVisitor(PacketCreator.getMiniGameRequestTie(this));
        else broadcastToOwner(PacketCreator.getMiniGameRequestTie(this));
    }

    public synchronized void answerTie(Character actor, int answer) {
        if (!seated(actor) || !isMatchInProgress() || tieRequester == null || tieRequester == actor) return;
        if (answer == 1) {
            minigameMatchDraw();
        } else if (answer == 0) {
            denyTie(actor);
            tieRequester.sendPacket(PacketCreator.getMiniGameDenyTie(this));
            tieRequester = null;
        }
    }

    private synchronized boolean minigameMatchFinish() {
        if (isMatchInProgress()) {
            inprogress = 0;
            undoRequester = null;
            tieRequester = null;
            ready = false;
            firstslot = -1;
            return true;
        } else {
            return false;
        }
    }

    private void minigameMatchFinished() {
        updateMiniGameBox();

        if (ownerquit) {
            owner.closeMiniGame(true);
        } else if (visitorquit) {
            visitor.closeMiniGame(true);
        }
    }

    public synchronized void setQuitAfterGame(Character player, boolean quit) {
        if (!seated(player) || !isMatchInProgress()) return;
        if (isOwner(player)) {
            ownerquit = quit;
        } else {
            visitorquit = quit;
        }
    }

    public boolean isMatchInProgress() {
        return inprogress != 0;
    }

    private void denyTie(Character chr) {
        if (this.isOwner(chr)) {
            inprogress |= (1 << 1);
        } else {
            inprogress |= (1 << 2);
        }
    }

    private boolean isTieDenied(Character chr) {
        if (this.isOwner(chr)) {
            return ((inprogress >> 2) % 2) == 1;
        } else {
            return ((inprogress >> 1) % 2) == 1;
        }
    }

    private void minigameMatchOwnerWins(boolean forfeit) {
        if (!minigameMatchFinish()) {
            return;
        }

        loser = 1;
        owner.setMiniGamePoints(visitor, 1, this.isOmok());

        if (visitorforfeits < 4 || !forfeit) {
            ownerscore += 50;
        }
        visitorscore += (15 * (forfeit ? -1 : 1));
        if (forfeit) {
            visitorforfeits++;
        }

        this.broadcast(PacketCreator.getMiniGameOwnerWin(this, forfeit));

        minigameMatchFinished();
    }

    private void minigameMatchVisitorWins(boolean forfeit) {
        if (!minigameMatchFinish()) {
            return;
        }

        loser = 0;
        owner.setMiniGamePoints(visitor, 2, this.isOmok());

        if (ownerforfeits < 4 || !forfeit) {
            visitorscore += 50;
        }
        ownerscore += (15 * (forfeit ? -1 : 1));
        if (forfeit) {
            ownerforfeits++;
        }

        this.broadcast(PacketCreator.getMiniGameVisitorWin(this, forfeit));

        minigameMatchFinished();
    }

    private void minigameMatchDraw() {
        if (!minigameMatchFinish()) {
            return;
        }

        owner.setMiniGamePoints(visitor, 3, this.isOmok());

        long timeNow = Server.getInstance().getCurrentTime();
        if (nextavailabletie <= timeNow) {
            visitorscore += 10;
            ownerscore += 10;

            nextavailabletie = timeNow + MINUTES.toMillis(5);
        }

        this.broadcast(PacketCreator.getMiniGameTie(this));

        minigameMatchFinished();
    }

    public synchronized void selectCard(Character actor, int phase, int slot) {
        if (isOmok() || !canPlay(actor) || slot < 0 || slot >= cards.size() || matched[slot]) return;
        if (phase == 1 && firstslot == -1) {
            firstslot = slot;
            // 首张由选牌者本地翻开。第二张由双方共同收到的结果确认。
            Packet reveal = PacketCreator.getMatchCardSelect(this, 1, slot, -1, turn);
            if (actor == owner) broadcastToVisitor(reveal);
            else broadcastToOwner(reveal);
            return;
        }
        if (phase != 0 || firstslot == -1 || slot == firstslot) return;
        int first = firstslot;
        firstslot = -1;
        boolean hit = getCardId(first) == getCardId(slot);
        broadcast(PacketCreator.getMatchCardSelect(this, 0, slot, first, turn + (hit ? 2 : 0)));
        if (!hit) {
            turn ^= 1;
            return;
        }
        matched[first] = matched[slot] = true;
        if (actor == owner) ownerpoints++;
        else visitorpoints++;
        if (ownerpoints + visitorpoints == matchestowin) {
            if (ownerpoints == visitorpoints) minigameMatchDraw();
            else if (ownerpoints > visitorpoints) minigameMatchOwnerWins(false);
            else minigameMatchVisitorWins(false);
        }
    }

    public void setMatchesToWin(int type) {
        matchestowin = type;
    }

    public void setPieceType(int type) {
        piecetype = type;
    }

    public int getPieceType() {
        return piecetype;
    }

    public void setGameType(MiniGameType game) {
        GameType = game;
        cards.clear();
        if (game == MiniGameType.MATCH_CARD) {
            for (int i = 0; i < matchestowin; i++) {
                cards.add(i);
                cards.add(i);
            }
        }
    }

    public MiniGameType getGameType() {
        return GameType;
    }

    public boolean isOmok() {
        return GameType.equals(MiniGameType.OMOK);
    }

    public int getCardId(int slot) {
        return cards.get(slot);
    }

    public int getMatchesToWin() {
        return matchestowin;
    }

    public int getLoser() {
        return loser;
    }

    public void broadcast(Packet packet) {
        broadcastToOwner(packet);
        broadcastToVisitor(packet);
    }

    public synchronized void chat(Client c, String chat) {
        if (closed || (c.getPlayer() != owner && c.getPlayer() != visitor)) return;
        broadcast(PacketCreator.getPlayerShopChat(c.getPlayer(), chat, isOwner(c.getPlayer())));
    }

    public void sendOmok(Client c, int type) {
        c.sendPacket(PacketCreator.getMiniGame(c, this, isOwner(c.getPlayer()), type));
    }

    public void sendMatchCard(Client c, int type) {
        c.sendPacket(PacketCreator.getMatchCard(c, this, isOwner(c.getPlayer()), type));
    }

    public Character getOwner() {
        return owner;
    }

    public Character getVisitor() {
        return visitor;
    }

    public synchronized void setPiece(int x, int y, int type, Character actor) {
        // 先手为黑子(1)，后手为白子(2)。只检查最后一手穿过的四条直线。
        if (!isOmok() || !canPlay(actor) || type != (turn == loser ? 1 : 2)
                || !onBoard(x, y) || piece[y * SIZE + x] != 0) return;
        rejectUndo();
        piece[y * SIZE + x] = type;
        history[moves++] = y * SIZE + x;
        broadcast(PacketCreator.getMiniGameMoveOmok(this, x, y, type));
        if (five(x, y, 1, 0, type) || five(x, y, 0, 1, type)
                || five(x, y, 1, 1, type) || five(x, y, 1, -1, type)) {
            if (actor == owner) minigameMatchOwnerWins(false);
            else minigameMatchVisitorWins(false);
        } else if (moves == piece.length) {
            minigameMatchDraw();
        } else {
            turn ^= 1;
        }
    }

    private static boolean onBoard(int x, int y) {
        return x >= 0 && y >= 0 && x < SIZE && y < SIZE;
    }

    private boolean five(int x, int y, int dx, int dy, int type) {
        return consecutive(x, y, dx, dy, type) + consecutive(x, y, -dx, -dy, type) >= 4;
    }

    private int consecutive(int x, int y, int dx, int dy, int type) {
        int count = 0;
        while (onBoard(x += dx, y += dy) && piece[y * SIZE + x] == type) count++;
        return count;
    }

    public String getDescription() {
        return description;
    }

    public int getOwnerScore() {
        return ownerscore;
    }

    public int getVisitorScore() {
        return visitorscore;
    }

    @Override
    public void sendDestroyData(Client client) {}

    @Override
    public void sendSpawnData(Client client) {}

    @Override
    public MapObjectType getType() {
        return MapObjectType.MINI_GAME;
    }
}
