-- Multi-store schema migration: backfills existing single-store data to 'store-default'
-- and scopes SKU, customer phone, and promo code uniqueness by store_id.

-- 1. Ensure tbl_store_settings supports multiple stores (auto_increment id, store_id, store_code, shop_type)
SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings' AND COLUMN_NAME = 'id' AND EXTRA NOT LIKE '%auto_increment%') = 1,
    'ALTER TABLE tbl_store_settings MODIFY COLUMN id BIGINT NOT NULL AUTO_INCREMENT',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings' AND COLUMN_NAME = 'store_id') = 0,
    'ALTER TABLE tbl_store_settings ADD COLUMN store_id VARCHAR(64) NOT NULL DEFAULT ''store-default''',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings' AND COLUMN_NAME = 'store_code') = 0,
    'ALTER TABLE tbl_store_settings ADD COLUMN store_code VARCHAR(32) NOT NULL DEFAULT ''RETAIL-01''',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings' AND COLUMN_NAME = 'shop_type') = 0,
    'ALTER TABLE tbl_store_settings ADD COLUMN shop_type VARCHAR(40) NOT NULL DEFAULT ''GENERAL''',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings') = 1
    AND (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings' AND INDEX_NAME = 'uk_store_settings_store_id') = 0,
    'ALTER TABLE tbl_store_settings ADD UNIQUE KEY uk_store_settings_store_id (store_id)',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings') = 1
    AND (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_store_settings' AND INDEX_NAME = 'uk_store_settings_store_code') = 0,
    'ALTER TABLE tbl_store_settings ADD UNIQUE KEY uk_store_settings_store_code (store_code)',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. Add store_id column to all store-owned tables if they already exist
SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_users') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_users' AND COLUMN_NAME = 'store_id') = 0,
    'ALTER TABLE tbl_users ADD COLUMN store_id VARCHAR(64) NOT NULL DEFAULT ''store-default''',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_category') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_category' AND COLUMN_NAME = 'store_id') = 0,
    'ALTER TABLE tbl_category ADD COLUMN store_id VARCHAR(64) NOT NULL DEFAULT ''store-default''',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_items') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_items' AND COLUMN_NAME = 'store_id') = 0,
    'ALTER TABLE tbl_items ADD COLUMN store_id VARCHAR(64) NOT NULL DEFAULT ''store-default''',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_orders') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_orders' AND COLUMN_NAME = 'store_id') = 0,
    'ALTER TABLE tbl_orders ADD COLUMN store_id VARCHAR(64) NOT NULL DEFAULT ''store-default''',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_customers') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_customers' AND COLUMN_NAME = 'store_id') = 0,
    'ALTER TABLE tbl_customers ADD COLUMN store_id VARCHAR(64) NOT NULL DEFAULT ''store-default''',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_promo_codes') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_promo_codes' AND COLUMN_NAME = 'store_id') = 0,
    'ALTER TABLE tbl_promo_codes ADD COLUMN store_id VARCHAR(64) NOT NULL DEFAULT ''store-default''',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_audit_logs') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_audit_logs' AND COLUMN_NAME = 'store_id') = 0,
    'ALTER TABLE tbl_audit_logs ADD COLUMN store_id VARCHAR(64) NOT NULL DEFAULT ''store-default''',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_stock_movements') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_stock_movements' AND COLUMN_NAME = 'store_id') = 0,
    'ALTER TABLE tbl_stock_movements ADD COLUMN store_id VARCHAR(64) NOT NULL DEFAULT ''store-default''',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_purchase_orders') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_purchase_orders' AND COLUMN_NAME = 'store_id') = 0,
    'ALTER TABLE tbl_purchase_orders ADD COLUMN store_id VARCHAR(64) NOT NULL DEFAULT ''store-default''',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3. Drop legacy single-column unique indexes on sku / phone_number / code and replace with per-store composite uniqueness
SET @old_idx = (
    SELECT s.INDEX_NAME FROM information_schema.STATISTICS s
    WHERE s.TABLE_SCHEMA = DATABASE() AND s.TABLE_NAME = 'tbl_items'
      AND s.COLUMN_NAME = 'sku' AND s.NON_UNIQUE = 0 AND s.INDEX_NAME <> 'PRIMARY'
      AND s.INDEX_NAME <> 'uk_item_store_sku'
    GROUP BY s.INDEX_NAME HAVING COUNT(*) = 1 LIMIT 1
);
SET @sql = IF(@old_idx IS NOT NULL, CONCAT('ALTER TABLE tbl_items DROP INDEX `', @old_idx, '`'), 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_items') = 1
    AND (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_items' AND INDEX_NAME = 'uk_item_store_sku') = 0,
    'ALTER TABLE tbl_items ADD UNIQUE KEY uk_item_store_sku (store_id, sku)',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @old_idx = (
    SELECT s.INDEX_NAME FROM information_schema.STATISTICS s
    WHERE s.TABLE_SCHEMA = DATABASE() AND s.TABLE_NAME = 'tbl_customers'
      AND s.COLUMN_NAME = 'phone_number' AND s.NON_UNIQUE = 0 AND s.INDEX_NAME <> 'PRIMARY'
      AND s.INDEX_NAME <> 'uk_customer_store_phone'
    GROUP BY s.INDEX_NAME HAVING COUNT(*) = 1 LIMIT 1
);
SET @sql = IF(@old_idx IS NOT NULL, CONCAT('ALTER TABLE tbl_customers DROP INDEX `', @old_idx, '`'), 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_customers') = 1
    AND (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_customers' AND INDEX_NAME = 'uk_customer_store_phone') = 0,
    'ALTER TABLE tbl_customers ADD UNIQUE KEY uk_customer_store_phone (store_id, phone_number)',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @old_idx = (
    SELECT s.INDEX_NAME FROM information_schema.STATISTICS s
    WHERE s.TABLE_SCHEMA = DATABASE() AND s.TABLE_NAME = 'tbl_promo_codes'
      AND s.COLUMN_NAME = 'code' AND s.NON_UNIQUE = 0 AND s.INDEX_NAME <> 'PRIMARY'
      AND s.INDEX_NAME <> 'uk_promo_store_code'
    GROUP BY s.INDEX_NAME HAVING COUNT(*) = 1 LIMIT 1
);
SET @sql = IF(@old_idx IS NOT NULL, CONCAT('ALTER TABLE tbl_promo_codes DROP INDEX `', @old_idx, '`'), 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_promo_codes') = 1
    AND (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_promo_codes' AND INDEX_NAME = 'uk_promo_store_code') = 0,
    'ALTER TABLE tbl_promo_codes ADD UNIQUE KEY uk_promo_store_code (store_id, code)',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
