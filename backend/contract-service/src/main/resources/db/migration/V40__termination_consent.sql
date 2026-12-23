-- #850, D137: ending a contract needs an emailed code. V38 and V39 belong to pull requests merged before this one.
ALTER TABLE signature_otp DROP CHECK chk_signature_otp_action;
ALTER TABLE signature_otp
    ADD CONSTRAINT chk_signature_otp_action CHECK (action_type IN ('SIGN_CONTRACT', 'CANCEL_ACTIVATION',
        'CONCEDE_DISPUTE', 'SETTLE_DISPUTE', 'CONFIRM_MUTUAL_TERMINATION', 'TERMINATE_FOR_BREACH'));

-- What the code confirms beyond the contract: the proposal of a mutual termination, or the fault decision
-- (attributionDecisionId) of a termination for breach. The code is useless for any other one.
CREATE TABLE termination_otp (
    otp_id     CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    basis_id   VARCHAR(36) NOT NULL,
    PRIMARY KEY (otp_id),
    CONSTRAINT fk_termination_otp_otp FOREIGN KEY (otp_id) REFERENCES signature_otp (otp_id)
);
