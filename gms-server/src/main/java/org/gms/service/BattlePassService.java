package org.gms.service;

import org.gms.dao.RequiredFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mybatisflex.core.query.QueryWrapper;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.dao.entity.*;
import org.gms.dao.mapper.*;
import org.gms.server.CashShop;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 战令系统（完整赛季节制）：赛季 + 等级 + 免费/付费双轨奖励 + 角色进度。
 * 经验来源：赞助充值自动折算（通过 onSponsorRecharge 回调），也可后台直接加。
 */
@Service
@Slf4j
@AllArgsConstructor
public class BattlePassService {
    private final BattlePassSeasonMapper seasonMapper;
    private final BattlePassLevelMapper levelMapper;
    private final BattlePassProgressMapper progressMapper;
    private final BattlePassClaimMapper claimMapper;
    private final SponsorService sponsorService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 当前启用赛季 */
    public BattlePassSeasonDO currentSeason() {
        Date now = new Date();
        List<BattlePassSeasonDO> list = seasonMapper.selectListByQuery(
                QueryWrapper.create().where(RequiredFilter.eq("enabled", 1))
                        .and(RequiredFilter.le("start_time", now)).and(RequiredFilter.ge("end_time", now))
                        .orderBy("id", false));
        return list.isEmpty() ? null : list.get(0);
    }

    private BattlePassProgressDO getOrCreate(Integer seasonId, int charId) {
        BattlePassProgressDO p = progressMapper.selectOneByQuery(
                QueryWrapper.create().where(RequiredFilter.eq("season_id", seasonId)).and(RequiredFilter.eq("character_id", charId)));
        if (p == null) {
            p = BattlePassProgressDO.builder().seasonId(seasonId).characterId(charId)
                    .exp(0).level(1).premium(0).createTime(new Date()).updateTime(new Date()).build();
            progressMapper.insert(p);
        }
        return p;
    }

    /** 赞助充值 → 折算战令经验（由 CDK/GM 发放后调用） */
    @Transactional
    public void onSponsorRecharge(int charId, int sponsorAmount) {
        BattlePassSeasonDO s = currentSeason();
        if (s == null) return;
        BattlePassProgressDO p = getOrCreate(s.getId(), charId);
        int per = s.getExpPerSponsor() == null ? 1 : s.getExpPerSponsor();
        int newExp = (p.getExp() == null ? 0 : p.getExp()) + sponsorAmount * per;
        p.setExp(newExp);
        p.setLevel(calcLevel(s.getId(), newExp));
        p.setUpdateTime(new Date());
        progressMapper.update(p);
    }

    private int calcLevel(Integer seasonId, int exp) {
        List<BattlePassLevelDO> levels = levelMapper.selectListByQuery(
                QueryWrapper.create().where(RequiredFilter.eq("season_id", seasonId)).orderBy("level", false));
        int lv = 1;
        for (BattlePassLevelDO l : levels) {
            if (exp >= (l.getExpRequired() == null ? 0 : l.getExpRequired())) lv = l.getLevel();
        }
        return lv;
    }

    /** 主面板视图 */
    public Map<String, Object> getSeasonView(int charId) {
        BattlePassSeasonDO s = currentSeason();
        if (s == null) throw new IllegalStateException("当前无进行中的赛季");
        BattlePassProgressDO p = getOrCreate(s.getId(), charId);
        Map<String, Object> m = new HashMap<>();
        m.put("seasonName", s.getName());
        m.put("level", p.getLevel());
        m.put("exp", p.getExp());
        m.put("premium", p.getPremium() != null && p.getPremium() == 1);
        m.put("premiumPrice", s.getPremiumPrice() == null ? 0 : s.getPremiumPrice());
        return m;
    }

    /** 解锁付费轨道：扣可消费赞助 */
    @Transactional
    public void unlockPremium(int charId, Character chr) {
        BattlePassSeasonDO s = currentSeason();
        if (s == null) throw new IllegalStateException("当前无进行中的赛季");
        int price = s.getPremiumPrice() == null ? 0 : s.getPremiumPrice();
        if (price > 0) sponsorService.spend(charId, price);
        BattlePassProgressDO p = getOrCreate(s.getId(), charId);
        p.setPremium(1);
        p.setUpdateTime(new Date());
        progressMapper.update(p);
    }

