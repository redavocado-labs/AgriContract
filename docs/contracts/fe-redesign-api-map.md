# FE redesign: which API each screen uses

For whoever redesigns the frontend. The contracts are the source of truth; this file only maps screens to them.

- `x-implementation: planned` on an operation, parameter or field means the backend does not have it yet. Build the
  screen against a mock, keep the field optional, and hide the block when the field is absent. Never invent a value.
- Money, deadlines and permissions come from the server. The client never multiplies money or derives a deadline.
- One primary action per screen, at the top. Signing is a dialog. UUIDs are never shown as the name of something.
- A contract without `signedContentHash` in the body is a legacy row: read only, hidden by default, no actions.
- Planned parameters are ignored by today's backend: do not show a search box as working until it is.
- Files: fetch the bytes with the token, show JPG/PNG/PDF from a blob URL in one shared preview dialog with a Download
  button; revoke the URL on close. `PROCESSING` shows "scanning" and no open button, `FAILED` shows the reason.

| Screen | Read | Act |
|---|---|---|
| Home `/workspace` | `listMyContractTasks`*, `listMyNotifications`* | open the task |
| Register, account | `getMyProfile`, `listMyKycDocuments`* | `registerUser` (`taxCode`*, `businessType`*), `updateMyProfile`*, `uploadMyKycDocument`*, `deleteMyKycDocument`*, `resubmitMyKyc`* |
| Marketplace | `searchListings` (`q`*, `province`*, `coffeeType`*, `sort`*) | open |
| Listing detail | `getListing`, `getPublicReputationSummary`, `getPriceQuote`, `searchListings?sellerId`* | create offer |
| Reputation | `getPublicReputationSummary` (`flagOutcome` exists today and must be shown; `stats`*, `monthly`*, `recentEvents`*), `getPublicUser` (`memberSince`*) | none |
| My contracts | `listContracts` (`q`*, `needsMySignature`*, `sort`*) | open |
| Contract detail | `getContract` (`signedBy`*, `amounts`*, names*), `getContractEscrow`*, `listContractTermsRevisions`*, audit trail | sign (dialog), one action by state; terminate, replace and withdraw under "more" |
| Milestone | `getMilestoneDetail` | unchanged |
| My products and listings | `listMyProducts`*, `listSellerListings` | `createProduct`, `updateProduct`*, `createListing` (3 steps), `updateListing`, `closeListing`* |
| My plots | `listMyPlots` (`q`*, `geoRiskLevel`*) | `registerPlot`, `updatePlot`, `deletePlot`, `uploadCadastralExtract`, `submitFieldPhoto` |
| My category proposals | `listApprovedCategories`, `listMyCategoryProposals`* | `proposeCategory` |
| OPERATOR KYC | `listPendingUsers` (`q`*, `role`*, `sort`*), `getKycProfile`, `listKycDocumentsForReview`*, `downloadKycDocument`* | `verifyUser`, `rejectUser` |
| OPERATOR categories | `listCategoriesForReview`* | `approveCategory`, `rejectCategory`, `assignCategoryCommodity`, `renameCategory`*, `archiveCategory`* |
| OPERATOR money | `listFailedMoneyLegs`*, milestone funding failures | existing retry commands |
| OPERATOR reputation | `listReputationActions`, active locks (`breachReasonCode`*), names by `getPublicUser` or `searchAccounts`* | propose |
| ARBITRATOR disputes | `listBreachCasesForArbitration` (`q`*, `breachReasonCode`*, `sort`*, `resolvedByMe`*, `context`*), `getPublicReputationSummary` of both parties | review, resolve |
| INSPECTOR | `listMyInspectionAssignments` (`goods`*), `getMyInspectionReport`* | upload, submit |
| Prices | `getPriceQuote`, `listPriceItems`, `getPriceHistory`* | OPERATOR `recordManualPrice` |
| ADMIN audit | `listAuditRecordsForAdmin` (`contractId`*, `eventType`*, `from`*, `to`*) | none |
| ADMIN accounts | `searchAccounts`* | `assignUserRole` |

## Files

| File | Upload | List | Open / download |
|---|---|---|---|
| KYC, own | `uploadMyKycDocument`* | `listMyKycDocuments`* | `downloadMyKycDocument`* |
| KYC, OPERATOR | none | `listKycDocumentsForReview`* | `downloadKycDocument`* |
| Milestone evidence | `uploadMilestoneEvidence` | `getMilestoneDetail` | `readMilestoneEvidence` |
| Contract PDF | none | `listContractDocuments` (#235) | `previewContractDocument`, `getContractDocument` (#235) |
| All files of a contract | none | `listContractFiles`* | by kind |
| Inspection report | `uploadInspectionReportFile` | `getMyInspectionReport`* | `readInspectionReportFile`* |
| Level 2 report | `uploadLevel2ManualReportFile` | `listPendingLevel2Reports` | `downloadLevel2ReportFile`* |
| Plot files | `uploadCadastralExtract`, `submitFieldPhoto` | `listMyPlotFiles`* | `downloadMyPlotFile`*, OPERATOR `downloadPlotReviewFile`* |
| Product image | `uploadProductImage`* | in the product | `getProductImage`* |
| Escrow statement | none | none | `exportEscrowStatement` (CSV today, PDF #793) |

`*` = planned. #235 operations are in the contract but not implemented yet.

## Added by the page specs (`fe-redesign-page-specs.md`)

| Need | API |
|---|---|
| Whose turn, which buttons | `getContract` and `getMilestoneDetail`: `nextStep`*, `availableActions`* |
| What a choice pays | `getMilestoneDetail`: `outcomePreview`* |
| Try terms before sending | `quoteContractTerms`* |
| Money across contracts | `getMyEscrowSummary`* |
| Arbitrator reads the contract | `getContractForArbitration`* |
| Price against the market, filter counts | `searchListings`: `referencePrice`*, `facets`* |
| One plot with its shape | `getMyPlot`* |
| Call the other party | `getCounterpartyContact`* (not decided) |
