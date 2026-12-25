-- 旧日志没有实例号，保留 NULL。新日志由同一个副本实例为全队生成一次标识。
SET @pq_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'pq_visit_log' AND column_name = 'run_id'
), 'DO 0', 'ALTER TABLE pq_visit_log ADD COLUMN run_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT ''副本实例 UUID，重连沿用，历史及非托管日志为空''');
PREPARE pq_stmt FROM @pq_ddl;
EXECUTE pq_stmt;
DEALLOCATE PREPARE pq_stmt;

SET @pq_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'pq_visit_log' AND index_name = 'uk_pq_run_member_event'
), 'DO 0', 'ALTER TABLE pq_visit_log ADD UNIQUE KEY uk_pq_run_member_event (run_id, character_id, event_type)');
PREPARE pq_stmt FROM @pq_ddl;
EXECUTE pq_stmt;
DEALLOCATE PREPARE pq_stmt;

SET @pq_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'pq_visit_log' AND index_name = 'idx_pq_daily_entry'
), 'DO 0', 'ALTER TABLE pq_visit_log ADD KEY idx_pq_daily_entry (pq_type, character_id, event_type, event_at)');
PREPARE pq_stmt FROM @pq_ddl;
EXECUTE pq_stmt;
DEALLOCATE PREPARE pq_stmt;
