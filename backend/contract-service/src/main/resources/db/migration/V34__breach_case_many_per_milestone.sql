-- #240, D125: a milestone may carry more than one breach case over its life (a delivery case decided with no fault,
-- then a quality dispute; a SHORTFALL case, then a party's LATE_DELIVERY report). The rule "no second case while one
-- is still undecided" is enforced by contract-service under the milestone row lock. V33 is #239's.
CREATE INDEX idx_breach_case_milestone ON breach_case (milestone_id, reported_at);
ALTER TABLE breach_case DROP INDEX uk_breach_case_milestone;
