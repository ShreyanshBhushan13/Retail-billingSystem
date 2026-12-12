ALTER TABLE tbl_items
    ADD COLUMN hsn_code VARCHAR(16) NULL;

ALTER TABLE tbl_order_items
    ADD COLUMN hsn_code VARCHAR(16) NULL;

CREATE TABLE tbl_cash_shifts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    shift_id VARCHAR(64) NOT NULL UNIQUE,
    store_id VARCHAR(64) NOT NULL,
    cashier_email VARCHAR(190) NOT NULL,
    cashier_name VARCHAR(120) NULL,
    status VARCHAR(20) NOT NULL,
    opening_cash DOUBLE NOT NULL DEFAULT 0.0,
    expected_cash DOUBLE NULL,
    actual_cash DOUBLE NULL,
    variance DOUBLE NULL,
    cash_sales DOUBLE NOT NULL DEFAULT 0.0,
    upi_sales DOUBLE NOT NULL DEFAULT 0.0,
    cash_refunds DOUBLE NOT NULL DEFAULT 0.0,
    order_count INT NOT NULL DEFAULT 0,
    notes VARCHAR(500) NULL,
    ai_watchdog_note VARCHAR(500) NULL,
    opened_at DATETIME NOT NULL,
    closed_at DATETIME NULL,
    INDEX idx_cash_shifts_store_opened (store_id, opened_at)
);
