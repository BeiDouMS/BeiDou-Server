package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;
import org.gms.dao.entity.CharacterSaveData;
import org.gms.dao.entity.CharacterSaveRows;

import java.util.List;

/** 角色快照、状态、任务及子表。所有写操作使用调用方的同一连接。 */
public interface CharacterSaveMapper {
    Integer accountId(@Param("name") String name);
    Integer characterId(@Param("name") String name);
    String characterName(@Param("id") int id);
    int insertFame(@Param("id") int id, @Param("targetId") int targetId);
    int updateGuild(@Param("id") int id, @Param("guildId") int guildId,
                    @Param("guildRank") int guildRank, @Param("allianceRank") int allianceRank);
    int saveQuickSlots(@Param("accountId") int accountId, @Param("keymap") long keymap);
    int insertCharacter(@Param("row") CharacterSaveData row);
    int updateCharacter(@Param("row") CharacterSaveData row);

    int deleteCooldowns(@Param("id") int id);
    int insertCooldowns(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Cooldown> rows);

    int deleteDiseases(@Param("id") int id);
    int insertDiseases(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Disease> rows);

    int deleteKeys(@Param("id") int id);
    int insertKeys(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Key> rows);
    int deleteSkill(@Param("id") int id, @Param("skillId") int skillId);
    int insertSkills(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Skill> rows);
    int upsertSkills(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Skill> rows);

    int deleteMacros(@Param("id") int id);
    int insertMacros(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Macro> rows);

    int deleteLocations(@Param("id") int id);
    int insertLocations(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Location> rows);

    int deleteRocks(@Param("id") int id);
    int insertRocks(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Rock> rows);

    int deleteBuddies(@Param("id") int id);
    int insertBuddies(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Buddy> rows);

    int deleteAreas(@Param("id") int id);
    int insertAreas(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Area> rows);

    int deleteEvents(@Param("id") int id);
    int insertEvents(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Event> rows);

    int deleteQuests(@Param("id") int id);
    int insertQuests(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Quest> rows);

    int deleteProgress(@Param("id") int id);
    int insertProgress(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Progress> rows);

    int deleteMedals(@Param("id") int id);
    int insertMedals(@Param("id") int id, @Param("rows") List<CharacterSaveRows.Medal> rows);
}
