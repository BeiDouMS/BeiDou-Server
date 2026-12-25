package org.gms.service;

import org.gms.dao.RequiredFilter;
import com.mybatisflex.core.query.QueryWrapper;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.dao.entity.*;
import org.gms.dao.mapper.*;
import org.gms.server.weather.WeatherConfigManager;
import org.gms.server.weather.WeatherService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 天气配置服务 — s9 版（2026-11-18）。四张表的 CRUD + reload；
 * state 汇总当前天空/时钟/各维度配置数量与 override 剩余时长。
 * 全部用字符串列名 QueryWrapper，避免依赖 APT 生成的 TableDef 类名。
 */
@Service
@AllArgsConstructor
@Slf4j
public class WeatherConfigService {
    private final WeatherRegionMapper regionMapper;
    private final WeatherMapRegionMapper mapRegionMapper;
    private final WeatherSeasonWeightMapper seasonMapper;
    private final WeatherOverrideMapper overrideMapper;
    private final WeatherTimingConfigMapper timingMapper;

    /** 分钟 → HH:MM（等价指令/墙钟字段用）。 */
    private static String formatMinute(int m) {
        int mm = Math.floorMod(m, WeatherService.MINUTES_PER_DAY);
        return String.format("%02d:%02d", mm / 60, mm % 60);
    }

    /**
     * 等价指令（内联拼装，避免与 WeatherAdminService 循环依赖）。
     * 语义与 WeatherAdminService.status() 保持一致：自动/冻结/裸天/强制天空。
     */
    private static String equivalentCommand() {
        byte skyId = WeatherService.currentSky();
        String skyName = WeatherService.skyName(skyId);
        boolean timeFrozen = WeatherService.isTimeOverridden();
        boolean skyForced = WeatherService.isOverridden();
        boolean bareSky = WeatherService.isBareSky();
        StringBuilder cmd = new StringBuilder("!weather");
        if (!timeFrozen && !skyForced) {
            cmd.append("（当前自动）");
        } else {
            if (bareSky) cmd.append(" midnight");
            else if (timeFrozen) cmd.append(' ').append(WeatherService.clockString());
            if (skyForced) cmd.append(' ').append(skyName);
        }
        return cmd.toString().trim();
    }

    // ---- timing（s9 V1.9.10：昼夜长度/重roll间隔/广播周期 单行配置）----

    /** 时序边界校验（与需求一致）：非法直接抛 IllegalArgumentException 由 GlobalExceptionHandler 转错误响应。 */
    private static void requireRange(Integer v, int min, int max, String name) {
        if (v == null) throw new IllegalArgumentException(name + " required");
        if (v < min || v > max) {
            throw new IllegalArgumentException(
                    name + " out of range [" + min + "," + max + "]: " + v);
        }
    }

    public WeatherTimingConfigDO getTiming() {
        WeatherTimingConfigDO row = pickTimingRow();
        if (row != null) return row;
        // 表空兜底（只读合成默认，不写库）：与代码默认值逐项一致，web 侧永远有可编辑的表单初值
        return WeatherTimingConfigDO.builder()
                .dayLengthMinutes(240).rollIntervalMinutes(15).broadcastIntervalSeconds(60)
                .enabled(1).remark("代码默认（库中无 timing 行）").build();
    }

    /** 约定单行；存在多行时取 id 最小的一条，行为确定。 */
    private WeatherTimingConfigDO pickTimingRow() {
        List<WeatherTimingConfigDO> rows = timingMapper.selectAll();
        WeatherTimingConfigDO pick = null;
        for (WeatherTimingConfigDO row : rows) {
            if (row == null) continue;
            if (pick == null || (row.getId() != null && pick.getId() != null
                    && row.getId() < pick.getId())) {
                pick = row;
            }
        }
        return pick;
    }

