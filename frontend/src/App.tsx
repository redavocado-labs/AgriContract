import { lazy, Suspense } from "react"
import { BrowserRouter, Navigate, Route, Routes, useLocation } from "react-router-dom"
import { RenderErrorBoundary } from "@/shared/ui/render-error-boundary"

import { isAppPath, PageLoading } from "@/shared/layout"
import { ToastProvider } from "@/shared/ui/toast"
import {
  RequireAuth,
  RequireRole,
} from "@/features/auth/components/auth-guards"
import { APP_ROLES } from "@/shared/auth/auth-store"

const NotFoundPage = lazy(() =>
  import("@/routes/not-found-page").then((module) => ({
    default: module.NotFoundPage,
  }))
)

const NotificationSocketBridge = lazy(() =>
  import("@/features/notifications/components/notification-socket-bridge").then(
    (module) => ({ default: module.NotificationSocketBridge })
  )
)
const RequireOrganizationProfile = lazy(() =>
  import("@/features/organization/components/organization-guards").then(
    (module) => ({ default: module.RequireOrganizationProfile })
  )
)
const HomePage = lazy(() =>
  import("@/routes/home-page").then((module) => ({ default: module.HomePage }))
)
const AuthPage = lazy(() =>
  import("@/routes/auth-page").then((module) => ({ default: module.AuthPage }))
)

const OperationsPage = lazy(() =>
  import("@/routes/operations-page").then((module) => ({ default: module.OperationsPage }))
)
const OperatorKycPage = lazy(() =>
  import("@/routes/operator-kyc-page").then((module) => ({ default: module.OperatorKycPage }))
)
const OperatorLevel2Page = lazy(() =>
  import("@/routes/operator-level2-page").then((module) => ({ default: module.OperatorLevel2Page }))
)
const OperatorMilestoneFundingPage = lazy(() =>
  import("@/routes/operator-milestone-funding-page").then((module) => ({ default: module.OperatorMilestoneFundingPage }))
)
const OperatorReputationPage = lazy(() =>
  import("@/routes/operator-reputation-page").then((module) => ({ default: module.OperatorReputationPage }))
)
const ArbitratorForceMajeurePage = lazy(() =>
  import("@/routes/arbitrator-force-majeure-page").then((module) => ({ default: module.ArbitratorForceMajeurePage }))
)
const ArbitratorReputationPage = lazy(() =>
  import("@/routes/arbitrator-reputation-page").then((module) => ({ default: module.ArbitratorReputationPage }))
)
const AdminLevel2OrganisationsPage = lazy(() =>
  import("@/routes/admin-level2-organisations-page").then((module) => ({ default: module.AdminLevel2OrganisationsPage }))
)
const AdminStaffPage = lazy(() =>
  import("@/routes/admin-staff-page").then((module) => ({ default: module.AdminStaffPage }))
)
const OperatorInspectorsPage = lazy(() =>
  import("@/routes/operator-inspectors-page").then((module) => ({ default: module.OperatorInspectorsPage }))
)
const InspectorReportPage = lazy(() =>
  import("@/routes/inspector-report-page").then((module) => ({ default: module.InspectorReportPage }))
)
const RemedyRetryPage = lazy(() =>
  import("@/routes/remedy-retry-page").then((module) => ({ default: module.RemedyRetryPage }))
)
const PlotReviewsPage = lazy(() =>
  import("@/routes/plot-reviews-page").then((module) => ({ default: module.PlotReviewsPage }))
)
const OperatorManualPricePage = lazy(() =>
  import("@/routes/operator-manual-price-page").then((module) => ({ default: module.OperatorManualPricePage }))
)
const OperatorDeadLettersPage = lazy(() =>
  import("@/routes/operator-dead-letters-page").then((module) => ({ default: module.OperatorDeadLettersPage }))
)
const AdminDeadLettersPage = lazy(() =>
  import("@/routes/admin-dead-letters-page").then((module) => ({ default: module.AdminDeadLettersPage }))
)

