CREATE TABLE IF NOT EXISTS bd_cdk_create (
    admin_id INT NOT NULL COMMENT '发起创建的后台管理员账号 ID，来自已认证会话',
    request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '创建表单的 UUID，同一管理员重试时保持不变',
    payload_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '校验后批次参数的 SHA-256 十六进制摘要，不含卡密',
    batch_id BIGINT NULL COMMENT 'xy_cdk_batch.id，事务内预留时为空，批次删除后保留原 ID 防止重复生成',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '批次创建请求首次登记时间',
    PRIMARY KEY (admin_id, request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='后台 CDK 创建幂等回执，由 CdkAdminService 与批次和卡密同一事务写入';
