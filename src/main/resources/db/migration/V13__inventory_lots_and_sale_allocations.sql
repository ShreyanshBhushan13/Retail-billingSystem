CREATE TABLE tbl_inventory_lots (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    store_id VARCHAR(64) NOT NULL,
    item_id VARCHAR(64) NOT NULL,
    batch_number VARCHAR(64) NULL,
    expiry_date DATE NULL,
    quantity INT NOT NULL DEFAULT 0,
    unit_cost DECIMAL(12,2) NULL,
    reference VARCHAR(96) NULL,
    received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_inventory_lot_store_item_expiry (store_id, item_id, expiry_date, id)
);

CREATE TABLE tbl_order_item_lot_allocations (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_item_id BIGINT NOT NULL,
    inventory_lot_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    INDEX idx_order_lot_allocation_order_item (order_item_id)
);

ALTER TABLE tbl_stock_movements ADD COLUMN inventory_lot_id BIGINT NULL;
ALTER TABLE tbl_stock_movements ADD COLUMN inventory_lot_batch VARCHAR(64) NULL;

INSERT INTO tbl_inventory_lots (store_id, item_id, batch_number, expiry_date, quantity, unit_cost, reference)
SELECT COALESCE(store_id, 'store-default'), item_id, batch_number, expiry_date, stock_quantity, purchase_cost, 'MIGRATION_OPENING_STOCK'
FROM tbl_items
WHERE stock_quantity > 0;

ALTER TABLE tbl_orders ADD COLUMN client_order_ref VARCHAR(64) NULL;
CREATE UNIQUE INDEX uk_orders_store_client_ref ON tbl_orders (store_id, client_order_ref);
