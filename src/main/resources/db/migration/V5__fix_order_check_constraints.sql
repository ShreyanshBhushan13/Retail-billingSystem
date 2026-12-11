-- Remove outdated Hibernate-generated CHECK constraints on tbl_orders (e.g., status without 'REFUNDED')
SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
     WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_orders'
       AND CONSTRAINT_TYPE = 'CHECK' AND CONSTRAINT_NAME = 'tbl_orders_chk_1') > 0,
    'ALTER TABLE tbl_orders DROP CHECK tbl_orders_chk_1',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
     WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_orders'
       AND CONSTRAINT_TYPE = 'CHECK' AND CONSTRAINT_NAME = 'tbl_orders_chk_2') > 0,
    'ALTER TABLE tbl_orders DROP CHECK tbl_orders_chk_2',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @chk_name = (
    SELECT tc.CONSTRAINT_NAME
    FROM information_schema.TABLE_CONSTRAINTS tc
    JOIN information_schema.CHECK_CONSTRAINTS cc
      ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME
    WHERE tc.CONSTRAINT_SCHEMA = DATABASE()
      AND tc.TABLE_NAME = 'tbl_orders'
      AND tc.CONSTRAINT_TYPE = 'CHECK'
      AND cc.CHECK_CLAUSE LIKE '%PENDING%'
      AND cc.CHECK_CLAUSE NOT LIKE '%REFUNDED%'
    LIMIT 1
);
SET @sql = IF(@chk_name IS NOT NULL, CONCAT('ALTER TABLE tbl_orders DROP CHECK `', @chk_name, '`'), 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
