-- 怪物公园专属通关与领取账本。部署前按项目约定备份，挂起奖励须保留至领取完毕。
CREATE TABLE IF NOT EXISTS monster_park_run (
    run_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '服务端本场 UUID，ParkLedger 只准全队登记一次',
    course_id INT NOT NULL COMMENT '路线首图编号，不含实例尾号',
    clear_day DATE NOT NULL COMMENT '服务器通关日，供账号日限和每日礼包核对',
    member_count TINYINT UNSIGNED NOT NULL COMMENT '本场领取人数 1 到 6 人',
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '全队登记时间',
    PRIMARY KEY (run_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='怪物公园全队通关凭证，每场一条，由 ParkLedger 入账';

CREATE TABLE IF NOT EXISTS monster_park_reward (
    run_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '对应 monster_park_run 的服务端场次',
    account_id INT NOT NULL COMMENT '原参赛账号，用于同账号跨角色共享日限',
    character_id INT NOT NULL COMMENT '原参赛角色，只有本人可领取',
    clear_day DATE NOT NULL COMMENT '通关日，领取跨日不改次数和礼盒',
    ordinal_no TINYINT UNSIGNED NOT NULL COMMENT '账号该日通关序号 1 到 10，未领奖也计入',
    clear_level INT NOT NULL COMMENT '通关时等级，锁定升级或经验档位',
    bonus_exp BIGINT NOT NULL COMMENT '275 至 299 级的五分之一经验，其余为 0，低于 275 级按升一级处理',
    gift_id INT NOT NULL COMMENT '按通关日确定的礼盒道具编号',
    gift_count SMALLINT UNSIGNED NOT NULL COMMENT '通关应发礼盒数量，按 197 规则为 2',
    claimed_at TIMESTAMP(3) NULL DEFAULT NULL COMMENT '空值为待领取，与角色背包存档同事务写回',
    PRIMARY KEY (run_id, account_id),
    UNIQUE KEY uk_park_daily (account_id, clear_day, ordinal_no),
    KEY ix_park_pending (account_id, character_id, claimed_at),
    CONSTRAINT fk_park_run FOREIGN KEY (run_id) REFERENCES monster_park_run(run_id),
    CONSTRAINT ck_park_ordinal CHECK (ordinal_no BETWEEN 1 AND 10)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='怪物公园账号日限及原角色待领奖励，ParkLedger 与 ParkDelivery 共用';
