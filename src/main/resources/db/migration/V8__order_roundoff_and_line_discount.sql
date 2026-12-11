ALTER TABLE tbl_orders
    ADD COLUMN round_off_amount DOUBLE NULL;

ALTER TABLE tbl_order_items
    ADD COLUMN line_discount_amount DOUBLE NULL;
