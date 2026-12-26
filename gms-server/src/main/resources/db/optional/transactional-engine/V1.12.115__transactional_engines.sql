-- 显式维护窗口迁移。默认 classpath:db/migration 不包含此目录。
-- 只处理本库的 10 张历史 MyISAM 表（联盟两表通常已由 V1.11.6 转换）及 17 张沿用默认引擎的表。
-- 每张表独立检查，缺表、视图、InnoDB 及名单外对象不执行 DDL。
-- 仅转换本地可存储行的已知非事务引擎，禁止联邦表、合并表等访问外部数据的引擎。
-- 运维需先备份并停止写入，留足重建表及索引空间。MySQL DDL 隐式提交，失败时先核对已完成表，
-- 处理 Flyway 失败记录后用相同 locations 重跑，已转换的表不会再重建。业务回滚只适用于转换后的 DML。
-- DDL 名称使用静态白名单，动态部分仅保留已有自增游标，不回填数据、不修改列或索引定义。

-- MySQL 8 的 AUTO_INCREMENT 默认可读到 24 小时内的旧统计，删除历史大编号后不能退回 MAX(id)+1。
-- 只在读取元数据时绕过统计缓存。每次都在 PREPARE / ALTER 前恢复，避免 DDL 失败时污染复用连接。
SET @bd_engine_expiry = @@SESSION.information_schema_stats_expiry;

-- 历史显式 MyISAM 表。
SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `alliance` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='alliance' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('alliance' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `allianceguilds` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='allianceguilds' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('allianceguilds' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `area_info` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='area_info' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('area_info' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `drop_data` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='drop_data' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('drop_data' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `makercreatedata` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='makercreatedata' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('makercreatedata' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `makerrecipedata` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='makerrecipedata' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('makerrecipedata' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `makerrewarddata` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='makerrewarddata' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('makerrewarddata' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `makerreagentdata` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='makerreagentdata' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('makerreagentdata' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `newyear` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='newyear' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('newyear' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `nxcoupons` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='nxcoupons' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('nxcoupons' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

-- 历史未声明 ENGINE 的表，在默认 InnoDB 的部署不重建。
SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `quickslotkeymapped` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='quickslotkeymapped' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('quickslotkeymapped' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `world_prop` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='world_prop' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('world_prop' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `server_prop` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='server_prop' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('server_prop' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `game_config` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='game_config' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('game_config' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `lang_resources` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='lang_resources' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('lang_resources' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `wild_boss_state` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='wild_boss_state' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('wild_boss_state' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `wild_boss_kill` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='wild_boss_kill' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('wild_boss_kill' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `wild_boss_op_log` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='wild_boss_op_log' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('wild_boss_op_log' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `expedition_boss_kill_log` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='expedition_boss_kill_log' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('expedition_boss_kill_log' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `expedition_boss_event_log` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='expedition_boss_event_log' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('expedition_boss_event_log' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `expedition_boss_op_log` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='expedition_boss_op_log' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('expedition_boss_op_log' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `pq_config` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='pq_config' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('pq_config' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `pq_visit_log` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='pq_visit_log' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('pq_visit_log' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `pq_reward_config` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='pq_reward_config' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('pq_reward_config' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `pq_chain` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='pq_chain' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('pq_chain' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `pq_chain_stage` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='pq_chain_stage' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('pq_chain_stage' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET SESSION information_schema_stats_expiry = 0;
SET @bd_engine_ddl = COALESCE((
    SELECT CONCAT('ALTER TABLE `pq_chain_reward` ENGINE=InnoDB',
        IF(t.AUTO_INCREMENT IS NULL, '', CONCAT(', AUTO_INCREMENT=', CAST(t.AUTO_INCREMENT AS UNSIGNED))))
    FROM information_schema.TABLES t JOIN information_schema.ENGINES e ON e.ENGINE=t.ENGINE
    WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='pq_chain_reward' AND t.TABLE_TYPE='BASE TABLE'
      AND CAST(t.TABLE_SCHEMA AS BINARY)=CAST(DATABASE() AS BINARY) AND CAST(t.TABLE_NAME AS BINARY)=CAST('pq_chain_reward' AS BINARY)
      AND e.TRANSACTIONS='NO' AND t.ENGINE IN ('MyISAM','MEMORY','ARCHIVE','CSV')
), 'DO 0');
SET SESSION information_schema_stats_expiry = @bd_engine_expiry;
PREPARE bd_engine_change FROM @bd_engine_ddl;
EXECUTE bd_engine_change;
DEALLOCATE PREPARE bd_engine_change;

SET @bd_engine_ddl = NULL;
SET @bd_engine_expiry = NULL;
