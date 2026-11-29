-- Preserve published V12. Manual evidence uses the same durable post-commit retention recovery as email.
ALTER TABLE level2_manual_report_file ADD COLUMN attached_confirmed_at TIMESTAMP(6) NULL;
