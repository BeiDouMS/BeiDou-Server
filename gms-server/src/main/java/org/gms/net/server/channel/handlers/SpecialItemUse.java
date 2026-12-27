package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.OutPacket;

import java.util.WeakHashMap;

/** 0x371D 工具请求，两个目标 ID 和连接内递增序号必须完整，旧版占位请求不消费。 */
final class SpecialItemUse {
    private SpecialItemUse() {}

    private static final WeakHashMap<Client, Integer> requests = new WeakHashMap<>();

    static boolean accepts(byte action) {
        return action == 14 || action >= 16 && action <= 19;
    }

    static synchronized boolean reserve(Client c, int serial) {
        if (serial <= requests.getOrDefault(c, 0)) return false;
        requests.put(c, serial);
        return true;
    }

    static boolean valid(byte action, int id, short first, short second, int a, int b) {
        if (first <= 0 || a <= 0) return false;
        if (action == 14) return id == EnhanceConfig7.PURIFY_STONE_ID && a == EnhanceConfig7.PURIFY_BOX_ID && second == 0 && b == 0;
        if (action == 18) return id == 5821000 && (a == 5820000 || a == 5820001) && second == 0 && b == 0;
        if (second <= 0 || b <= 0) return false;
        return switch (action) {
            case 16 -> id == 2048400 || id == 2048401 || id == 2048406;
            case 17 -> id == 2048403;
            case 19 -> id == 5062400 || id == 5062402 || id == 5062403;
            default -> false;
        };
    }

    static void handle(Client c, Character chr, InPacket in, byte action, short source, int id,
                       short first, short second, byte mode) {
        if (mode != 0 || source <= 0 || in.available() != 12) {
            reject(c, action, second);
            return;
        }
        int a = in.readInt(), b = in.readInt(), serial = in.readInt();
        if (!valid(action, id, first, second, a, b) || !reserve(c, serial)) {
            reject(c, action, second);
            return;
        }
        String error;
        synchronized (chr) {
            if (c.getPlayer() != chr || !chr.isAlive()) {
                reject(c, action, second);
                return;
            }
            error = switch (action) {
                case 14 -> ToolRewards.purify(chr, source, first);
                case 16, 17 -> FusionUse.apply(chr, source, id, first, second, a, b);
                case 18 -> chr.getPotionJar().expand(chr, source, id, first, a);
                case 19 -> AnvilUse.apply(chr, source, id, first, second, a, b);
                default -> "不支持的道具。";
            };
        }
        if (error == null) EnhanceHandler.persistInventory(chr, action);
        reply(c, action, second, error);
    }

    static void reject(Client c, byte action, short second) {
        reply(c, action, second, "请求已失效，请重新选择道具。");
    }

    private static void reply(Client c, byte action, short second, String error) {
        OutPacket p = OutPacket.create(SendOpcode.ENHANCE_RESULT);
        p.writeByte(action);
        p.writeByte(error == null ? 1 : 0);
        p.writeShort(second);
        p.writeString(error == null ? "" : error);
        c.sendPacket(p);
    }
}
