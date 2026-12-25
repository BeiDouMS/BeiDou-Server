package org.gms.portal;

import lombok.RequiredArgsConstructor;
import org.gms.client.Job;
import org.gms.constants.game.GameConstants;
import org.gms.dao.mapper.PortalPlayerMapper;
import org.gms.dao.mapper.PortalPlayerMapper.CharacterRow;
import org.gms.server.cashshop.CashShopItemNames;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
    public record Item(int id, int slot, int type, int quantity, String name, Integer upgradeSlots,
                       Integer str, Integer dex, Integer intelligence, Integer luk, Integer watk, Integer matk) {}
    public record Inventory(List<Item> inventory, List<Item> equipment) {}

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

    public Inventory inventory(int cid) {
        int account = current();
        // 区分空背包与不存在或未授权的角色。明细查询再次限定归属。
        if (!ownership.owns(account, cid)) throw reject(404, "owner");
        List<Item> bag = new ArrayList<>();
        List<Item> worn = new ArrayList<>();
        Map<Integer, String> names = new HashMap<>();
        for (var row : mapper.inventory(account, cid)) {
            String name = names.computeIfAbsent(row.id(), id -> CashShopItemNames.resolve(id, "#" + id));
            Item item = new Item(row.id(), row.slot(), row.type(), row.quantity(), name, row.upgradeSlots(),
                    row.str(), row.dex(), row.intelligence(), row.luk(), row.watk(), row.matk());
            (row.type() == -1 ? worn : bag).add(item);
        }
        return new Inventory(bag, worn);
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
