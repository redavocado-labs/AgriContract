import { setupWorker } from "msw/browser"
import { bf04Handlers, installBf04AuthSession } from "./handlers/bf04"
import { bf04SigningHandlers } from "./handlers/bf04-signing"
import { bf04ExportHandlers } from "./handlers/bf04-exports"
import { consentLedgerHandlers } from "./handlers/consents"
import { contractSignatureHandlers } from "./handlers/contract-signatures"
import { deadLetterHandlers } from "./handlers/dead-letters"
import { escrowHandlers } from "./handlers/escrow"
import { marketplaceHandlers } from "./handlers/marketplace"
import { moderationHandlers } from "./handlers/moderation"
import { notificationHandlers } from "./handlers/notifications"
import { plannedHandlers } from "./handlers/planned"
import { securityHandlers } from "./handlers/security"
import { sellerInventoryHandlers } from "./handlers/seller-inventory"
import { staffHandlers } from "./handlers/staff"

export type MockMode = "bf04" | "planned"

/**
 * Starts the MSW browser service worker in DEV:
 * - "planned": intercepts only planned/unbuilt APIs; live endpoints pass through
 *   to the real API Gateway with real Keycloak auth.
 * - "bf04": full offline mock backend (planned + BF-04 handlers) with a fake
 *   signed-in session (?as=BUYER|SELLER|ARBITRATOR|OPERATOR|ADMIN|INSPECTOR).
 */
export async function startMocks(mode: MockMode): Promise<void> {
  const handlers =
    mode === "bf04"
      ? [
          ...bf04SigningHandlers,
          ...plannedHandlers,
          ...consentLedgerHandlers,
          ...notificationHandlers,
          ...staffHandlers,
          ...deadLetterHandlers,
          ...escrowHandlers,
          ...bf04ExportHandlers,
          ...securityHandlers,
          ...moderationHandlers,
          ...marketplaceHandlers,
          ...sellerInventoryHandlers,
          ...bf04Handlers,
        ]
      : // contract-signatures passes reads through to the real backend, so never with the offline bf04 mock
        [...plannedHandlers, ...contractSignatureHandlers]

  if (mode === "bf04") {
    installBf04AuthSession()
  }

  const worker = setupWorker(...handlers)
  await worker.start({
    onUnhandledRequest: "bypass",
    quiet: true,
  })
}
