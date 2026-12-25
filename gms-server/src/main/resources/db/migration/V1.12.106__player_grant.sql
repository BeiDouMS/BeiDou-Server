-- 仅新版在线发放使用。PROCESSING 不按时间自动解锁，避免进程中断后重复发放。
CREATE TABLE IF NOT EXISTS bd_player_grant (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '提交顺序，同一管理员按此列取最新回执',
    admin_id INT NOT NULL COMMENT '当前授权管理员账号主键',
    request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '客户端发放请求 UUID',
    previous VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '前一条回执 UUID，首条为空字符串',
    payload TEXT NOT NULL COMMENT '发放前序列化的完整有效参数 JSON',
    state ENUM('PROCESSING','ACCEPTED','UNKNOWN','CHECKED') NOT NULL COMMENT '处理中、调用已受理、结果未知、管理员已核对',
    failure_class VARCHAR(255) NULL COMMENT '未知结果仅留异常类型，按请求标识排查，不存异常正文或堆栈',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次占位时间',
    settled_at DATETIME(3) NULL COMMENT '发放调用返回或抛出异常的时间',
    checked_at DATETIME(3) NULL COMMENT '原管理员手动核对未知结果的时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_bd_player_grant_request (admin_id, request_id),
    UNIQUE KEY uk_bd_player_grant_previous (admin_id, previous),
    KEY idx_bd_player_grant_latest (admin_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='新版后台在线角色资源发放回执，受理不代表逐人到账';
