package org.gms.service;

import org.gms.dao.RequiredFilter;
import com.mybatisflex.core.query.QueryWrapper;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.dao.entity.DailyGiftRewardDO;
import org.gms.dao.mapper.DailyGiftRewardMapper;
import org.gms.server.daily.DailyGiftConfigManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

/**
 * 每日礼物配置管理服务：28 天列表 / 按 day upsert / reload 热更。
 * 照 WitchConfigService 骨架；save 后自动 reload。
 */
@Service
@AllArgsConstructor
@Slf4j
public class DailyGiftConfigService {
    private final DailyGiftRewardMapper mapper;

    public List<DailyGiftRewardDO> list() {
        List<DailyGiftRewardDO> rows = new ArrayList<>(mapper.selectAll());
        rows.sort(Comparator.comparing(DailyGiftRewardDO::getDay,
                Comparator.nullsLast(Integer::compareTo)));
        return rows;
    }

    @Transactional(rollbackFor = Exception.class)
    public void save(DailyGiftRewardDO dto) {
        if (dto == null || dto.getDay() == null || dto.getDay() < 1 || dto.getDay() > 28)
            throw new IllegalArgumentException("day must be 1..28");
        DailyGiftRewardDO ex = mapper.selectOneByQuery(
                QueryWrapper.create().where(RequiredFilter.eq("day", dto.getDay())));
        if (ex != null) dto.setId(ex.getId());
        dto.setUpdateTime(new Date());
        if (dto.getId() == null) {
            dto.setCreateTime(new Date());
            mapper.insert(dto);
        } else {
            mapper.update(dto);
        }
        reload();
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveBatch(List<DailyGiftRewardDO> list) {
        if (list == null || list.isEmpty()) return;
        for (DailyGiftRewardDO dto : list) {
            if (dto == null || dto.getDay() == null || dto.getDay() < 1 || dto.getDay() > 28)
                throw new IllegalArgumentException("day must be 1..28");
            DailyGiftRewardDO ex = mapper.selectOneByQuery(
                    QueryWrapper.create().where(RequiredFilter.eq("day", dto.getDay())));
            if (ex != null) dto.setId(ex.getId());
            dto.setUpdateTime(new Date());
            if (dto.getId() == null) { dto.setCreateTime(new Date()); mapper.insert(dto); }
            else mapper.update(dto);
        }
        reload();
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        if (id != null) { mapper.deleteById(id); reload(); }
    }

    public void reload() { DailyGiftConfigManager.reload(); }
}
