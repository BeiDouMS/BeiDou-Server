package org.gms.service;

import org.gms.client.Character;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * 角色存档中的单次交付。持角色监视器，数据库阶段不得修改在线数据、发包或独立提交。
 * 事务先锁定并核实来源，投影至临时背包，再写业务回执。提交后在钱包锁内尝试同步内存。
 */
public interface InventorySettlement {
    long nextBalance();
    boolean matches(Character owner);
    default void beforeSave(Connection connection) throws SQLException { }
    boolean project(List<Pair<Item, InventoryType>> saved);
    void write(Connection connection, Character owner) throws SQLException;
    boolean complete(Character owner);
}
