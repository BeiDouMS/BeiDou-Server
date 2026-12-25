package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 与 ItemFactory.INVENTORY 对齐。仓库、商城、寄售及他人名下的实例不参与读写。 */
public interface InventoryAdminMapper {
    record CharacterRow(int characterId, String characterName, int world, int ownerId, int loggedIn) {}
    record Member(int ownerId, int characterId) {}

    long count(@Param("cid") Integer cid, @Param("name") String name);

    List<CharacterRow> search(@Param("cid") Integer cid, @Param("name") String name,
                              @Param("offset") int offset, @Param("size") int size);

    CharacterRow character(@Param("cid") int cid);

    List<Member> members(@Param("owners") List<Integer> owners);

    Integer lockAccount(@Param("owner") int owner);

    Integer lockCharacter(@Param("owner") int owner, @Param("cid") int cid);

    // 装备扩展列一并纳入版本检查，避免管理员在看不到潜能、星级等变更时删除新版本。
    // e.* 仅用于服务端计算版本，响应及 UPDATE 都显式限定基础属性。

    List<Map<String, Object>> items(@Param("owner") int owner, @Param("cid") int cid, @Param("tab") int tab);

    List<Map<String, Object>> lockItem(@Param("owner") int owner, @Param("cid") int cid, @Param("id") long id);

    int invalidateInventory(@Param("cid") int cid);

    int edit(@Param("cid") int cid, @Param("id") long id, @Param("tab") int tab,
             @Param("quantity") int quantity, @Param("expiration") long expiration);

    int equipment(@Param("id") long id, @Param("gear") long gear, @Param("v") Map<String, Integer> values);

    int removeEquipment(@Param("id") long id, @Param("gear") long gear);

    int remove(@Param("cid") int cid, @Param("id") long id, @Param("tab") int tab);
}
