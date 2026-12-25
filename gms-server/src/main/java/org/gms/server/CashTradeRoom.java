package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.packet.InPacket;
import org.gms.server.maps.FieldLimit;
import org.gms.util.PacketCreator;

import java.security.SecureRandom;

/** 两方共享一张独立现金房凭证。邀请 ID 只标识这次邀请，不能代替任一侧的验证。 */
public final class CashTradeRoom {
    public static final byte TYPE = 6;
    private static final SecureRandom RANDOM = new SecureRandom();
    final int inviteId = RANDOM.nextInt(Integer.MAX_VALUE) + 1;
    private final CashTradeAuth.Approval host;

    private CashTradeRoom(CashTradeAuth.Approval host) {
        this.host = host;
    }

    private static boolean ready(Character player) {
        return player != null && player.getClient() != null && player.getClient().getPlayer() == player
                && player.getAccountId() > 0 && player.getAccountId() == player.getClient().getAccID()
                && player.isAlive() && player.isLoggedInWorld() && !player.isChangingMaps()
                && player.getMap() != null && !FieldLimit.CANNOTTRADE.check(player.getMap().getFieldLimit())
                && player.getPlayerShop() == null && player.getHiredMerchant() == null && player.getMiniGame() == null;
    }

    private static boolean nearby(Character left, Character right) {
        return ready(left) && ready(right) && left.getAccountId() != right.getAccountId()
                && left.getMap() == right.getMap() && left.getPosition().distanceSq(right.getPosition()) <= 400000;
    }

    boolean connected(Character owner, Character guest) {
        return nearby(owner, guest) && owner.getId() == host.character() && guest.getId() == host.target()
                && owner.getAccountId() == host.account() && owner.getClient().getSessionId() == host.session()
                && guest.getClient().getSessionId() == host.peerSession();
    }

    boolean canInvite(Character owner, Character guest) {
        return connected(owner, guest) && host.valid(owner.getClient(), guest, 0, guest.getId());
    }

    public static void verify(Client client, int action, int id, int date) {
        CashTradeAuth.take(client);
        Character owner = client.getPlayer();
        Trade pending = owner.getTrade();
        Character peer = null;
        if (action == 0 && pending == null && ready(owner)) {
            peer = owner.getMap().getCharacterById(id);
            if (peer != null && peer.getTrade() != null) peer = null;
        } else if (action == 4 && pending != null && pending.cashInvitation(id)) {
            peer = pending.getPartner().getChr();
        }
        int status = nearby(owner, peer) ? CashTradeAuth.verify(client, peer, action, id, date) : 0;
        // 查库期间邀请可能被取消或超时。失败只收回原邀请，不影响同一对角色重发的新邀请。
        if (status == 1 && (owner.getTrade() != pending || !nearby(owner, peer)
                || (pending == null ? peer.getTrade() != null : !pending.cashInvitation(id)))) {
            CashTradeAuth.take(client);
            status = 0;
        }
        client.sendPacket(PacketCreator.cashTradeValidation(action, status, id));
        if (status != 1 && action == 4 && pending != null) pending.rejectCash(id);
    }

    public static void create(Client client, InPacket p) {
        Character owner = client.getPlayer();
        var approval = CashTradeAuth.take(client);
        synchronized (owner) {
            if (owner.getTrade() != null) {
                client.sendPacket(PacketCreator.getMiniRoomError(2));
                return;
            }
            if (approval == null || p.available() != 1 || p.readByte() != 0 || !ready(owner)
                    || !approval.valid(client, owner.getMap().getCharacterById(approval.target()), 0, approval.target())) {
                client.sendPacket(PacketCreator.getTradeResult((byte) 0, (byte) 8));
                return;
            }
            Trade trade = new Trade((byte) 0, owner, new CashTradeRoom(approval));
            owner.setTrade(trade);
            // 只收到 CREATE 没有 INVITE 时也释放占位。配对后使用 InviteCoordinator 原有超时。
            TimerManager.getInstance().schedule(() -> Trade.rejectEmptyInvite(trade, Trade.TradeResult.NO_RESPONSE),
                    CashTradeAuth.TTL_MS);
        }
    }
}
