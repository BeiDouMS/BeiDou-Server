package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;
import org.gms.dao.entity.AccountsDO;

import java.util.List;

/** 玩家 Web 只读投影。所有角色查询都在同一条 SQL 中限定账号，不能仅依赖前置检查。 */
public interface PortalPlayerMapper {
    AccountsDO credentialsByName(@Param("name") String name);

    AccountsDO credentialsById(@Param("id") int id);

    record Profile(int id, String name, String nick) {}

    Profile profile(@Param("id") int id);

    boolean owns(@Param("account") int account, @Param("cid") int cid);

    record CharacterRow(int id, String name, int level, int world, int job, int map, int hp, int mp,
                        int maxHp, int maxMp, long meso, long exp, int fame) {}

    List<CharacterRow> characters(@Param("account") int account, @Param("cid") Integer cid);

    record Progress(long questsCompleted, long questsActive, long partyVisits, long partyCompletions) {}

    Progress progress(@Param("account") int account, @Param("cid") int cid);
}
