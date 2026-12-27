package org.gms.service;

import com.mybatisflex.core.query.QueryWrapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.gms.dao.entity.WeatherBehaviorRuleDO;
import org.gms.dao.mapper.WeatherBehaviorRuleMapper;
import org.gms.net.server.Server;
import org.gms.net.server.world.World;
import org.gms.server.weather.WeatherBehaviorManager;
import org.gms.server.weather.WeatherEffectPackets;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Date;
import java.util.List;

/**
 * 天气系统 3.0 行为与战斗规则 CRUD + 热重载服务。
 */
@Service
@Slf4j
public class WeatherBehaviorService {
    private final WeatherBehaviorRuleMapper mapper;

    public WeatherBehaviorService(WeatherBehaviorRuleMapper mapper) {
        this.mapper = mapper;
    }

    @PostConstruct
    public void init() {
        try {
            WeatherBehaviorManager.reload();
        } catch (Exception e) {
            log.warn("[WeatherBehavior] init skipped: {}", e.getMessage());
        }
    }

    public List<WeatherBehaviorRuleDO> list() {
        return mapper.selectListByQuery(QueryWrapper.create().orderBy("sky_id ASC"));
    }

    @Transactional(rollbackFor = Exception.class)
    public WeatherBehaviorRuleDO save(WeatherBehaviorRuleDO dto) {
        if (dto == null || dto.getSkyId() == null || dto.getSkyId() < 0 || dto.getSkyId() > 9) {
            throw new IllegalArgumentException("skyId must be 0..9");
        }
        WeatherBehaviorRuleDO row = dto.getId() != null
                ? mapper.selectOneById(dto.getId())
                : mapper.selectOneByQuery(QueryWrapper.create().where("sky_id = ?", dto.getSkyId()));
        if (row == null) {
            row = new WeatherBehaviorRuleDO();
            row.setCreateTime(new Date());
        }
        row.setSkyId(dto.getSkyId());
        row.setPhysMeleeMul(bound(dto.getPhysMeleeMul(), 0.75, 1.35, 1.00));
        row.setPhysRangedMul(bound(dto.getPhysRangedMul(), 0.75, 1.35, 1.00));
        row.setWindRangedDelta(bound(dto.getWindRangedDelta(), 0.00, 0.20, 0.00));
        row.setMobSpeedMul(bound(dto.getMobSpeedMul(), 0.80, 1.25, 1.00));
        row.setMobAggroMul(bound(dto.getMobAggroMul(), 0.80, 1.30, 1.00));
        row.setPlayerDmgTakenMul(bound(dto.getPlayerDmgTakenMul(), 0.75, 1.35, 1.00));
        row.setExpMul(bound(dto.getExpMul(), 0.80, 1.50, 1.00));
        row.setDropMul(bound(dto.getDropMul(), 0.80, 1.50, 1.00));
        int status = dto.getStatusCode() == null ? 0 : Math.max(0, Math.min(5, dto.getStatusCode()));
        row.setStatusCode(status);
        row.setSlipScale(bound(dto.getSlipScale(), 0.00, 1.50, 1.00));
        row.setWindScale(bound(dto.getWindScale(), 0.00, 1.50, 1.00));
        row.setEnabled(dto.getEnabled() == null ? 1 : (dto.getEnabled() == 0 ? 0 : 1));
        row.setRemark(dto.getRemark());
        row.setUpdateTime(new Date());

        if (row.getId() == null) {
            mapper.insert(row);
        } else {
            mapper.update(row);
        }
        reloadAndBroadcast();
        return row;
    }

    public void reloadAndBroadcast() {
        WeatherBehaviorManager.reload();
        try {
            Server server = Server.getInstance();
            if (server != null && server.getWorlds() != null) {
                for (World w : server.getWorlds()) {
                    WeatherEffectPackets.broadcast(w);
                }
            }
        } catch (Exception e) {
            log.warn("[WeatherBehavior] broadcast skipped: {}", e.getMessage());
        }
    }

    private static BigDecimal bound(BigDecimal v, double min, double max, double def) {
        double val = v == null ? def : v.doubleValue();
        val = Math.max(min, Math.min(max, val));
        return BigDecimal.valueOf(val).setScale(2, RoundingMode.HALF_UP);
    }
}
