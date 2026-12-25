package org.gms.service;

import org.gms.dao.RequiredFilter;
import com.mybatisflex.core.query.QueryWrapper;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.dao.entity.DailyCheckinRewardDO;
import org.gms.dao.mapper.DailyCheckinRewardMapper;
import org.gms.server.daily.DailyCheckinConfigManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

/**
 * 每日签到配置管理服务：28 天列表 / 按 day upsert / reload 热更。
 * 照 WitchConfigService 骨架；save 后自动 reload。
 */
@Service
@AllArgsConstructor
@Slf4j
public class DailyCheckinConfigService {
    private final DailyCheckinRewardMapper mapper;

    public List<DailyCheckinRewardDO> list() {
        List<DailyCheckinRewardDO> rows = new ArrayList<>(mapper.selectAll());
        rows.sort(Comparator.comparing(DailyCheckinRewardDO::getDay,
                Comparator.nullsLast(Integer::compareTo)));
        return rows;
    }

    /** 保存单天：按 day 业务键 upsert（web 保存可能不带主键），写库后自动热更。 */
    @Transactional(rollbackFor = Exception.class)
    public void save(DailyCheckinRewardDO dto) {
        if (dto == null || dto.getDay() == null || dto.getDay() < 1 || dto.getDay() > 28)
            throw new IllegalArgumentException("day must be 1..28");
        if (dto.getGrantsJson() == null || dto.getGrantsJson().isBlank())
            dto.setGrantsJson("[]");
        DailyCheckinRewardDO ex = mapper.selectOneByQuery(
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

    /** 批量保存（前端整表保存入口）：逐行 upsert 后一次 reload。 */
    @Transactional(rollbackFor = Exception.class)
    public void saveBatch(List<DailyCheckinRewardDO> list) {
        if (list == null || list.isEmpty()) return;
        for (DailyCheckinRewardDO dto : list) {
            if (dto == null || dto.getDay() == null || dto.getDay() < 1 || dto.getDay() > 28)
                throw new IllegalArgumentException("day must be 1..28");
            if (dto.getGrantsJson() == null || dto.getGrantsJson().isBlank()) dto.setGrantsJson("[]");
            DailyCheckinRewardDO ex = mapper.selectOneByQuery(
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

    public void reload() { DailyCheckinConfigManager.reload(); }
}
