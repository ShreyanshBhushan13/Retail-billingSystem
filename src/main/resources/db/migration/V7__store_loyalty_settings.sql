ALTER TABLE tbl_store_settings
    ADD COLUMN loyalty_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN loyalty_earn_percent DOUBLE NOT NULL DEFAULT 1.0,
    ADD COLUMN loyalty_point_value DOUBLE NOT NULL DEFAULT 1.0,
    ADD COLUMN loyalty_min_order_amount DOUBLE NOT NULL DEFAULT 0.0,
    ADD COLUMN loyalty_valid_until DATE NULL;
