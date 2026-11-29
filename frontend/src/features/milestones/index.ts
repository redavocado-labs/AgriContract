export {
  approveComputedResolution,
  getMilestoneDetail,
  listFailedMilestoneFundings,
  reviewBreachCase,
  type BreachCase,
  type FailedFundingItem,
} from "./api/milestones"
export { MilestoneDeltas } from "./components/delta-rows"
export { EvidenceGallery } from "./components/milestone-parts"
export { displayKg } from "./lib/milestone-consent"
export {
  breachStatusLabel,
  fundingFailureReasonLabel,
  issueTypeLabel,
} from "./lib/presentation"
