package org.gms.model.dto.launcher;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 首次安装分卷底包扫描结果。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BasePackageScanRtnDTO {
    private String baseDir;
    private String version;
    private long totalCompressedBytes;
    private long estimatedExtractBytes;
    private String basePackageJson;
    private List<BasePartItem> parts;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BasePartItem {
        private String name;
        private String url;
        private long size;
        private String sha256;
    }
}
