# ia.md — Sitemap, routes and APIs

Routes follow the current `src/App.tsx`. **New** routes are marked ★. API sources: `golden-flow-api.yaml` and `supplementary-services-api.yaml` (PR #830). Latest business decisions: 01/12/2026. Visual version: page 2 of the canvas (it uses Vietnamese route names for illustration; **this file is authoritative**).

API status:

- **live**: in the yaml, backend implemented.
- **planned**: `x-implementation: planned`, backend not built. FE uses an MSW handler tagged `TODO(api)`.
- **not coded**: in the yaml, but the 10/11 code scan found no backend implementation. Verify before relying on it.
- **no API**: business decision made, not in the yaml yet. FE only shows a "Sắp có" (Coming soon) menu item.

## 1. Shell per route group

| Group | Who | Shell |
|---|---|---|
| `/`, `/listings*`, `/prices`, `/escrow`, `/how-it-works`, `/reputation/:userId`, `/login`, `/register` | Everyone | `PublicShell` |
| `/workspace`, `/contracts*`, `/seller/*`, `/account`, `/onboarding` | Buyer, seller | `AppShell` (light) |
| `/inspections*` | Inspector | `AppShell` (light, single column, phone first) |
| `/operations*`, `/disputes*`, `/admin/*` | Operator, Arbitrator, Admin | `AppShell` (dark menu) |

Menu items per role live in `src/routes/layouts/app-nav.ts`.

## 2. Public

| Route | Page | API |
|---|---|---|
| `/` | Home | `getPlatformStats`, `listPriceOverview`, `suggestListings` planned |
| `/listings` ★ (replaces `/listing`, keep a redirect) | Marketplace · S-01 | `searchListings`, `suggestListings`, `listProvinces`, `listSavedListings`, `saveListing`, `unsaveListing` live |
| `/listings/:id` | Listing detail · S-02 | `getListing`, `getPublicUser`, `getPublicReputationSummary` live · `getPriceHistory` planned · `getPriceQuote` not coded |
| `/prices` | Reference prices | `listPriceOverview`, `getPriceHistory` planned · `listPriceItems` not coded |
| `/reputation/:userId` | Seller reputation | `getPublicUser`, `getPublicReputationSummary` live |
| `/escrow`, `/how-it-works` | Explainers | static |
| `/login`, `/register`, `/forgot-password` | Auth (Keycloak) | `registerUser`, `requestEmailVerification`, `confirmEmailVerification` live |
| `/terms` ★ | Terms of use | no API (versioned acceptance record, decision §1) |

## 3. Buyer and seller

| Route | Page | API |
|---|---|---|
| `/workspace` (currently points at `AccountPage`) | To-do · S-03 | `listMyContractTasks`, `getMyEligibility`, `getMyEscrowSummary` planned |
| `/contracts?status=&q=&page=` | Contract list | `listContracts`, `exportMyContracts` live |
| `/contracts/new?listingId=` | Send offer (uses `QuotePanel`) | `quoteContractTerms` planned · `createContract` live |
| `/contracts/:id` | Contract overview · S-04 | `getContract`, `getContractEscrow` live |
| `/contracts/:id/sign` ★ | Review and sign | `previewContractDocument`, `initiateSign`, `verifyOtpAndSign`, `updateContractTerms`, `withdrawOffer` live |
| `/contracts/:id/milestones/:milestoneId` | One milestone · S-05 | `getMilestoneDetail`, `recordSellerWeighed`, `recordBuyerReceipt`, `confirmMilestoneClean`, `flagMilestoneIssue`, `respondToMilestoneFlag`, `uploadMilestoneEvidence`, `readMilestoneEvidence`, `propose/acceptMilestonePriceAdjustment` live |
| `/contracts/:id/milestones/:milestoneId/force-majeure` ★ | Claim force majeure | `claimForceMajeure` live |
| `/contracts/:id/milestones/:milestoneId/dispute` ★ | Concede or settle | `initiate/verifyDisputeConcession`, `initiate/verify/withdrawDisputeSettlement` live |
| `/contracts/:id/money` ★ | Money tab (tab `money` on `/contracts/:id`) | `getContractEscrow` live |
| `/contracts/:id/files` ★ | Files tab | `listContractFiles` planned · `listContractDocuments`, `getContractDocument` live |
| `/contracts/:id/history` ★ | History tab | `listContractTimeline`, `listContractTermsRevisions` planned · `getContractAuditTrail`, `verifyContractAuditTrail` live |
| `/contracts/:id/breaches` ★ | Breaches tab | `reportBreachCase`, `getBreachCase`, `contestBreachDecision*` live |
| `/contracts/:id/termination` ★ | Terminate or replace | `propose/confirmMutualTermination`, `propose/confirmMutualReplacement`, `executeTermination`, `initiate/verify/withdrawActivationCancel` live |
| `/workspace/calendar` ★ | Delivery calendar | `listMyMilestones` planned |
| `/workspace/disputes` ★ | My disputes | `listMyDisputes` planned |
| `/workspace/money` ★ | Money and escrow | `getMyEscrowSummary`, `listMyEscrowEntries`, `exportEscrowStatement` live · `getMyBankAccount` planned |
| `/workspace/files` ★ | Documents | `listMyFiles` planned |
| `/workspace/saved` ★ (buyer) | Saved listings | `listSavedListings`, `saveListing`, `unsaveListing` live |
| `/account` (4 tabs: profile, KYC, reputation, notifications) | Account | `getMyProfile` live · the rest planned |
| `/onboarding` | Organisation | no API for invitations, permission scopes, signing authority (decisions §3, §6, §7) |
| `/workspace/rfq` ★ (buyer) | Requests for quotation | no API (decisions §1, §2) |
| `/workspace/messages` ★ | Buyer–seller messaging | no API, no owning service yet |

### Seller inventory

| Route | Page | API |
|---|---|---|
| `/seller/plots` | Plot list · S-06 | `listMyPlots`, `previewPlotImport` live |
| `/seller/plots/new` ★ | Add plot (KML or pin) | `registerPlot` live |
| `/seller/plots/:id` ★ | One plot · S-07 | `getMyPlot` planned · `updatePlot`, `deletePlot`, `uploadCadastralExtract`, `submitFieldPhoto`, `listMyPlotFiles`, `downloadMyPlotFile` live · three-layer EUDR no API |
| `/seller/products` ★ | Products | `createProduct` live · `listMyProducts`, `updateProduct`, `archiveProduct`, `uploadProductImage` planned |
| `/seller/listings` | Listings | `listSellerListings`, `createListing`, `closeListing`, `reopenListing`, `listMyCategoryProposals` live · `updateListing` not coded |
| `/seller/listings/:id` ★ | One listing | same as above |

## 4. Inspection

| Route | Page | API |
|---|---|---|
| `/inspections` | Assignments · S-09 | `listMyInspectionAssignments` live · `declineInspectionAssignment` planned (⚠ business rule not final) |
| `/inspections/:contractId/:milestoneId` | Submit report | `uploadInspectionReportFile` live · `submitInspectionReport` not coded · `getMyInspectionReport` planned |

## 5. Internal

| Route | Role | API |
|---|---|---|
| `/operations` ★ | Operator | Today's queues (S-08), counts from the queues below |
| `/operations/kyc` | Operator | `listPendingUsers`, `getKycProfile`, `verifyUser`, `rejectUser` live · KYC documents planned |
| `/operations/plot-reviews(/:reviewId)` | Operator | `listPlotReviews`, `getPlotReview`, `decidePlotReview` live |
| `/operations/listings` ★, `/operations/categories` ★ | Operator | `searchListingsForStaff`, `suspendListing`, `unsuspendListing`, `listCategoriesForReview`, `approveCategory`, `rejectCategory`, `assignCategoryCommodity`, `renameCategory`, `archiveCategory`, `unarchiveCategory` live |
| `/operations/contracts/:id` ★ | Operator | `searchContractsForStaff`, `getContractForStaff` planned |
| `/operations/milestone-funding`, `/operations/remedy` | Operator | `listMilestoneFundingFailures`, `retryMilestoneFunding`, `retryDepositLock`, `retryRemedyLegs`, `listFailedMoneyLegs` live |
| `/operations/level2` | Operator | Level 2: not coded |
| `/operations/inspectors` ★ | Operator | `searchAccounts`, `setInspectorLicence` live |
| `/operations/reputation` | Operator | `listActiveReputationLocks`, `listElevatedRiskPairs` live · lock proposals not coded |
| `/disputes(/:breachCaseId)`, `/disputes/force-majeure`, `/disputes/reputation-actions` | Arbitrator | `listBreachCasesForArbitration`, `reviewBreachCase`, `resolveBreachCase`, `listForceMajeureClaimsForArbitration`, `resolveForceMajeure` live · lock approvals not coded |
| `/admin/audit`, `/admin/analytics`, `/admin/level2-organisations` | Admin | `listAuditRecordsForAdmin`, `verifyGlobalAuditChain` live · analytics and Level 2 not coded |
| `/admin/staff` ★ | Admin | `searchAccounts`, `createStaffAccount`, `lockStaffAccount`, `unlockStaffAccount` live |
| `/admin/security` ★ | Admin | `getSystemLockStatus` live |
