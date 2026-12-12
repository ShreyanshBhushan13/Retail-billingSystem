ALTER TABLE tbl_items
    ADD COLUMN batch_number VARCHAR(64) NULL,
    ADD COLUMN expiry_date DATE NULL,
    ADD COLUMN base_unit VARCHAR(24) NULL,
    ADD COLUMN pack_unit VARCHAR(24) NULL,
    ADD COLUMN units_per_pack INT NOT NULL DEFAULT 1;

ALTER TABLE tbl_order_items
    ADD COLUMN unit_label VARCHAR(24) NULL,
    ADD COLUMN pack_multiplier INT NOT NULL DEFAULT 1;