    /** 保存时序配置：校验 → 单行 upsert → reload 热更（day/roll 即时生效；broadcast 重启生效）。 */
    @Transactional(rollbackFor = Exception.class)
    public void saveTiming(WeatherTimingConfigDO dto) {
        if (dto == null) throw new IllegalArgumentException("timing config required");
        requireRange(dto.getDayLengthMinutes(), 10, 1440, "dayLengthMinutes");
        requireRange(dto.getRollIntervalMinutes(), 1, 720, "rollIntervalMinutes");
        requireRange(dto.getBroadcastIntervalSeconds(), 10, 600, "broadcastIntervalSeconds");
        if (dto.getEnabled() != null && dto.getEnabled() != 0 && dto.getEnabled() != 1) {
            throw new IllegalArgumentException("enabled must be 0 or 1");
        }
        dto.setUpdateTime(new Date());
        if (dto.getId() == null) {
            WeatherTimingConfigDO ex = pickTimingRow();
            if (ex != null) dto.setId(ex.getId());
        }
        if (dto.getId() == null) {
            if (dto.getCreateTime() == null) dto.setCreateTime(new Date());
            timingMapper.insert(dto);
        } else {
            timingMapper.update(dto);
        }
        reload();
    }

    // ---- region ----
    public List<WeatherRegionDO> listRegions() {
        return regionMapper.selectAll();
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveRegion(WeatherRegionDO dto) {
        if (dto == null || dto.getRegionName() == null || dto.getRegionName().isBlank()) {
            throw new IllegalArgumentException("regionName required");
        }
        dto.setUpdateTime(new Date());
        if (dto.getId() == null) {
            WeatherRegionDO ex = regionMapper.selectOneByQuery(
                    QueryWrapper.create().where(RequiredFilter.eq("region_name", dto.getRegionName())));
            if (ex != null) dto.setId(ex.getId());
        }
        if (dto.getId() == null) {
            if (dto.getCreateTime() == null) dto.setCreateTime(new Date());
            regionMapper.insert(dto);
        } else {
            regionMapper.update(dto);
        }
        reload();
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRegion(Long id) {
        if (id != null) { regionMapper.deleteById(id); reload(); }
    }

    // ---- season weight ----
    public List<WeatherSeasonWeightDO> listSeasonWeights() {
        return seasonMapper.selectAll();
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveSeasonWeight(WeatherSeasonWeightDO dto) {
        if (dto == null || dto.getSeason() == null || dto.getProfileId() == null) {
            throw new IllegalArgumentException("season and profileId required");
        }
        dto.setSeason(dto.getSeason().toUpperCase());
        dto.setUpdateTime(new Date());
        if (dto.getId() == null) {
            WeatherSeasonWeightDO ex = seasonMapper.selectOneByQuery(
                    QueryWrapper.create().where(RequiredFilter.eq("season", dto.getSeason()).and(RequiredFilter.eq("profile_id", dto.getProfileId()))));
            if (ex != null) dto.setId(ex.getId());
        }
        if (dto.getId() == null) {
            if (dto.getCreateTime() == null) dto.setCreateTime(new Date());
            seasonMapper.insert(dto);
        } else {
            seasonMapper.update(dto);
        }
        reload();
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSeasonWeight(Long id) {
        if (id != null) { seasonMapper.deleteById(id); reload(); }
    }

    // ---- map region ----
    public List<WeatherMapRegionDO> listMapRegions() {
        return mapRegionMapper.selectAll();
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveMapRegion(WeatherMapRegionDO dto) {
        if (dto == null || dto.getMapId() == null || dto.getRegionName() == null) {
            throw new IllegalArgumentException("mapId and regionName required");
        }
        dto.setUpdateTime(new Date());
        if (dto.getId() == null) {
            WeatherMapRegionDO ex = mapRegionMapper.selectOneByQuery(
                    QueryWrapper.create().where(RequiredFilter.eq("map_id", dto.getMapId())));
            if (ex != null) dto.setId(ex.getId());
        }
        if (dto.getId() == null) {
            if (dto.getCreateTime() == null) dto.setCreateTime(new Date());
            mapRegionMapper.insert(dto);
        } else {
            mapRegionMapper.update(dto);
        }
        reload();
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteMapRegion(Long id) {
        if (id != null) { mapRegionMapper.deleteById(id); reload(); }
    }

    // ---- override ----
    public List<WeatherOverrideDO> listOverrides() {
        return overrideMapper.selectAll();
    }

    /** 设置一条全局 override（freeze 语义，兼容既有 GM 调用）。 */
    public void setOverride(Integer profileId, Integer timeMinute, boolean bareSky, long holdMs, String remark) {
        setOverride(profileId, timeMinute, 0, bareSky, holdMs, remark);
    }

    /** 设置一条全局 override（写库 → reload 施加）。timeMode: 0=freeze定格 1=flow继续走。 */
    @Transactional(rollbackFor = Exception.class)
    public void setOverride(Integer profileId, Integer timeMinute, Integer timeMode,
                            boolean bareSky, long holdMs, String remark) {
        // 同一时刻只允许一条生效 override：先把旧的 enabled=1 置 0，再插新行。
        // 否则 reload 靠「到期最晚」挑选中，GM/web 连设会堆积多条 enabled=1；
        // 一旦 holdMs 可变，「最晚到期」就未必是「最新设置」，产生语义歧义。
        // 与 clearOverride 同款两参数 updateByQuery（s9 MyBatis-Flex 实测签名）。
        overrideMapper.updateByQuery(WeatherOverrideDO.builder().enabled(0).build(),
                QueryWrapper.create().where(RequiredFilter.eq("scope", "global").and(RequiredFilter.eq("enabled", 1))));
        WeatherOverrideDO row = new WeatherOverrideDO();
        row.setScope("global");
        row.setProfileId(profileId);
        row.setTimeMinute(timeMinute);
        row.setTimeMode(timeMode == null ? 0 : timeMode);
        row.setBareSky(bareSky ? 1 : 0);
        row.setExpireAt(System.currentTimeMillis() + holdMs);
        row.setEnabled(1);
        row.setRemark(remark);
        row.setCreateTime(new Date());
        row.setUpdateTime(new Date());
        overrideMapper.insert(row);
        reload();
    }

    /** 清除全部生效 override（写库置 enabled=0 → reload）。 */
    @Transactional(rollbackFor = Exception.class)
    public void clearOverride() {
        // updateByQuery 在 s9 是两参数形式：实体(带要更新的字段) + QueryWrapper(条件)
        overrideMapper.updateByQuery(WeatherOverrideDO.builder().enabled(0).build(),
                QueryWrapper.create().where(RequiredFilter.eq("enabled", 1)));
        reload();
    }

    /** 热重载：全表重读 → 原子替换快照 → 灌入 WeatherService → 广播。 */
    public void reload() {
        WeatherConfigManager.reload();
    }

    /** 当前运行时状态，含 override 剩余时长。 */
    public Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("clock", WeatherService.clockString());
        // 2026-11-23：补旧版 gms-ui 状态字段（墙钟对照 / 夜色强度 / 等价指令）
        m.put("wallClock", formatMinute(WeatherService.wallClockMinuteOfDay()));
        m.put("nightLevel", WeatherService.nightLevel());
        // 等价指令（内联拼装，避免循环依赖）
        m.put("equivalentCommand", equivalentCommand());
        m.put("timeOverridden", WeatherService.isTimeOverridden());
        m.put("season", WeatherService.currentSeason().name());
        m.put("sky", WeatherService.skyName(WeatherService.currentSky()));
        m.put("skyOverridden", WeatherService.isOverridden());
        m.put("bareSky", WeatherService.isBareSky());
        m.put("overrideRemainingSecs", WeatherConfigManager.overrideRemainingSecs());
        m.put("regions", listRegions().size());
        m.put("seasonWeights", listSeasonWeights().size());
        m.put("mapRegions", listMapRegions().size());
        m.put("overrideRecords", listOverrides().size());
        // 当前生效时序（reload 后即时值；broadcast 项为配置值，实际周期重启后生效）
        m.put("dayLengthMs", WeatherService.DAY_LENGTH_MS);
        m.put("rollIntervalMs", WeatherService.ROLL_INTERVAL_MS);
        m.put("broadcastIntervalMs", WeatherService.BROADCAST_INTERVAL_MS);
        return m;
    }
}
