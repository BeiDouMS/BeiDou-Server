package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.gms.dao.entity.AccountsDO;

import java.util.List;

/** 玩家 Web 只读投影。所有角色查询都在同一条 SQL 中限定账号，不能仅依赖前置检查。 */
public interface PortalPlayerMapper {
    @Select("SELECT id, name, password, banned, tempban FROM accounts WHERE name = #{name}")
    AccountsDO credentialsByName(@Param("name") String name);

    @Select("SELECT id, name, password, banned, tempban FROM accounts WHERE id = #{id}")
    AccountsDO credentialsById(@Param("id") int id);

    record Profile(int id, String name, String nick) {}

    @Select("SELECT id, name, COALESCE(nick, '') AS nick FROM accounts WHERE id = #{id}")
    Profile profile(@Param("id") int id);

    @Select("SELECT EXISTS(SELECT 1 FROM characters WHERE accountid = #{account} AND id = #{cid})")
    boolean owns(@Param("account") int account, @Param("cid") int cid);

    record CharacterRow(int id, String name, int level, int world, int job, int map, int hp, int mp,
                        int maxHp, int maxMp, long meso, long exp, int fame) {}

    @Select("""
            <script>
            SELECT id, name, level, world, job, map, hp, mp, maxhp AS maxHp, maxmp AS maxMp, meso, exp, fame
            FROM characters WHERE accountid = #{account}
            <if test="cid != null">AND id = #{cid}</if>
            ORDER BY world, id
            </script>
            """)
    List<CharacterRow> characters(@Param("account") int account, @Param("cid") Integer cid);

    record ItemRow(int id, int slot, int type, int quantity, Integer upgradeSlots, Integer str, Integer dex,
                   Integer intelligence, Integer luk, Integer watk, Integer matk) {}

    // ItemFactory.INVENTORY = 1，排除仓库、寄售、商城等其他容器。
    @Select("""
            SELECT i.itemid AS id, i.position AS slot, i.inventorytype AS type, i.quantity,
                   e.upgradeslots AS upgradeSlots, e.str, e.dex, e.`int` AS intelligence, e.luk, e.watk, e.matk
            FROM characters c JOIN inventoryitems i ON i.characterid = c.id
            LEFT JOIN inventoryequipment e ON e.inventoryitemid = i.inventoryitemid
            WHERE c.accountid = #{account} AND c.id = #{cid} AND i.type = 1
              AND i.inventorytype IN (-1, 1, 2, 3, 4, 5)
            ORDER BY i.inventorytype, i.position, i.inventoryitemid
            """)
    List<ItemRow> inventory(@Param("account") int account, @Param("cid") int cid);

    record Progress(long questsCompleted, long questsActive, long partyVisits, long partyCompletions) {}

    @Select("""
            SELECT (SELECT COUNT(*) FROM queststatus q WHERE q.characterid=c.id AND q.status=2) AS questsCompleted,
                   (SELECT COUNT(*) FROM queststatus q WHERE q.characterid=c.id AND q.status=1) AS questsActive,
                   (SELECT COUNT(*) FROM pq_visit_log p WHERE p.character_id=c.id AND p.event_type='ENTER') AS partyVisits,
                   (SELECT COUNT(*) FROM pq_visit_log p WHERE p.character_id=c.id AND p.event_type='COMPLETE') AS partyCompletions
            FROM characters c WHERE c.accountid = #{account} AND c.id = #{cid}
            """)
    Progress progress(@Param("account") int account, @Param("cid") int cid);
}
