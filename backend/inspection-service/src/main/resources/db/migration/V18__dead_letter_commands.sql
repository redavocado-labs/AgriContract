CREATE TABLE dead_letter_command (
    command_id CHAR(36) NOT NULL PRIMARY KEY,
    dead_letter_id CHAR(36) NOT NULL,
    actor_id CHAR(36) NOT NULL,
    operation VARCHAR(16) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    approved BOOLEAN NULL,
    result_json LONGTEXT NULL
);
CREATE TABLE dead_letter_proposer_mutex (user_id CHAR(36) NOT NULL PRIMARY KEY);
