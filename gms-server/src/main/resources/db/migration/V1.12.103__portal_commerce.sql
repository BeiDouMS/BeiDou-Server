-- 门户交易采用 InnoDB。卡密、赞助、月卡、快递使用已有游戏表。默认没有上架商品。
CREATE TABLE IF NOT EXISTS portal_product (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '后台商品编号，门户按编号和版本下单',
    kind VARCHAR(16) NOT NULL COMMENT '商品类型 GIFT免费礼包 EXCHANGE赞助兑换 MEMBER角色月卡 TOPUP人工收款',
    title VARCHAR(80) NOT NULL COMMENT '运营设置的公开名称，创建订单时保存快照',
    description VARCHAR(300) NOT NULL DEFAULT '' COMMENT '公开说明，空串表示未填',
    price INT NOT NULL COMMENT 'TOPUP为人民币分，EXCHANGE和MEMBER为可消费赞助，GIFT固定0',
    amount INT NOT NULL DEFAULT 0 COMMENT 'TOPUP到账赞助数，其余为0',
    duration_days INT NOT NULL DEFAULT 0 COMMENT 'MEMBER延长的自然天数，其余为0',
    gift_bag_id BIGINT NULL COMMENT '对应xy_gift_bag.id，非礼包商品为空',
    reward_hash CHAR(64) NULL COMMENT '上架时礼包内容摘要，内容变更后必须重新复核商品',
    enabled TINYINT NOT NULL DEFAULT 0 COMMENT '1开放下单，0下架',
    version INT NOT NULL DEFAULT 1 COMMENT '商品乐观锁版本，编辑时递增',
    PRIMARY KEY(id),
    KEY ix_portal_product_enabled(enabled,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='门户商品目录，由管理端发布，玩家端只读';

CREATE TABLE IF NOT EXISTS portal_trade (
    order_no CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '交易单号，服务端随机生成',
    account_id INT NOT NULL COMMENT '下单账号，由玩家会话确定',
    character_id INT NOT NULL COMMENT '领取角色，发货前再次校验归属',
    request_key VARCHAR(96) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '玩家提供的单次意图幂等键，同账号不可重用',
    fingerprint CHAR(64) NOT NULL COMMENT '请求业务字段摘要，禁止存储原兑换码',
    kind VARCHAR(16) NOT NULL COMMENT '交易类型，商品类型或CDK',
    product_id BIGINT NULL COMMENT '下单商品编号，CDK为空',
    product_version INT NULL COMMENT '下单版本，CDK为空',
    title VARCHAR(80) NOT NULL COMMENT '商品或兑换批次标题快照',
    price INT NOT NULL COMMENT '收款人民币分或扣除赞助数，免费和CDK为0',
    amount INT NOT NULL COMMENT '入账赞助数量，无赞助为0',
    duration_days INT NOT NULL DEFAULT 0 COMMENT '角色月卡增加天数，其余为0',
    gift_bag_id BIGINT NULL COMMENT '引用的礼包编号，无礼包为空',
    grant_key VARCHAR(96) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '同一角色同一免费礼包只能领取一次，其余交易为空',
    status VARCHAR(24) NOT NULL COMMENT 'AWAITING_PAYMENT待收款 REVIEW待复核 PENDING_DELIVERY待发货 DELIVERED已发货 REJECTED复核驳回 CANCELLED已取消',
    payment_ref VARCHAR(96) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '人工核对的外部收款流水号，全局唯一，驳回仍保留',
    received_by INT NULL COMMENT '登记收款的管理员账号ID，未收款为空',
    reviewed_by INT NULL COMMENT '复核管理员账号ID，禁止本人收款复核',
    reason VARCHAR(240) NOT NULL DEFAULT '' COMMENT '最近一次管理员处理说明，仅管理端可见',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '下单时间',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后状态更新时间',
    PRIMARY KEY(order_no),
    UNIQUE KEY uk_portal_intent(account_id,request_key),
    UNIQUE KEY uk_portal_payment(payment_ref),
    UNIQUE KEY uk_portal_grant(grant_key),
    KEY ix_portal_history(account_id,character_id,created_at,order_no),
    KEY ix_portal_queue(status,created_at,order_no),
    KEY ix_portal_created(created_at,order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='玩家下单和人工收款复核，禁止物理删除或重置支付凭据';

CREATE TABLE IF NOT EXISTS portal_delivery (
    order_no CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '对应portal_trade.order_no，一单一份回执',
    reward_json TEXT NULL COMMENT '实际发出奖励快照，不含卡密、收款流水或玩家凭据',
    package_ids VARCHAR(500) NOT NULL DEFAULT '' COMMENT '逗号分隔的游戏快递包裹ID，空串表示无快递',
    balance_after INT NOT NULL COMMENT '发货后角色可消费赞助余额，0表示无余额',
    membership_until BIGINT NULL COMMENT '角色月卡发货后到期毫秒时间戳，非月卡交易为空',
    delivered_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '发货事务写入时间，快递尚需游戏内领取',
    PRIMARY KEY(order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='交易发货回执，与游戏资产和交易状态同事务提交';

CREATE TABLE IF NOT EXISTS portal_trade_audit (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '审计记录序号',
    target VARCHAR(48) NOT NULL COMMENT '交易单号或商品编号',
    action VARCHAR(32) NOT NULL COMMENT '创建、收款、复核、取消、发货或商品发布动作',
    actor VARCHAR(80) NOT NULL COMMENT '身份域和服务端确定的账号ID',
    detail VARCHAR(500) NOT NULL COMMENT '操作说明或商品版本，不记录完整兑换码和支付凭据',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '动作发生时间',
    PRIMARY KEY(id),
    KEY ix_portal_audit(target,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='后台及玩家交易审计，记录与状态变更同时提交';
