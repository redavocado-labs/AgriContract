-- Apply after Flyway as a provisioning administrator. Replace the account name and host if
-- the deployment uses a different inspection runtime principal; do not grant UPDATE or DELETE
-- on the append-only action history.
GRANT SELECT, INSERT, UPDATE ON inspection_db.dead_letter TO 'inspection_runtime'@'%';
GRANT SELECT, INSERT ON inspection_db.dead_letter_action TO 'inspection_runtime'@'%';
GRANT SELECT, INSERT, UPDATE ON inspection_db.dead_letter_command TO 'inspection_runtime'@'%';
GRANT SELECT, INSERT, UPDATE ON inspection_db.dead_letter_proposer_mutex TO 'inspection_runtime'@'%';
