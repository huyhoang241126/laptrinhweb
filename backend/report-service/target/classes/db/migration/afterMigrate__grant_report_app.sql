-- Cấp quyền DML tối thiểu cho tài khoản ứng dụng report_app (B7 & H8.6)
GRANT SELECT, INSERT, UPDATE, DELETE ON report_db.fact_order TO 'report_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON report_db.fact_order_item TO 'report_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON report_db.fact_payment TO 'report_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON report_db.fact_cogs TO 'report_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON report_db.processed_event TO 'report_app'@'%';

-- Riêng audit_log: CHỈ cấp SELECT và INSERT (bất biến, không UPDATE/DELETE)
GRANT SELECT, INSERT ON report_db.audit_log TO 'report_app'@'%';
