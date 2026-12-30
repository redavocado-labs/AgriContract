/** Injection tokens (strings, so no emitted type metadata is needed). */
export const CONFIG = 'ANALYTICS_CONFIG';
export const LOGGER = 'ANALYTICS_LOGGER';
export const CONTRACT_DIMENSION = 'ANALYTICS_CONTRACT_DIMENSION';
export const MILESTONE_FACTS = 'ANALYTICS_MILESTONE_FACTS';
export const CONTRACT_OUTCOME_FACTS = 'ANALYTICS_CONTRACT_OUTCOME_FACTS';
/** The list of ProjectionHandler registered with the ingestion runtime. */
export const PROJECTIONS = 'ANALYTICS_PROJECTIONS';
/** ReportReader of the UC53 reports. */
export const REPORT_READER = 'ANALYTICS_REPORT_READER';
/** () => DeadLetters of this service, undefined while it starts. */
export const DEAD_LETTERS = 'ANALYTICS_DEAD_LETTERS';
