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

/** 客户端增量补丁发布版本记录（client_patch_release）。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("client_patch_release")
public class ClientPatchReleaseDO implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    @Id(keyType = KeyType.Auto)
    private Long id;
    private String channel;
    private String version;
    private String manifestRelPath;
    private String manifestSha256;
    private String manifestSig;
    private String minClientVersion;
    private Integer fileCount;
    private Long totalBytes;
    private String deleteFilesJson;
    private String releaseNotes;
    private String status;
    private Date createTime;
}
