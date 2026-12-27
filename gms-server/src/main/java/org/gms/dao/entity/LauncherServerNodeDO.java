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

/** 启动器多线路/区服节点实体（launcher_server_node）。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("launcher_server_node")
public class LauncherServerNodeDO implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    @Id(keyType = KeyType.Auto)
    private Long id;
    private String name;
    private String host;
    private Integer port;
    private String channel;
    private String statusOverride;
    private Integer sortOrder;
    private Integer enabled;
    private Date createTime;
    private Date updateTime;
}
