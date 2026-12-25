package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/** 与 ItemFactory.INVENTORY 对齐。仓库、商城、寄售及他人名下的实例不参与读写。 */
public interface InventoryAdminMapper {
    record CharacterRow(int characterId, String characterName, int world, int ownerId, int loggedIn) {}
    record Member(int ownerId, int characterId) {}

    String CHARACTERS = """
            FROM characters c JOIN accounts a ON a.id=c.accountid
            <where>
              <if test="cid != null"> AND c.id=#{cid} </if>
              <if test="name != ''"> AND LOCATE(#{name},c.name) > 0 </if>
            </where>
            """;
    String COLUMNS = """
            SELECT c.id AS characterId,c.name AS characterName,c.world,c.accountid AS ownerId,
                   COALESCE(a.loggedin,1) AS loggedIn
            """;

    @Select("<script>SELECT COUNT(*) " + CHARACTERS + "</script>")
    long count(@Param("cid") Integer cid, @Param("name") String name);

    @Select("<script>" + COLUMNS + CHARACTERS + " ORDER BY c.id LIMIT #{size} OFFSET #{offset}</script>")
    List<CharacterRow> search(@Param("cid") Integer cid, @Param("name") String name,
                              @Param("offset") int offset, @Param("size") int size);

    @Select(COLUMNS + " FROM characters c JOIN accounts a ON a.id=c.accountid WHERE c.id=#{cid}")
    CharacterRow character(@Param("cid") int cid);

    @Select("""
            <script>
            SELECT accountid AS ownerId, id AS characterId FROM characters WHERE accountid IN
            <foreach collection="owners" item="owner" open="(" separator="," close=")">#{owner}</foreach>
            </script>
            """)
    List<Member> members(@Param("owners") List<Integer> owners);

    @Select("SELECT loggedin FROM accounts WHERE id=#{owner} FOR UPDATE")
    Integer lockAccount(@Param("owner") int owner);

    @Select("SELECT id FROM characters WHERE id=#{cid} AND accountid=#{owner} FOR UPDATE")
    Integer lockCharacter(@Param("owner") int owner, @Param("cid") int cid);

    // 装备扩展列一并纳入版本检查，避免管理员在看不到潜能、星级等变更时删除新版本。
    // e.* 仅用于服务端计算版本，响应及 UPDATE 都显式限定基础属性。
    String ITEM = """
            SELECT i.inventoryitemid AS bagid,i.characterid,i.accountid,i.itemid,i.inventorytype,
                   i.position,i.quantity,i.owner,i.petid,i.flag,i.expiration,i.giftFrom,e.*
              FROM inventoryitems i
              LEFT JOIN inventoryequipment e ON e.inventoryitemid=i.inventoryitemid
             WHERE i.type=1 AND i.characterid=#{cid}
               AND (i.accountid IS NULL OR i.accountid=0 OR i.accountid=#{owner})
            """;

    @Select(ITEM + " AND i.inventorytype=#{tab} ORDER BY i.position,i.inventoryitemid,e.inventoryequipmentid LIMIT 1001")
    List<Map<String, Object>> items(@Param("owner") int owner, @Param("cid") int cid, @Param("tab") int tab);

    @Select(ITEM + " AND i.inventoryitemid=#{id} FOR UPDATE")
    List<Map<String, Object>> lockItem(@Param("owner") int owner, @Param("cid") int cid, @Param("id") long id);

    @Update("""
            UPDATE inventoryitems SET quantity=#{quantity},expiration=#{expiration}
             WHERE inventoryitemid=#{id} AND type=1 AND characterid=#{cid} AND inventorytype=#{tab}
            """)
    int edit(@Param("cid") int cid, @Param("id") long id, @Param("tab") int tab,
             @Param("quantity") int quantity, @Param("expiration") long expiration);

    @Update("""
            UPDATE inventoryequipment SET upgradeslots=#{v.upgradeSlots},level=#{v.level},
                   str=#{v.str},dex=#{v.dex},`int`=#{v.int},luk=#{v.luk},hp=#{v.hp},mp=#{v.mp},
                   watk=#{v.pAtk},matk=#{v.mAtk},wdef=#{v.pDef},mdef=#{v.mDef},
                   acc=#{v.acc},avoid=#{v.avoid},hands=#{v.hands},speed=#{v.speed},jump=#{v.jump},
                   vicious=#{v.vicious},itemlevel=#{v.itemLevel},itemexp=#{v.itemExp}
             WHERE inventoryequipmentid=#{gear} AND inventoryitemid=#{id} AND ringid=-1
            """)
    int equipment(@Param("id") long id, @Param("gear") long gear, @Param("v") Map<String, Integer> values);

    @Delete("DELETE FROM inventoryequipment WHERE inventoryequipmentid=#{gear} AND inventoryitemid=#{id} AND ringid=-1")
    int removeEquipment(@Param("id") long id, @Param("gear") long gear);

    @Delete("DELETE FROM inventoryitems WHERE inventoryitemid=#{id} AND type=1 AND characterid=#{cid} AND inventorytype=#{tab}")
    int remove(@Param("cid") int cid, @Param("id") long id, @Param("tab") int tab);
}
