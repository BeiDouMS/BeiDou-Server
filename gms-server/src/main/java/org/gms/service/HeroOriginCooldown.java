package org.gms.service;

import com.mybatisflex.core.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import org.gms.client.Character;
import org.gms.dao.entity.CooldownsDO;
import org.gms.dao.mapper.CharactersMapper;
import org.gms.dao.mapper.CooldownsMapper;
import org.gms.manager.ServerManager;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

import static org.gms.dao.entity.table.CharactersDOTableDef.CHARACTERS_D_O;
import static org.gms.dao.entity.table.CooldownsDOTableDef.COOLDOWNS_D_O;
import static org.gms.server.HeroOrigin.SLASH;

/** 魂灵巨剑起手即保存。沿用 cooldowns 的绝对起点和毫秒长度，登录时不消费有效行。 */
@Service
@RequiredArgsConstructor
public class HeroOriginCooldown {
    private final CharactersMapper characters;
    private final CooldownsMapper cooldowns;

    public static HeroOriginCooldown getInstance() {
        return ServerManager.getApplicationContext().getBean(HeroOriginCooldown.class);
    }

    // 旧表仅有自增主键。只锁当前角色行，避免锁定整张冷却表，独立提交后才能发起技能。
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    public CooldownsDO reserve(int cid, long serverTime, long duration) {
        if (cid <= 0 || duration <= 0) return null;
        var role = characters.selectOneByQuery(QueryWrapper.create().select(CHARACTERS_D_O.ID)
                .where(CHARACTERS_D_O.ID.eq(cid)).forUpdate());
        if (role == null) return null;
        var old = cooldowns.selectListByQuery(QueryWrapper.create()
                .where(COOLDOWNS_D_O.CHARID.eq(cid)).and(COOLDOWNS_D_O.SKILLID.eq(SLASH)));
        long now = Math.max(serverTime, System.currentTimeMillis());
        if (active(old, now) != null) return null;
        if (!old.isEmpty()) cooldowns.deleteBatchByIds(old.stream().map(CooldownsDO::getId).toList());
        var row = CooldownsDO.builder().charid(cid).skillid(SLASH).starttime(now).length(duration).build();
        if (cooldowns.insert(row) != 1 || row.getId() == null) {
            throw new IllegalStateException(I18nUtil.getExceptionMessage("INTERNAL_SERVER_ERROR"));
        }
        return row;
    }

    // 支付失败或提交期间离图，仅撤销这次占用，不能删除同角色之后的冷却。
    public void cancel(CooldownsDO row) {
        if (row.getId() == null) return;
        cooldowns.deleteByQuery(QueryWrapper.create().where(COOLDOWNS_D_O.ID.eq(row.getId()))
                .and(COOLDOWNS_D_O.CHARID.eq(row.getCharid())).and(COOLDOWNS_D_O.SKILLID.eq(SLASH)));
    }

    private static CooldownsDO active(List<CooldownsDO> rows, long now) {
        CooldownsDO keep = null;
        long end = now;
        for (var row : rows) {
            if (row.getSkillid() != SLASH || row.getLength() <= 0 || row.getStarttime() < 0) continue;
            long expiry = row.getStarttime() + row.getLength();
            if (expiry > end && expiry - now <= Integer.MAX_VALUE) {
                keep = row;
                end = expiry;
            }
        }
        return keep;
    }

    static void restore(Character chr, CooldownsMapper mapper, List<CooldownsDO> rows, long now) {
        var keep = active(rows, now);
        var consumed = new ArrayList<Integer>();
        for (var row : rows) {
            if (row != keep) {
                consumed.add(row.getId());
                if (row.getSkillid() == SLASH) continue;
            }
            if (row.getSkillid() == 5221999 || row.getStarttime() + row.getLength() >= now) {
                chr.giveCoolDowns(row.getSkillid(), row.getStarttime(), row.getLength());
            }
        }
        // 按本次读取的行号清理，不能把查询后新写入的记录一并删除。
        if (!consumed.isEmpty()) mapper.deleteBatchByIds(consumed);
    }
}
