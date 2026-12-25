-- 门户内容单独审批。原有 game_notice 仅供只读展示，不迁移、不改写。
CREATE TABLE bd_portal_article (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '文章主键',
    category VARCHAR(12) NOT NULL COMMENT 'notice 公告、play 玩法、guide 攻略',
    locale VARCHAR(10) NOT NULL COMMENT 'zh-CN 或 en-US',
    title VARCHAR(100) NOT NULL COMMENT '纯文本标题',
    body TEXT NOT NULL COMMENT '纯文本正文，最多 12000 个字符',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '优先级，越大越靠前',
    enabled TINYINT NOT NULL DEFAULT 0 COMMENT '0 草稿或已下架，1 已审核发布',
    deleted TINYINT NOT NULL DEFAULT 0 COMMENT '1 已归档，不再展示',
    version INT NOT NULL DEFAULT 1 COMMENT '每次修改、审批或下架均递增',
    creator_id INT NOT NULL COMMENT '创建人账号 ID，禁止自审',
    created_by VARCHAR(64) NOT NULL COMMENT '创建人登录名',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    editor_id INT NOT NULL COMMENT '最近编辑人账号 ID，禁止自审',
    updated_by VARCHAR(64) NOT NULL COMMENT '最近编辑人登录名',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最近编辑时间',
    published_by VARCHAR(64) DEFAULT NULL COMMENT '当前版本发布人登录名',
    published_at DATETIME DEFAULT NULL COMMENT '当前版本发布时间',
    PRIMARY KEY (id),
    KEY idx_bd_portal_reader (category, locale, deleted, enabled, sort_order, published_at, id),
    KEY idx_bd_portal_editor (deleted, updated_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='玩家门户公告、玩法和攻略';

CREATE TABLE bd_portal_article_event (
    article_id BIGINT NOT NULL COMMENT '关联文章',
    version INT NOT NULL COMMENT '操作成功后的文章版本',
    actor_id INT NOT NULL COMMENT '操作人账号 ID',
    actor VARCHAR(64) NOT NULL COMMENT '操作人登录名',
    action_type VARCHAR(16) NOT NULL COMMENT '创建、修改、上线、下架或归档',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
    PRIMARY KEY (article_id, version),
    CONSTRAINT fk_bd_portal_article_event FOREIGN KEY (article_id) REFERENCES bd_portal_article(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='门户内容审批与上下架事件';
