package org.gms.dao.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

import java.util.List;
import java.util.Map;

/** 角色子表行。父级任务的自增键由驱动逐条返回，关联子表只引用该批实际生成的键。 */
public final class CharacterSaveRows {
    private CharacterSaveRows() {}

    public record Cooldown(int skillId, long startTime, long length) {}
    public record Disease(int disease, int mobSkillId, int mobSkillLevel, int length) {}
    public record Key(int key, int type, int action) {}
    public record Skill(int skillId, int skillLevel, int masterLevel, long expiration) {}
    public record Macro(int skill1, int skill2, int skill3, String name, int shout, int position) {}
    public record Location(String locationType, int mapId, int portal) {}
    public record Rock(int mapId, int vip) {}
    public record Buddy(int buddyId, String group) {}
    public record Area(int area, String info) {}
    public record Event(String name, int info) {}
    public record Progress(long statusId, int progressId, String progress) {}
    public record Medal(long statusId, int mapId) {}

    @Getter
    @RequiredArgsConstructor
    public static final class Quest {
        @Setter private long statusId;
        private final int quest;
        private final int status;
        private final int time;
        private final long expires;
        private final int forfeited;
        private final int completed;
        private final Map<Integer, String> progress;
        private final List<Integer> maps;
    }
}
