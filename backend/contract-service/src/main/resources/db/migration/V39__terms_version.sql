-- #909: which version of the terms a contract carries, sent in contract.terms_revised. 1 at creation, plus one for every
-- terms change. Contracts stored before this start at 1: their earlier changes were not counted. Additive.
ALTER TABLE contracts
    ADD COLUMN terms_version INT NOT NULL DEFAULT 1,
    ADD CONSTRAINT chk_contracts_terms_version CHECK (terms_version >= 1);
