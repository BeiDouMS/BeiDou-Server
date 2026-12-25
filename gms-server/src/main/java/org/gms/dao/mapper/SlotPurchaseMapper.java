package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 只在调用方已开启的事务中使用。按账号、角色、仓库或原券顺序校验并写入。 */
public interface SlotPurchaseMapper {
    record Owner(int accountId, int characterId, int world, int characterSlots) {}
    record Charge(int currency, int balance, int cost, long walletVersion) {
        public Charge(int currency, int balance, int cost) {
            this(currency, balance, cost, 0L);
        }
    }
    record Increase(int type, int before, int amount, int limit) {}
    record Card(int position, int itemId, int count, long expiration) {}

    Integer lockAccount(@Param("owner") Owner owner);

    Integer lockCharacter(@Param("owner") Owner owner);

    List<Integer> createdCharacters(@Param("owner") Owner owner, @Param("collective") boolean collective);

    int charge(@Param("owner") Owner owner, @Param("charge") Charge charge);

    int increaseCharacterSlots(@Param("owner") Owner owner, @Param("limit") int limit);

    int increaseInventory(@Param("owner") Owner owner, @Param("change") Increase change);

    int increaseStorage(@Param("owner") Owner owner, @Param("change") Increase change);

    int deleteCard(@Param("owner") Owner owner, @Param("card") Card card);

    int decrementCard(@Param("owner") Owner owner, @Param("card") Card card);
}
