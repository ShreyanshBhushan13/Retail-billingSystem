CREATE TABLE tbl_stock_transfers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    transfer_number VARCHAR(40) NOT NULL,
    source_store_id VARCHAR(64) NOT NULL,
    destination_store_id VARCHAR(64) NOT NULL,
    source_store_code VARCHAR(32) NOT NULL,
    source_shop_name VARCHAR(120) NOT NULL,
    destination_store_code VARCHAR(32) NOT NULL,
    destination_shop_name VARCHAR(120) NOT NULL,
    status VARCHAR(24) NOT NULL,
    requested_by VARCHAR(190),
    approved_by VARCHAR(190),
    dispatched_by VARCHAR(190),
    last_received_by VARCHAR(190),
    notes VARCHAR(500),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NULL DEFAULT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_stock_transfer_number UNIQUE (transfer_number),
    KEY idx_transfer_source_status (source_store_id, status),
    KEY idx_transfer_destination_status (destination_store_id, status)
);

CREATE TABLE tbl_stock_transfer_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    transfer_id BIGINT NOT NULL,
    source_item_id VARCHAR(64) NOT NULL,
    source_item_name VARCHAR(190) NOT NULL,
    sku VARCHAR(120),
    requested_quantity INT NOT NULL,
    destination_item_id VARCHAR(64),
    dispatched_quantity INT NOT NULL DEFAULT 0,
    received_quantity INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_transfer_line_parent (transfer_id),
    CONSTRAINT fk_transfer_line_parent FOREIGN KEY (transfer_id)
        REFERENCES tbl_stock_transfers (id) ON DELETE CASCADE
);

CREATE TABLE tbl_stock_transfer_lots (
    id BIGINT NOT NULL AUTO_INCREMENT,
    transfer_line_id BIGINT NOT NULL,
    batch_number VARCHAR(64),
    expiry_date DATE,
    unit_cost DECIMAL(12,2),
    dispatched_quantity INT NOT NULL,
    received_quantity INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_transfer_lot_line (transfer_line_id),
    CONSTRAINT fk_transfer_lot_line FOREIGN KEY (transfer_line_id)
        REFERENCES tbl_stock_transfer_lines (id) ON DELETE CASCADE
);