const EscrowPage = lazy(() =>
  import("@/routes/escrow-page").then((module) => ({ default: module.EscrowPage }))
)
const TermsPage = lazy(() =>
  import("@/routes/terms-page").then((module) => ({ default: module.TermsPage }))
)
const HowItWorksPage = lazy(() =>
  import("@/routes/how-it-works-page").then((module) => ({ default: module.HowItWorksPage }))
)
const ListingDetailPage = lazy(() =>
  import("@/routes/listing-detail-page").then((module) => ({ default: module.ListingDetailPage }))
)
const MarketplacePage = lazy(() =>
  import("@/routes/marketplace-page").then((module) => ({ default: module.MarketplacePage }))
)
const PricesPage = lazy(() =>
  import("@/routes/prices-page").then((module) => ({ default: module.PricesPage }))
)
const PublicReputationPage = lazy(() =>
  import("@/routes/public-reputation-page").then((module) => ({ default: module.PublicReputationPage }))
)
const AccountPage = lazy(() =>
  import("@/routes/account-page").then((module) => ({ default: module.AccountPage }))
)
const NotificationsPage = lazy(() =>
  import("@/routes/notifications-page").then((module) => ({ default: module.NotificationsPage }))
)
const WorkspacePage = lazy(() =>
  import("@/routes/workspace-page").then((module) => ({ default: module.WorkspacePage }))
)
const MoneyPage = lazy(() =>
  import("@/routes/money-page").then((module) => ({ default: module.MoneyPage }))
)
const RfqsPage = lazy(() =>
  import("@/routes/rfqs-page").then((module) => ({ default: module.RfqsPage }))
)
const RfqNewPage = lazy(() =>
  import("@/routes/rfq-new-page").then((module) => ({ default: module.RfqNewPage }))
)
const RfqDetailPage = lazy(() =>
  import("@/routes/rfq-detail-page").then((module) => ({ default: module.RfqDetailPage }))
)
const SavedListingsPage = lazy(() =>
  import("@/routes/saved-listings-page").then((module) => ({ default: module.SavedListingsPage }))
)
const MessagesPage = lazy(() =>
  import("@/routes/messages-page").then((module) => ({ default: module.MessagesPage }))
)
const OrganizationTeamPage = lazy(() =>
  import("@/routes/organization-team-page").then((module) => ({ default: module.OrganizationTeamPage }))
)
const OperatorOrganizationsPage = lazy(() =>
  import("@/routes/operator-organizations-page").then((module) => ({ default: module.OperatorOrganizationsPage }))
)
const OperatorCategoriesPage = lazy(() =>
  import("@/routes/operator-categories-page").then((module) => ({ default: module.OperatorCategoriesPage }))
)
const OperatorListingsPage = lazy(() =>
  import("@/routes/operator-listings-page").then((module) => ({ default: module.OperatorListingsPage }))
)
const SellerPlotsPage = lazy(() =>
  import("@/routes/seller-plots-page").then((module) => ({ default: module.SellerPlotsPage }))
)
const SellerPlotDetailPage = lazy(() =>
  import("@/routes/seller-plot-detail-page").then((module) => ({ default: module.SellerPlotDetailPage }))
)
const SellerListingsPage = lazy(() =>
  import("@/routes/seller-listings-page").then((module) => ({ default: module.SellerListingsPage }))
)
const SellerListingNewPage = lazy(() =>
  import("@/routes/seller-listing-new-page").then((module) => ({ default: module.SellerListingNewPage }))
)
const OrganizationOnboardingPage = lazy(() =>
  import("@/routes/organization-onboarding-page").then((module) => ({ default: module.OrganizationOnboardingPage }))
)
const ContractsPage = lazy(() =>
  import("@/routes/contracts-page").then((module) => ({ default: module.ContractsPage }))
)
const ContractDetailPage = lazy(() =>
  import("@/routes/contract-detail-page").then((module) => ({ default: module.ContractDetailPage }))
)
const CreateContractPage = lazy(() =>
  import("@/routes/create-contract-page").then((module) => ({ default: module.CreateContractPage }))
)
const MilestonePage = lazy(() =>
  import("@/routes/milestone-page").then((module) => ({ default: module.MilestonePage }))
)
const DisputesPage = lazy(() =>
  import("@/routes/disputes-page").then((module) => ({ default: module.DisputesPage }))
)
const AdminAuditPage = lazy(() =>
  import("@/routes/admin-audit-page").then((module) => ({ default: module.AdminAuditPage }))
)
const AdminSecurityPage = lazy(() =>
  import("@/routes/admin-security-page").then((module) => ({ default: module.AdminSecurityPage }))
)
const AdminAnalyticsPage = lazy(() =>
  import("@/routes/admin-analytics-page").then((module) => ({ default: module.AdminAnalyticsPage }))
)

