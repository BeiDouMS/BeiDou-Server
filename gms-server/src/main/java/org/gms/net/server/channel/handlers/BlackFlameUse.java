package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.server.channel.handlers.FlameRollHandler.Candidate;

import java.lang.ref.WeakReference;
import java.util.BitSet;
import java.util.Collections;
import java.util.Map;
import java.util.StringJoiner;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

/** 黑焰比较独立走 24。调用者持有 Client 锁，装备和材料的锁由本类与 withMaterial 依次取得。 */
final class BlackFlameUse {
    static final byte ACTION = 24;
    static final byte PAY = 1, APPLY = 2, KEEP = 3;
    private static final Map<Client, Session> SESSIONS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final String[] LABELS = {"力", "敏", "智", "运", "HP", "MP", "物攻", "魔攻", "物防", "魔防",
            "命中", "回避", "手技", "移速", "跳跃", "首领", "无视", "伤害", "全属"};

    private BlackFlameUse() {}

    record Key(short cashSlot, int cashId, short equipSlot, short ticket) {
        boolean valid() {
            return cashSlot > 0 && equipSlot > 0 && ticket > 0 && FlameRollHandler.isChoiceFlame(cashId);
        }
    }

    private record Preview(Key key, WeakReference<Equip> target, int flag, long expiry,
                           Candidate before, Candidate after) {}

    record Result(boolean ok, Candidate before, Candidate after) {}
    private static final Result FAILED = new Result(false, null, null);
    private static final Result DONE = new Result(true, null, null);

    // 窗口关闭未发送选择、掉线或切换会话时，候选不写入装备。新付费成功后只保留最新一次。
    static final class Session {
        // 客户端在一次连接中使用正数 short 流水，按票据防重，不因材料换槽而再次收费。
        private final BitSet paid = new BitSet();
        private Preview pending;
        private final IntPredicate restricted;

        Session(IntPredicate restricted) {
            this.restricted = restricted;
        }

        Result request(Key key, byte mode, Inventory equips, Inventory items, Equip target,
                       Supplier<Candidate> roll, Consumer<InventoryTransfer> notify) {
            if (!key.valid() || equips.getType() != InventoryType.EQUIP) return FAILED;
            if (mode == APPLY || mode == KEEP) {
                equips.lockInventory();
                try {
                    Preview saved = pending;
                    if (saved == null || !saved.key().equals(key)) return FAILED;
                    pending = null;
                    if (mode == KEEP) return DONE;
                    // 材料可能已耗尽。只核验该次付款、原槽中的同一件装备及其原火焰。
                    if (target == null || target != saved.target().get() || equips.getItem(key.equipSlot()) != target
                            || target.getPosition() != key.equipSlot() || target.getQuantity() != 1
                            || target.getFlag() != saved.flag() || target.getExpiration() != saved.expiry()
                            || expired(target) || !saved.before().equals(FlameRollHandler.current(target))) return FAILED;
                    FlameRollHandler.applyCandidate(target, saved.after(), restricted.test(target.getItemId()));
                    return DONE;
                } finally {
                    equips.unlockInventory();
                }
            }
            if (mode != PAY || items == null || target == null || paid.get(key.ticket())) return FAILED;

            Preview[] next = new Preview[1];
            byte status = EnhanceHandler.withMaterial(equips, key.equipSlot(), target, items, key.cashSlot(),
                    key.cashId(), ignored -> {
                        if (paid.get(key.ticket()) || expired(target)) return (byte) 0;
                        Candidate after = roll.get();
                        if (after == null) return (byte) 0;
                        next[0] = new Preview(key, new WeakReference<>(target), target.getFlag(), target.getExpiration(),
                                FlameRollHandler.current(target), after);
                        return (byte) 1;
                    }, () -> {
                        paid.set(key.ticket());
                        pending = next[0];
                    }, notify);
            return status == 1 ? new Result(true, next[0].before(), next[0].after()) : FAILED;
        }

        private static boolean expired(Equip equip) {
            return equip.getExpiration() != -1 && equip.getExpiration() <= System.currentTimeMillis();
        }
    }

    static void handle(Client c, Character chr, short cashSlot, int cashId, short equipSlot, short ticket, byte mode) {
        Key key = new Key(cashSlot, cashId, equipSlot, ticket);
        if (!key.valid() || mode < PAY || mode > KEEP) {
            reject(c, equipSlot, ticket, mode);
            return;
        }
        Inventory equips = chr.getInventory(InventoryType.EQUIP);
        Equip target = equips.getItem(equipSlot) instanceof Equip e ? e : null;
        Inventory items = mode == PAY ? chr.getInventory(ItemConstants.getInventoryType(cashId)) : null;
        Session session = SESSIONS.computeIfAbsent(c, ignored -> new Session(FlameRollHandler::templateRestricted));
        Result result = session.request(key, mode, equips, items, target,
                () -> FlameRollHandler.rollCandidate(target, cashId), cost -> cost.notifyPlayer(chr));
        if (result.ok() && mode != KEEP) {
            EnhanceHandler.persistInventory(chr, ACTION);
            if (mode == APPLY) {
                chr.onEquipMutated(target);
                chr.forceUpdateItem(target);
            }
        }
        c.sendPacket(packet(equipSlot, ticket, mode, result));
    }

    static void reject(Client c, short equipSlot, short ticket, byte mode) {
        c.sendPacket(packet(equipSlot, ticket, mode, FAILED));
    }

    static OutPacket packet(short equipSlot, short ticket, byte mode, Result result) {
        OutPacket out = OutPacket.create(SendOpcode.ENHANCE_RESULT);
        out.writeByte(ACTION);
        out.writeByte(result.ok() ? 1 : 0);
        out.writeShort(equipSlot);
        out.writeShort(ticket);
        out.writeByte(mode);
        if (result.ok() && mode == PAY) {
            out.writeString(summary(result.before()));
            out.writeString(summary(result.after()));
        }
        return out;
    }

    static String summary(Candidate candidate) {
        var text = new StringJoiner(" ").setEmptyValue("无");
        for (int i = 0; i < LABELS.length; i++) {
            int value = candidate.values().get(i);
            if (value != 0) text.add(LABELS[i] + (value > 0 ? "+" : "") + value + (i >= 15 ? "%" : ""));
        }
        return text.toString();
    }
}
