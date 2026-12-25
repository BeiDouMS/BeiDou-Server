package org.gms.service;

import org.gms.dao.RequiredFilter;
import com.mybatisflex.core.query.QueryWrapper;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.dao.entity.BreakthroughTierDO;
import org.gms.dao.entity.WitchActivityConfigDO;
import org.gms.dao.entity.WitchRewardDO;
import org.gms.dao.mapper.BreakthroughTierMapper;
import org.gms.dao.mapper.WitchActivityConfigMapper;
import org.gms.dao.mapper.WitchRewardMapper;
import org.gms.server.witch.WitchConfigManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;

/**
 * 魔女森林 / 突破石配置 Web 管理服务 — 3 类 CRUD + reload 热更。
 * 照 SetItemService.java:22-72 骨架；保存/删除后自动 reload（时段过滤 + 原子替换快照）。
 */
@Service
@AllArgsConstructor
@Slf4j
public class WitchConfigService {
    private final WitchRewardMapper rewardMapper;
    private final BreakthroughTierMapper tierMapper;
    private final WitchActivityConfigMapper configMapper;

    // ---------- 奖项 ----------
    public List<WitchRewardDO> listRewards() {
        return rewardMapper.selectAll();
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveReward(WitchRewardDO dto) {
        if (dto == null || dto.getItemId() == null || dto.getItemId() <= 0)
            throw new IllegalArgumentException("itemId must be positive");
        dto.setUpdateTime(new Date());
        if (dto.getId() == null) dto.setCreateTime(new Date());
        if (dto.getId() == null) rewardMapper.insert(dto); else rewardMapper.update(dto);
        reload();
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteReward(Long id) {
        if (id != null) { rewardMapper.deleteById(id); reload(); }
    }

    // ---------- 档位 ----------
    public List<BreakthroughTierDO> listTiers() {
        return tierMapper.selectAll();
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveTier(BreakthroughTierDO dto) {
        if (dto == null || dto.getItemId() == null || dto.getItemId() <= 0)
            throw new IllegalArgumentException("itemId must be positive");
        if (dto.getSuccessRate() == null || dto.getSuccessRate() < 0 || dto.getSuccessRate() > 100)
            throw new IllegalArgumentException("successRate must be 0..100");
        // upsert by item_id（web 保存可能不带主键）
        if (dto.getId() == null) {
            BreakthroughTierDO ex = tierMapper.selectOneByQuery(
                    QueryWrapper.create().where(RequiredFilter.eq("item_id", dto.getItemId())));
            if (ex != null) dto.setId(ex.getId());
        }
        dto.setUpdateTime(new Date());
        if (dto.getId() == null) { dto.setCreateTime(new Date()); tierMapper.insert(dto); }
        else tierMapper.update(dto);
        reload();
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteTier(Long id) {
        if (id != null) { tierMapper.deleteById(id); reload(); }
    }

    // ---------- 全局配置（单行） ----------
    public WitchActivityConfigDO getConfig() {
        List<WitchActivityConfigDO> rows = configMapper.selectAll();
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveConfig(WitchActivityConfigDO dto) {
        if (dto == null) throw new IllegalArgumentException("config required");
        List<WitchActivityConfigDO> rows = configMapper.selectAll();
        if (rows != null && !rows.isEmpty()) {
            dto.setId(rows.get(0).getId());
            dto.setUpdateTime(new Date());
            configMapper.update(dto);
        } else {
            dto.setId(null);
            dto.setCreateTime(new Date());
            dto.setUpdateTime(new Date());
            configMapper.insert(dto);
        }
        reload();
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteConfig(Long id) {
        if (id != null) { configMapper.deleteById(id); reload(); }
    }

    /** 热重载：全量重读 3 表 → 时段过滤 → 不可变快照原子替换。 */
    public void reload() {
        WitchConfigManager.reload();
    }
}
