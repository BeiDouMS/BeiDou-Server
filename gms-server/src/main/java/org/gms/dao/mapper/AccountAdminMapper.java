package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 只使用游戏账号主键。游戏密码、PIN、PIC 均不读出，内部快照也不得直接返回浏览器。 */
public interface AccountAdminMapper {
    record State(int id, String name, int loggedin, int banned, int webadmin, String nick,
                 int gender, int mute, int language, int characterslots, String birthday, String email,
                 int stale, int unused, String stamp) {}
    record Member(int id, int world, int gm) {}

    State find(@Param("id") int id);

    State lock(@Param("id") int id);

    List<Member> members(@Param("id") int id);

    List<Member> lockMembers(@Param("id") int id);

    // 旧版编辑表单带回账户余额，只有未改动的原值才接受，永远不在资料编辑中覆盖它们。
    int unchangedBalances(@Param("id") int id, @Param("credit") Integer credit, @Param("prepaid") Integer prepaid,
                          @Param("points") Integer points, @Param("reward") Integer reward, @Param("vote") Integer vote);

    int edit(@Param("id") int id, @Param("nick") String nick, @Param("gender") int gender,
             @Param("mute") int mute, @Param("language") int language, @Param("slots") int slots,
             @Param("birthday") String birthday, @Param("email") String email, @Param("hash") String hash,
             @Param("pin") String pin, @Param("pic") String pic);

    int reset(@Param("id") int id);

    int ban(@Param("id") int id, @Param("reason") String reason);

    int unban(@Param("id") int id);

    void clearMacBans(@Param("id") int id);

    void clearIpBans(@Param("id") int id);

    // 仅在确认删除且账号从未使用时检查历史引用。不要调用逐个清理角色和仓库的级联删除。
    boolean referenced(@Param("id") int id, @Param("name") String name);

    int removeUnused(@Param("id") int id);
}
