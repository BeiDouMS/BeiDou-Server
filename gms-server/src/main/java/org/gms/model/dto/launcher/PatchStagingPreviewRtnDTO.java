package org.gms.model.dto.launcher;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 扫描 staging 待发布目录预览返回体。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PatchStagingPreviewRtnDTO {
    private String stagingDir;
    private int fileCount;
    private long totalBytes;
    private int warningCount;
    private List<StagingFileItem> files;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StagingFileItem {
        private String path;
        private long size;
        private String sha256;
        private String format;
        private boolean imgCheckPassed;
        private String imgCheckMessage;
    }
}
