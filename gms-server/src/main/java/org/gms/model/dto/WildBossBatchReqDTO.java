package org.gms.model.dto;

import lombok.Data;

import java.util.List;

/** 批量操作请求：目标为若干 (worldId, channelId, defKey) 三元组。 */
@Data
public class WildBossBatchReqDTO {
    private int worldId;
    /** 目标频道列表（1-based）；旧模式必须显式提供。旧模式兼容。 */
    private List<Integer> channels;
    /** 目标 Boss defKey 列表；旧模式必须显式提供。旧模式兼容。 */
    private List<String> defKeys;
    /** 仅处理死亡线路（两种模式通用）。 */
    private boolean deadOnly;
    /** 精确目标（新模式）：前端逐 Boss 展开后勾选的 (defKey, channelId) 列表；提供时优先，空数组不刷新。 */
    private List<Target> targets;

    @Data
    public static class Target {
        private String defKey;
        private int channelId;
    }
}
