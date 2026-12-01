export {
  approveComputedResolution,
  getMilestoneDetail,
  listFailedMilestoneFundings,
  listForceMajeureQueue,
  resolveBreachCase,
  retryRemedyLegs,
  reviewBreachCase,
  type BreachCase,
  type FailedFundingItem,
  type ForceMajeureQueueItem,
} from "./api/milestones"
export { MilestoneDeltas } from "./components/delta-rows"
export { EvidenceGallery } from "./components/milestone-parts"
export { displayKg } from "./lib/milestone-consent"
export {
  breachStatusLabel,
  breachStatusVariant,
  fundingFailureReasonLabel,
  issueTypeLabel,
} from "./lib/presentation"
