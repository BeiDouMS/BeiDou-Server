package org.gms.net.server;

import org.gms.net.server.coordinator.session.Hwid;

import java.util.HashMap;
import java.util.Map;

/** 选角及换线的临时凭据。多个账号可来自同一地址，不能用地址作为一次性领取键。 */
public final class CharacterTransitions {
    public record Ticket(int accountId, String address, Hwid hwid, long expiresAt) {}

    // 与 Client.getLoginState 对 LOGIN_SERVER_TRANSITION 的超时判定一致。
    private static final long TIMEOUT_MS = 30_000;
    private final Map<Integer, Ticket> pending = new HashMap<>();

    synchronized void register(int characterId, int accountId, String address, Hwid hwid, long now) {
        if (characterId <= 0 || accountId <= 0 || address == null || hwid == null) return;
        // 同一账号只允许一份有效过渡，改选角色时立即撤销旧请求。
        pending.values().removeIf(ticket -> ticket.expiresAt() < now || ticket.accountId() == accountId);
        pending.put(characterId, new Ticket(accountId, address, hwid, now + TIMEOUT_MS));
    }

    /** 校验与领取必须原子完成。首次入场始终核对来源，已有角色换线沿用 IP 校验配置。 */
    synchronized Ticket take(int characterId, String address, boolean checkAddress, long now) {
        var expected = pending.get(characterId);
        if (expected == null) return null;
        if (expected.expiresAt() < now) {
            pending.remove(characterId);
            return null;
        }
        if (checkAddress && !expected.address().equals(address)) return null;
        return pending.remove(characterId);
    }

    synchronized boolean contains(int accountId, String address, long now) {
        return pending.values().stream().anyMatch(t -> t.accountId() == accountId
                && t.address().equals(address) && t.expiresAt() >= now);
    }
}
