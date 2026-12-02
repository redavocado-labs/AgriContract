import { setupServer } from "msw/node"
import { plannedHandlers } from "./handlers/planned"

/**
 * Shared MSW Node server for Vitest tests. Individual test suites can override
 * or append handlers via `mockServer.use(...)`.
 */
export const mockServer = setupServer(...plannedHandlers)
