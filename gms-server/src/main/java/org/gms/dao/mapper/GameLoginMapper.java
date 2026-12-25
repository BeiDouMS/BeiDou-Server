package org.gms.dao.mapper;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.apache.ibatis.annotations.Param;

import java.sql.Date;
import java.sql.Timestamp;
import java.util.List;
import java.util.Set;

/** 登录、换线及账号级设置。凭据只供校验，禁止在日志中输出账号快照。 */
public interface GameLoginMapper {
    record CharacterRow(int id, String name) {}
    record DeleteCheck(int world, int guildId, int guildRank, int familyId, boolean pendingTransfer) {}

    @Getter @Setter
    class Session {
        private int state;
        private Timestamp lastLogin;
        private Date birthday;
    }

    @Getter @Setter
    final class Login extends Session {
        private int id;
        private String password;
        private byte gender;
        private int banned;
        private String pin;
        private String pic;
        private byte slots;
        private byte tos;
        private int language;
        private String profileVersion;
    }

    @Getter @RequiredArgsConstructor
    final class NewAccount {
        @Setter private Integer id;
        private final String name;
        private final String password;
        private final Date birthday;
        private final Timestamp tempBan;
    }

    List<CharacterRow> characters(@Param("id") int id, @Param("world") int world);
    DeleteCheck deletion(@Param("id") int id, @Param("characterId") int characterId);
    int register(NewAccount account);
    Login lookup(@Param("name") String name);
    Session session(@Param("id") int id);
    int claim(@Param("id") int id, @Param("passwordVersion") String passwordVersion,
              @Param("profileVersion") String profileVersion, @Param("now") Timestamp now);
    int migrate(@Param("id") int id, @Param("passwordVersion") String passwordVersion,
                @Param("profileVersion") String profileVersion, @Param("newHash") String newHash);
    int acceptTerms(@Param("id") int id, @Param("passwordVersion") String passwordVersion,
                    @Param("profileVersion") String profileVersion);
    int releaseStale(@Param("id") int id, @Param("state") int state, @Param("observed") Timestamp observed,
                     @Param("now") Timestamp now);
    int claimTransition(@Param("id") int id, @Param("observed") Timestamp observed, @Param("now") Timestamp now);
    int changeState(@Param("id") int id, @Param("state") int state, @Param("now") Timestamp now,
                    @Param("orphan") boolean orphan);

    boolean bannedIp(@Param("address") String address);
    boolean bannedHwid(@Param("hwid") String hwid);
    boolean bannedMac(@Param("macs") Set<String> macs);
    String hwid(@Param("id") int id);
    String macs(@Param("id") int id);
    int banHwid(@Param("hwid") String hwid);
    List<String> macFilters();
    int banMacs(@Param("account") String account, @Param("macs") List<String> macs);
    Timestamp tempBan(@Param("id") int id);
    Byte banReason(@Param("id") int id);
    Integer voteTime(@Param("name") String name);
    Integer votePoints(@Param("id") int id);

    int changePin(@Param("id") int id, @Param("pin") String pin);
    int changePic(@Param("id") int id, @Param("pic") String pic);
    int changeHwid(@Param("id") int id, @Param("hwid") String hwid);
    int changeMacs(@Param("id") int id, @Param("macs") String macs);
    int changeVotePoints(@Param("id") int id, @Param("points") int points);
    int changeSlots(@Param("id") int id, @Param("slots") int slots);
    int changeGender(@Param("id") int id, @Param("gender") byte gender);
}
