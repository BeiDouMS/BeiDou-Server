package org.gms.model.dto.launcher;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 补丁扫描并发布请求体。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PatchPublishReqDTO {
    private String channel;
    private String version;
    private String versionTitle;
    private String releaseDateText;
    private String minClientVersion;
    private String releaseNotes;
    private List<String> deleteFiles;
    /** 若为 true，允许无视 .img 魔数预警强行发布（默认 false）。 */
    private Boolean ignoreImgWarnings;
    /** 若为 true，发布成功后自动更新 launcher_config 的版本号与激活版本（默认 true）。 */
    private Boolean activateNow;
}
