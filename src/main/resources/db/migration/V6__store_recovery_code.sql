-- Add per-store hashed recovery code column for offline Store Admin password recovery
SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings' AND COLUMN_NAME = 'recovery_code_hash') = 0,
    'ALTER TABLE tbl_store_settings ADD COLUMN recovery_code_hash VARCHAR(255) NULL',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
