package org.gms.controller;

import com.mybatisflex.core.query.QueryWrapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.gms.combat.element.ElementalConfig;
import org.gms.config.GameConfig;
import org.gms.constants.api.ApiConstant;
import org.gms.dao.entity.GameConfigDO;
import org.gms.dao.mapper.GameConfigMapper;
import org.gms.model.dto.ResultBody;
import org.gms.model.dto.SubmitBody;
import org.springframework.web.bind.annotation.*;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.gms.dao.entity.table.GameConfigDOTableDef.GAME_CONFIG_D_O;

/**
 * 元素属性伤害系统热配置 REST API（供 gms-ui 读取/热更新 game_config 中 elemental.system 项）。
 * 路径模式遵循 CLAUDE.md：/{controller}/{ApiConstant.LATEST}/{action}。
 */
@RestController
@RequestMapping("/elemental")
public class ElementalConfigController {

    private final GameConfigMapper gameConfigMapper;

    public ElementalConfigController(GameConfigMapper gameConfigMapper) {
        this.gameConfigMapper = gameConfigMapper;
    }

    @Tag(name = "/elemental/" + ApiConstant.LATEST)
    @Operation(summary = "读取元素系统热配置")
    @GetMapping("/" + ApiConstant.LATEST + "/config")
    public ResultBody<Map<String, String>> getConfig() {
        Map<String, String> values = new LinkedHashMap<>();
        ElementalConfig cfg = ElementalConfig.load();
        values.put("enabled", String.valueOf(cfg.isEnabled()));
        values.put("switch_cooldown_ms", String.valueOf(cfg.getSwitchCooldownMs()));
        values.put("power_divisor", String.valueOf(cfg.getPowerDivisor()));
        values.put("power_diminish", String.valueOf(cfg.getPowerDiminish()));
        values.put("off_element_ratio", String.valueOf(cfg.getOffElementRatio()));
        values.put("base_bonus_ratio", String.valueOf(cfg.getBaseBonusRatio()));
        values.put("same_origin_bonus", String.valueOf(cfg.getSameOriginBonus()));
        values.put("weak_base_mult", String.valueOf(cfg.getWeakBaseMult()));
        values.put("resist_base_mult", String.valueOf(cfg.getResistBaseMult()));
        values.put("break_immune_pen", String.valueOf(cfg.getBreakImmunePen()));
        values.put("break_immune_mult", String.valueOf(cfg.getBreakImmuneMult()));
        values.put("secondary_line_enabled", String.valueOf(cfg.isSecondaryLineEnabled()));
        return ResultBody.success(values);
    }

    @Tag(name = "/elemental/" + ApiConstant.LATEST)
    @Operation(summary = "热更新元素系统配置（写 game_config 并即时重载）")
    @PostMapping("/" + ApiConstant.LATEST + "/config")
    public ResultBody<Map<String, String>> updateConfig(@RequestBody SubmitBody<Map<String, String>> request) {
        Map<String, String> data = request == null ? null : request.getData();
        if (data != null) {
            for (Map.Entry<String, String> entry : data.entrySet()) {
                String code = entry.getKey();
                String value = entry.getValue();
                if (code == null || value == null || !DEFAULTS.containsKey(code)) {
                    continue;
                }
                GameConfigDO row = GameConfigDO.builder()
                        .configType(ElementalConfig.TYPE)
                        .configSubType(ElementalConfig.SUB_TYPE)
                        .configClazz(DEFAULTS.get(code))
                        .configCode(code)
                        .configValue(value)
                        .updateTime(new Date())
                        .build();
                persistAndHotReload(row);
            }
        }
        return getConfig();
    }

