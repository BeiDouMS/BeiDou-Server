-- 只有跨账号 MTS 成交推进此版本。旧会话提交角色快照时应拒绝覆盖新余额。
SET @bd_mts_wallet = IF(
    EXISTS(SELECT 1 FROM information_schema.columns
           WHERE table_schema = DATABASE() AND table_name = 'accounts' AND column_name = 'mts_wallet_version'),
    'SELECT 1',
    'ALTER TABLE accounts ADD COLUMN mts_wallet_version BIGINT NOT NULL DEFAULT 0 COMMENT ''商城交易钱包版本'''
);
PREPARE bd_mts_wallet_stmt FROM @bd_mts_wallet;
EXECUTE bd_mts_wallet_stmt;
DEALLOCATE PREPARE bd_mts_wallet_stmt;

CREATE TABLE IF NOT EXISTS mts_purchase_receipt (
    listing_id INT UNSIGNED NOT NULL COMMENT '挂单编号，每个挂单最多成交一次',
    request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '服务端提交凭据，核实提交回执丢失',
    buyer_account INT NOT NULL COMMENT '买方账号',
    buyer_character INT NOT NULL COMMENT '买方领取角色',
    seller_account INT NOT NULL COMMENT '原卖家账号',
    seller_character INT NOT NULL COMMENT '原挂单角色',
    item_id INT NOT NULL COMMENT '原物品模板',
    quantity INT NOT NULL COMMENT '原数量',
    seller_price INT NOT NULL COMMENT '挂牌价，卖家实收',
    buyer_cost INT NOT NULL COMMENT '含税扣款',
    buyer_before INT NOT NULL COMMENT '买家原余额',
    seller_before INT NOT NULL COMMENT '卖家原余额',
    buyer_version BIGINT NOT NULL COMMENT '成交后买家钱包版本',
    seller_version BIGINT NOT NULL COMMENT '成交后卖家钱包版本',
    from_cart TINYINT NOT NULL COMMENT '是否购物车购买',
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '成交时间',
    PRIMARY KEY (listing_id),
    UNIQUE KEY uk_mts_purchase_request (request_id),
    KEY ix_mts_purchase_buyer (buyer_account, created_at),
    KEY ix_mts_purchase_seller (seller_account, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城交易双侧钱包与物品成交回执';

-- 购物车原表仅以自身流水号为主键，避免按挂单加锁时扫描全表。
SET @bd_mts_cart = IF(
    NOT EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'mts_cart')
    OR EXISTS(SELECT 1 FROM information_schema.statistics
              WHERE table_schema = DATABASE() AND table_name = 'mts_cart' AND index_name = 'ix_mts_cart_listing'),
    'SELECT 1',
    'ALTER TABLE mts_cart ADD INDEX ix_mts_cart_listing (itemid, cid)'
);
PREPARE bd_mts_cart_stmt FROM @bd_mts_cart;
EXECUTE bd_mts_cart_stmt;
DEALLOCATE PREPARE bd_mts_cart_stmt;