    /** 等级视图列表（供脚本绘制可领/已领） */
    public List<Map<String, Object>> listLevelViews(int charId) {
        BattlePassSeasonDO s = currentSeason();
        List<Map<String, Object>> out = new ArrayList<>();
        if (s == null) return out;
        BattlePassProgressDO p = getOrCreate(s.getId(), charId);
        List<BattlePassLevelDO> levels = levelMapper.selectListByQuery(
                QueryWrapper.create().where(RequiredFilter.eq("season_id", s.getId())).orderBy("level", true));
        for (BattlePassLevelDO l : levels) {
            Map<String, Object> m = new HashMap<>();
            m.put("level", l.getLevel());
            m.put("reached", (p.getExp() == null ? 0 : p.getExp()) >= (l.getExpRequired() == null ? 0 : l.getExpRequired()));
            m.put("premiumUnlocked", p.getPremium() != null && p.getPremium() == 1);
            m.put("freeClaimed", claimed(s.getId(), charId, l.getLevel(), "free"));
            m.put("premiumClaimed", claimed(s.getId(), charId, l.getLevel(), "premium"));
            out.add(m);
        }
        return out;
    }

    private boolean claimed(Integer seasonId, int charId, int level, String track) {
        return claimMapper.selectOneByQuery(QueryWrapper.create()
                .where(RequiredFilter.eq("season_id", seasonId)).and(RequiredFilter.eq("character_id", charId))
                .and(RequiredFilter.eq("level", level)).and(RequiredFilter.eq("track", track))) != null;
    }

    /** 领取某级某轨奖励 */
    @Transactional
    public String claimReward(int charId, int level, String track, Character chr) {
        BattlePassSeasonDO s = currentSeason();
        if (s == null) throw new IllegalStateException("当前无进行中的赛季");
        BattlePassProgressDO p = getOrCreate(s.getId(), charId);
        BattlePassLevelDO l = levelMapper.selectOneByQuery(QueryWrapper.create()
                .where(RequiredFilter.eq("season_id", s.getId())).and(RequiredFilter.eq("level", level)));
        if (l == null) throw new IllegalArgumentException("等级不存在");
        if ((p.getExp() == null ? 0 : p.getExp()) < (l.getExpRequired() == null ? 0 : l.getExpRequired())) {
            throw new IllegalArgumentException("等级未达标");
        }
        if ("premium".equals(track) && (p.getPremium() == null || p.getPremium() != 1)) {
            throw new IllegalArgumentException("付费轨道未解锁");
        }
        if (claimed(s.getId(), charId, level, track)) {
            throw new IllegalArgumentException("该奖励已领取");
        }
        String json = "premium".equals(track) ? l.getPremiumReward() : l.getFreeReward();
        if (json != null && !json.isEmpty()) {
            try {
                grantRewards(chr, json);
            } catch (Exception e) {
                throw new IllegalStateException("奖励发放失败：" + e.getMessage(), e);
            }
        }
        claimMapper.insert(BattlePassClaimDO.builder()
                .seasonId(s.getId()).characterId(charId).level(level).track(track)
                .claimTime(new Date()).build());
        log.info("战令领取 角色={} 赛季={} 等级={} 轨道={}", charId, s.getId(), level, track);
        return "Lv" + level + " " + track + " 奖励已发放";
    }

    private void grantRewards(Character chr, String json) throws Exception {
        JsonNode root = objectMapper.readTree(json);
        int nx = root.path("nx").asInt(0), maple = root.path("maple").asInt(0), meso = root.path("meso").asInt(0);
        if (nx > 0) chr.getCashShop().gainCash(CashShop.NX_CREDIT, nx);
        if (maple > 0) chr.getCashShop().gainCash(CashShop.MAPLE_POINT, maple);
        if (meso > 0) chr.gainMeso(meso);
        JsonNode items = root.path("items");
        if (items.isArray()) {
            for (JsonNode it : items) {
                int id = it.path("id").asInt(0);
                short qty = (short) it.path("qty").asInt(1);
                long period = it.path("period").asLong(0);
                if (id <= 0) continue;
                if (period > 0) org.gms.client.inventory.manipulator.InventoryManipulator.addById(
                        chr.getClient(), id, qty, System.currentTimeMillis() + period * 1000L);
                else org.gms.client.inventory.manipulator.InventoryManipulator.addById(chr.getClient(), id, qty);
            }
        }
    }
}
