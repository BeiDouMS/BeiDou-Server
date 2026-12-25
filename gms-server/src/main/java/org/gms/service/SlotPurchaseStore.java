package org.gms.service;

import org.gms.constants.game.GameConstants;
import org.gms.constants.id.ItemId;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.SlotPurchaseMapper;
import org.gms.dao.mapper.SlotPurchaseMapper.Card;
import org.gms.dao.mapper.SlotPurchaseMapper.Charge;
import org.gms.dao.mapper.SlotPurchaseMapper.Increase;
import org.gms.dao.mapper.SlotPurchaseMapper.Owner;
import org.gms.server.CashShop;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;

/** 每一笔都携带原值。任何一步影响行数不为一，外层必须回滚，不能补发或补扣。 */
final class SlotPurchaseStore {
    static final int CHARACTER = 0;
    static final int STORAGE = 5;
    static final int EXTRA_SLOT = 5430000;
    static final int LIFE_A = 5431000;

    enum Outcome { APPLIED, REJECTED, UNKNOWN }

    @FunctionalInterface
    interface Connect {
        Connection open() throws SQLException;
    }

    @FunctionalInterface
    interface Write {
        void apply(Connection con) throws SQLException;
    }

    private SlotPurchaseStore() {}

    static Outcome transact(Connect source, Write write) {
        Outcome outcome = Outcome.REJECTED;
        try (var con = source.open()) {
            if (!con.getAutoCommit()) return outcome;
            con.setAutoCommit(false);
            try {
                write.apply(con);
                // commit 丢失响应时不能把回滚返回当作「一定未扣款」。
                outcome = Outcome.UNKNOWN;
                con.commit();
                outcome = Outcome.APPLIED;
            } catch (SQLException | RuntimeException failed) {
                con.rollback();
            }
            con.setAutoCommit(true);
        } catch (SQLException | RuntimeException ignored) {
            // 提交完成后的连接归还异常不改变已确认的提交结果。
        }
        return outcome;
    }

    static void pay(Connection con, Owner owner, Charge charge, List<Increase> changes) throws SQLException {
        if (charge.cost() <= 0 || charge.balance() < charge.cost() || changes.isEmpty()
                || (charge.currency() != CashShop.NX_CREDIT && charge.currency() != CashShop.MAPLE_POINT
                && charge.currency() != CashShop.NX_PREPAID)) throw new SQLException();
        var types = new HashSet<Integer>();
        for (Increase change : changes) {
            if (!types.add(change.type()) || change.before() < 0 || change.amount() <= 0
                    || (long) change.before() + change.amount() > change.limit()) throw new SQLException();
            if (change.type() == CHARACTER) {
                if (changes.size() != 1 || change.before() != owner.characterSlots()
                        || change.amount() != 1) throw new SQLException();
            } else if (change.type() == STORAGE) {
                if (changes.size() != 1 || (change.amount() != 4 && change.amount() != 8)) throw new SQLException();
            } else if (change.type() < 1 || change.type() > 4 || change.amount() % 4 != 0
                    || change.limit() > Short.MAX_VALUE) throw new SQLException();
        }
        verifyOwner(con, owner);
        boolean success = BorrowedMapper.call(con, SlotPurchaseMapper.class, mapper -> {
            if (mapper.charge(owner, charge) != 1) return false;
            for (Increase change : changes) {
                int rows = switch (change.type()) {
                    case CHARACTER -> mapper.increaseCharacterSlots(owner, GameConstants.MAX_CHARACTER_SLOTS);
                    case STORAGE -> mapper.increaseStorage(owner, change);
                    default -> mapper.increaseInventory(owner, change);
                };
                if (rows != 1) return false;
            }
            return true;
        });
        if (!success) throw new SQLException();
    }

    /** 角色卡借用建角连接，newId=0 仅适用于独立角色栏券。 */
    static void useCard(Connection con, Owner owner, Card card, int newId, boolean collective) throws SQLException {
        boolean ordinary = card.itemId() == EXTRA_SLOT;
        boolean increase = card.itemId() != LIFE_A;
        if ((!ordinary && increase && card.itemId() != ItemId.MAPLE_LIFE_B)
                || (ordinary ? newId != 0 : newId <= 0 || newId == owner.characterId())
                || card.position() <= 0 || card.count() < 1
                || (card.expiration() > 0 && card.expiration() <= System.currentTimeMillis())) throw new SQLException();
        verifyOwner(con, owner);
        boolean success = BorrowedMapper.call(con, SlotPurchaseMapper.class, mapper -> {
            if (increase && mapper.increaseCharacterSlots(owner, GameConstants.MAX_CHARACTER_SLOTS) != 1) return false;
            if (!ordinary) {
                List<Integer> characters = mapper.createdCharacters(owner, collective);
                if (!characters.contains(newId) || characters.size() > owner.characterSlots() + (increase ? 1 : 0)) {
                    return false;
                }
            }
            return (card.count() == 1 ? mapper.deleteCard(owner, card) : mapper.decrementCard(owner, card)) == 1;
        });
        if (!success) throw new SQLException();
    }

    private static void verifyOwner(Connection con, Owner owner) throws SQLException {
        if (con.getAutoCommit() || owner.accountId() <= 0 || owner.characterId() <= 0
                || owner.world() < 0 || owner.characterSlots() < 0 || owner.characterSlots() > GameConstants.MAX_CHARACTER_SLOTS) {
            throw new SQLException();
        }
        boolean present = BorrowedMapper.call(con, SlotPurchaseMapper.class, mapper ->
                mapper.lockAccount(owner) != null && mapper.lockCharacter(owner) != null);
        if (!present) throw new SQLException();
    }
}