    private void persistAndHotReload(GameConfigDO row) {
        List<GameConfigDO> existing = gameConfigMapper.selectListByQuery(
                QueryWrapper.create()
                        .where(GAME_CONFIG_D_O.CONFIG_TYPE.eq(ElementalConfig.TYPE))
                        .and(GAME_CONFIG_D_O.CONFIG_SUB_TYPE.eq(ElementalConfig.SUB_TYPE))
                        .and(GAME_CONFIG_D_O.CONFIG_CODE.eq(row.getConfigCode())));
        if (existing.isEmpty()) {
            row.setConfigDesc(DEFAULT_DESCS.getOrDefault(row.getConfigCode(), row.getConfigCode()));
            gameConfigMapper.insertSelective(row);
        } else {
            GameConfigDO current = existing.get(0);
            row.setId(current.getId());
            if (current.getConfigDesc() == null || current.getConfigDesc().isBlank()
                    || current.getConfigDesc().equals(row.getConfigCode())) {
                row.setConfigDesc(DEFAULT_DESCS.getOrDefault(row.getConfigCode(), current.getConfigDesc()));
            }
            gameConfigMapper.update(row);
        }
        GameConfig.update(row);
    }

    private static final Map<String, String> DEFAULTS = new LinkedHashMap<>();
    private static final Map<String, String> DEFAULT_DESCS = new LinkedHashMap<>();

    static {
        DEFAULTS.put("enabled", "java.lang.Boolean");
        DEFAULTS.put("switch_cooldown_ms", "java.lang.Integer");
        DEFAULTS.put("power_divisor", "java.lang.Double");
        DEFAULTS.put("power_diminish", "java.lang.Double");
        DEFAULTS.put("off_element_ratio", "java.lang.Double");
        DEFAULTS.put("base_bonus_ratio", "java.lang.Double");
        DEFAULTS.put("same_origin_bonus", "java.lang.Double");
        DEFAULTS.put("weak_base_mult", "java.lang.Double");
        DEFAULTS.put("resist_base_mult", "java.lang.Double");
        DEFAULTS.put("break_immune_pen", "java.lang.Double");
        DEFAULTS.put("break_immune_mult", "java.lang.Double");
        DEFAULTS.put("secondary_line_enabled", "java.lang.Boolean");

        DEFAULT_DESCS.put("enabled", "元素属性伤害系统总开关（true=开启，false=关闭主伤害与追伤结算）");
        DEFAULT_DESCS.put("switch_cooldown_ms", "左轮切弹服务端冷却时间，毫秒（默认1000ms，0=无冷却）");
        DEFAULT_DESCS.put("power_divisor", "属强收益递减公式分母常数（M_power=1+power/(powerDivisor+powerDiminish*power)）");
        DEFAULT_DESCS.put("power_diminish", "属强收益递减系数（M_power=1+power/(powerDivisor+powerDiminish*power)）");
        DEFAULT_DESCS.put("off_element_ratio", "非激活元素属强折算比例（0.25=其他元素属强总和按25%计入有效属强）");
        DEFAULT_DESCS.put("base_bonus_ratio", "元素追伤基础转化率（0.15=主伤害的15%，再乘装备词条与3件共鸣加成）");
        DEFAULT_DESCS.put("same_origin_bonus", "同源共鸣追伤加成（0.15=技能原生元素与左轮激活元素相同时追伤+15%）");
        DEFAULT_DESCS.put("weak_base_mult", "克制基础倍率（1.5=150%，加上装备/9件共鸣克制加成后上限1.85）");
        DEFAULT_DESCS.put("resist_base_mult", "抗性基础倍率（0.5=50%，属性穿透按万分比逐点提升，最高不超过1.0）");
        DEFAULT_DESCS.put("break_immune_pen", "破免所需属性穿透阈值（0.30=穿透≥30%可将怪物免疫降级为破免伤害）");
        DEFAULT_DESCS.put("break_immune_mult", "破免后对免疫怪造成的伤害倍率（0.25=25%，未破免时免疫钳制为1点）");
        DEFAULT_DESCS.put("secondary_line_enabled", "是否启用独立元素追伤段（true=主伤害之外再结算一段左轮元素追伤并下发0x374F）");
    }
}
