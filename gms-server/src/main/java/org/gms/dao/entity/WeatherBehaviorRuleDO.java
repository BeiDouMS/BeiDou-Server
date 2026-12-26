package org.gms.dao.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Date;

/**
 * 天气系统 3.0 行为、物理互动与全职业战斗倍率规则实体。
 * skyId: 0..8 对应 WeatherProfile，9 为夜晚叠加层。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("weather_behavior_rule")
public class WeatherBehaviorRuleDO implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Integer skyId;
    private BigDecimal physMeleeMul;
    private BigDecimal physRangedMul;
    private BigDecimal windRangedDelta;
    private BigDecimal mobSpeedMul;
    private BigDecimal mobAggroMul;
    private BigDecimal playerDmgTakenMul;
    private BigDecimal expMul;
    private BigDecimal dropMul;
    private Integer statusCode;
    private BigDecimal slipScale;
    private BigDecimal windScale;
    private Integer enabled;
    private String remark;
    private Date createTime;
    private Date updateTime;
}
