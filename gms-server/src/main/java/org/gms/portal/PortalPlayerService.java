package org.gms.portal;

import lombok.RequiredArgsConstructor;
import org.gms.client.Job;
import org.gms.constants.game.GameConstants;
import org.gms.dao.mapper.PortalPlayerMapper;
import org.gms.dao.mapper.PortalPlayerMapper.CharacterRow;
import org.springframework.stereotype.Service;

import java.util.List;

import static org.gms.portal.PortalErrors.reject;

/** 一律读取最近提交的角色快照，Web 线程不枚举频道、触碰在线角色或触发存档。 */
@Service
@RequiredArgsConstructor
public class PortalPlayerService {
    private final PortalPlayerMapper mapper;
    private final PortalOwnership ownership;
    private final PortalLimits limits;

    public record CharacterView(int id, String name, int level, int world, String worldName, int job, String jobName,
                                int map, int hp, int mp, int maxHp, int maxMp, long meso, long exp, int fame) {}

    public PortalPlayerMapper.Profile profile() {
        var profile = mapper.profile(current());
        if (profile == null) throw reject(401, "session");
        return profile;
    }

    public List<CharacterView> characters() {
        return mapper.characters(current(), null).stream().map(this::view).toList();
    }

    public CharacterView character(int cid) {
        var rows = mapper.characters(current(), cid);
        if (rows.isEmpty()) throw reject(404, "owner");
        return view(rows.getFirst());
    }

    public PortalPlayerMapper.Progress progress(int cid) {
        var row = mapper.progress(current(), cid);
        if (row == null) throw reject(404, "owner");
        return row;
    }

    private int current() {
        int id = ownership.accountId();
        limits.check("player:" + id, 120);
        return id;
    }

    private CharacterView view(CharacterRow row) {
        String world = row.world() >= 0 && row.world() < GameConstants.WORLD_NAMES.length
                ? GameConstants.WORLD_NAMES[row.world()] : "#" + row.world();
        Job job = Job.getById(row.job());
        String jobName = job != null && job.getId() == row.job() ? job.getName() : "#" + row.job();
        return new CharacterView(row.id(), row.name(), row.level(), row.world(), world, row.job(), jobName, row.map(),
                row.hp(), row.mp(), row.maxHp(), row.maxMp(), row.meso(), row.exp(), row.fame());
    }
}