const ComponentShowcase = import.meta.env.DEV
  ? lazy(() => import("@/routes/component-showcase").then((module) => ({ default: module.ComponentShowcase })))
  : undefined
const MobileComponentShowcase = import.meta.env.DEV
  ? lazy(() => import("@/routes/mobile-component-showcase").then((module) => ({ default: module.MobileComponentShowcase })))
  : undefined

function RouteContent() {
  const location = useLocation()
  return (
    <RenderErrorBoundary scope="route" resetKey={location.key}>
      <Suspense
        fallback={
          <PageLoading
            label="Đang tải trang…"
            shell={isAppPath(location.pathname) ? "app" : "public"}
          />
        }
      >
        <Routes>
          <Route element={<RequireAuth />}>
            <Route
              path="/onboarding"
              element={<OrganizationOnboardingPage />}
            />
            <Route
              element={
                <RequireRole
                  roles={["BUYER", "SELLER", "ARBITRATOR", "OPERATOR"]}
                />
              }
            >
              <Route
                path="/contracts/:id/milestones/:milestoneId"
                element={<MilestonePage />}
              />
            </Route>
            <Route element={<RequireRole roles={["OPERATOR"]} />}>
              <Route path="/operations" element={<OperationsPage />} />
              <Route path="/operations/kyc" element={<OperatorKycPage />} />
              <Route path="/operations/organizations" element={<OperatorOrganizationsPage />} />
              <Route path="/operations/level2" element={<OperatorLevel2Page />} />
              <Route path="/operations/milestone-funding" element={<OperatorMilestoneFundingPage />} />
              <Route path="/operations/reputation" element={<OperatorReputationPage />} />
              <Route path="/operations/remedy" element={<RemedyRetryPage />} />
              <Route path="/operations/manual-price" element={<OperatorManualPricePage />} />
              <Route path="/operations/plot-reviews" element={<PlotReviewsPage />} />
              <Route path="/operations/plot-reviews/:reviewId" element={<PlotReviewsPage />} />
              <Route path="/operations/inspectors" element={<OperatorInspectorsPage />} />
              <Route path="/operations/categories" element={<OperatorCategoriesPage />} />
              <Route path="/operations/listings" element={<OperatorListingsPage />} />
              <Route path="/operations/dead-letters" element={<OperatorDeadLettersPage />} />
            </Route>
            <Route element={<RequireRole roles={["INSPECTOR"]} />}>
              <Route path="/inspections" element={<InspectorReportPage />} />
              <Route path="/inspections/:contractId/:milestoneId" element={<InspectorReportPage />} />
            </Route>
            <Route element={<RequireRole roles={["ADMIN"]} />}>
              <Route path="/admin/audit" element={<AdminAuditPage />} />
              <Route path="/admin/analytics" element={<AdminAnalyticsPage />} />
              <Route path="/admin/level2-organisations" element={<AdminLevel2OrganisationsPage />} />
              <Route path="/admin/staff" element={<AdminStaffPage />} />
              <Route path="/admin/security" element={<AdminSecurityPage />} />
              <Route path="/admin/dead-letters" element={<AdminDeadLettersPage />} />
            </Route>
            <Route element={<RequireRole roles={["ARBITRATOR"]} />}>
              <Route path="/disputes" element={<DisputesPage />} />
              <Route path="/disputes/force-majeure" element={<ArbitratorForceMajeurePage />} />
              <Route path="/disputes/reputation-actions" element={<ArbitratorReputationPage />} />
              <Route
                path="/disputes/:breachCaseId"
                element={<DisputesPage />}
              />
            </Route>
            <Route element={<RequireOrganizationProfile />}>
              <Route element={<RequireRole roles={["BUYER", "SELLER"]} />}>
                <Route path="/contracts" element={<ContractsPage />} />
                <Route path="/contracts/:id" element={<ContractDetailPage />} />
                <Route path="/workspace/money" element={<MoneyPage />} />
                <Route path="/workspace/messages" element={<MessagesPage />} />
                <Route path="/workspace/messages/:conversationId" element={<MessagesPage />} />
                <Route path="/workspace/organization" element={<OrganizationTeamPage />} />
              </Route>
              <Route element={<RequireRole roles={["BUYER"]} />}>
                <Route path="/contracts/new" element={<CreateContractPage />} />
                <Route path="/workspace/saved" element={<SavedListingsPage />} />
                <Route path="/workspace/rfq" element={<RfqsPage />} />
                <Route path="/workspace/rfq/new" element={<RfqNewPage />} />
                <Route path="/workspace/rfq/:rfqId" element={<RfqDetailPage />} />
              </Route>
              <Route element={<RequireRole roles={["SELLER"]} />}>
                <Route path="/seller/plots" element={<SellerPlotsPage />} />
                <Route path="/seller/plots/:id" element={<SellerPlotDetailPage />} />
                <Route path="/seller/listings" element={<SellerListingsPage />} />
                <Route path="/seller/listings/new" element={<SellerListingNewPage />} />
              </Route>
              <Route path="/account" element={<AccountPage />} />
              <Route path="/notifications" element={<NotificationsPage />} />
              <Route element={<RequireRole roles={APP_ROLES} />}>
                <Route path="/workspace" element={<WorkspacePage />} />
              </Route>
            </Route>
          </Route>
          <Route path="/" element={<HomePage />} />
          <Route path="/listings" element={<MarketplacePage />} />
          <Route path="/listing" element={<Navigate to="/listings" replace />} />
          <Route path="/listings/:id" element={<ListingDetailPage />} />
          <Route path="/prices" element={<PricesPage />} />
          <Route
            path="/reputation/:userId"
            element={<PublicReputationPage />}
          />
          <Route path="/how-it-works" element={<HowItWorksPage />} />
          <Route path="/escrow" element={<EscrowPage />} />
          <Route path="/terms" element={<TermsPage />} />
          <Route path="/login" element={<AuthPage />} />
          <Route
            path="/register"
            element={<AuthPage defaultView="register" />}
          />
          <Route
            path="/forgot-password"
            element={<AuthPage defaultView="forgot_password" />}
          />
          {ComponentShowcase && MobileComponentShowcase && (
            <>
              <Route path="/components" element={<ComponentShowcase />} />
              <Route path="/components/mobile" element={<MobileComponentShowcase />} />
            </>
          )}
          <Route path="*" element={<NotFoundPage />} />
        </Routes>
      </Suspense>
    </RenderErrorBoundary>
  )
}

export default function App() {
  return (
    <RenderErrorBoundary scope="app">
      <ToastProvider>
        <BrowserRouter>
          <Suspense fallback={null}>
        <NotificationSocketBridge />
      </Suspense>
          <RouteContent />
        </BrowserRouter>
      </ToastProvider>
    </RenderErrorBoundary>
  )
}
