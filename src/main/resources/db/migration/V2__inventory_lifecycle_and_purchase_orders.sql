-- Existing installations are baselined at v1. Add lifecycle columns only when
-- their legacy tables exist and those columns are absent. Fresh installs let
-- Hibernate create the core category/item tables after this migration.
SET @migration_sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_category') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_category' AND COLUMN_NAME = 'archived') = 0,
    'ALTER TABLE tbl_category ADD COLUMN archived BOOLEAN DEFAULT FALSE',
    'SELECT 1'
);
PREPARE migration_statement FROM @migration_sql;
EXECUTE migration_statement;
DEALLOCATE PREPARE migration_statement;

SET @migration_sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_items') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_items' AND COLUMN_NAME = 'archived') = 0,
    'ALTER TABLE tbl_items ADD COLUMN archived BOOLEAN DEFAULT FALSE',
    'SELECT 1'
);
PREPARE migration_statement FROM @migration_sql;
EXECUTE migration_statement;
DEALLOCATE PREPARE migration_statement;

SET @migration_sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_items') = 1
    AND (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_items' AND COLUMN_NAME = 'archived_by_category') = 0,
    'ALTER TABLE tbl_items ADD COLUMN archived_by_category BOOLEAN DEFAULT FALSE',
    'SELECT 1'
);
PREPARE migration_statement FROM @migration_sql;
EXECUTE migration_statement;
DEALLOCATE PREPARE migration_statement;

CREATE TABLE IF NOT EXISTS tbl_stock_movements (
    id BIGINT NOT NULL AUTO_INCREMENT,
    item_id VARCHAR(255) NOT NULL,
    item_name VARCHAR(255) NOT NULL,
    movement_type VARCHAR(255) NOT NULL,
    quantity_delta INT NOT NULL,
    quantity_before INT NOT NULL,
    quantity_after INT NOT NULL,
    reference VARCHAR(255),
    created_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    KEY idx_stock_movement_item_created (item_id, created_at),
    KEY idx_stock_movement_created (created_at)
);

CREATE TABLE IF NOT EXISTS tbl_purchase_orders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_number VARCHAR(255) NOT NULL,
    supplier_name VARCHAR(255),
    status VARCHAR(255) NOT NULL,
    estimated_total DECIMAL(19,2),
    created_at DATETIME,
    updated_at DATETIME,
    PRIMARY KEY (id),
    UNIQUE KEY uk_purchase_order_number (order_number)
);

CREATE TABLE IF NOT EXISTS tbl_purchase_order_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    item_id VARCHAR(255),
    item_name VARCHAR(255),
    sku VARCHAR(255),
    quantity INT,
    unit_cost DECIMAL(19,2),
    line_total DECIMAL(19,2),
    purchase_order_id BIGINT,
    PRIMARY KEY (id),
    KEY idx_purchase_order_line_order (purchase_order_id)
);
