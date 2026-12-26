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
import java.util.Date;

/** 角色元素状态表 实体类（左轮激活元素与永久解锁弹位，V1.11.86）。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("character_element_state")
public class CharacterElementStateDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 角色ID主键，关联 characters.id */
    @Id(keyType = KeyType.None)
    private Integer characterId;

    /** 左轮当前激活元素编码：0=物理，1..6=火冰雷毒圣暗 */
    private Byte activeElement;

    /** 永久解锁弹位位掩码：bit0=火..bit5=暗 */
    private Byte unlockedMask;

    /** 最后更新时间 */
    private Date updatedAt;
}
