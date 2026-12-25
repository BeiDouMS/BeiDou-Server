package org.gms.service;

import org.gms.dao.RequiredFilter;
import com.mybatisflex.core.query.QueryWrapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.gms.dao.entity.WeatherElementRuleDO;
import org.gms.dao.mapper.WeatherElementRuleMapper;
import org.gms.server.weather.WeatherElementManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/**
 * 天气×元素规则 CRUD（2026-11-23）。照 WitchConfigService 骨架：
 * 写操作后 reload 热更（Manager 不可变快照），DB 权威，无配时倍率 1.0 不改伤害。
 */
@Service
@Slf4j
public class WeatherElementService {
    private final WeatherElementRuleMapper mapper;

    public WeatherElementService(WeatherElementRuleMapper mapper) {
        this.mapper = mapper;
    }

    @PostConstruct
    public void init() {
        try {
            WeatherElementManager.reload();
        } catch (Exception e) {
            log.warn("[WeatherElement] init skipped: {}", e.getMessage());
        }
    }

    public List<WeatherElementRuleDO> list() {
        return mapper.selectAll();
    }

    /** 新增/更新一条规则（按 id 或业务键定位），写库后 reload。 */
    @Transactional(rollbackFor = Exception.class)
    public WeatherElementRuleDO save(WeatherElementRuleDO dto) {
        require(dto.getSkyId(), 0, 9, "skyId");
        require(dto.getElement(), 0, 7, "element");
        require(dto.getScope(), 0, 2, "scope");
        if (dto.getMultiplier() == null) {
            throw new IllegalArgumentException("multiplier required");
        }
        double m = dto.getMultiplier().doubleValue();
        if (m < 0.5 || m > 2.0) {
            throw new IllegalArgumentException("multiplier must be 0.50..2.00");
        }

        WeatherElementRuleDO row = dto.getId() != null
                ? mapper.selectOneById(dto.getId())
                : mapper.selectOneByQuery(QueryWrapper.create()
                        .where(RequiredFilter.eq("sky_id", dto.getSkyId()).and(RequiredFilter.eq("element", dto.getElement())).and(RequiredFilter.eq("scope", dto.getScope()))));
        if (row == null) {
            row = new WeatherElementRuleDO();
        }
        row.setSkyId(dto.getSkyId());
        row.setElement(dto.getElement());
        row.setScope(dto.getScope());
        row.setMultiplier(BigDecimal.valueOf(m).setScale(2));
        row.setEnabled(dto.getEnabled() == null ? 1 : dto.getEnabled());
        row.setRemark(dto.getRemark());
        row.setUpdateTime(new Date());
        if (row.getId() == null) {
            row.setCreateTime(new Date());
            mapper.insert(row);
        } else {
            mapper.update(row);
        }
        WeatherElementManager.reload();
        log.info("[WeatherElement] saved sky={} elem={} scope={} mul={}",
                row.getSkyId(), row.getElement(), row.getScope(), row.getMultiplier());
        return row;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        if (id != null) {
            mapper.deleteById(id);
            WeatherElementManager.reload();
        }
    }

    public void reload() {
        WeatherElementManager.reload();
    }

    private static void require(Integer v, int min, int max, String name) {
        if (v == null || v < min || v > max) {
            throw new IllegalArgumentException(name + " must be " + min + ".." + max);
        }
    }
}
