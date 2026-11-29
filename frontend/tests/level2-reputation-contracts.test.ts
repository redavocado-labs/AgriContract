import { readFileSync } from "node:fs"
import { load } from "js-yaml"
import { describe, expect, it, vi } from "vitest"
import { z } from "zod"
import { level2OrganisationSchema } from "@/features/level2-inspection/api/allowlist"
import {
  level2CommissionSchema,
  level2EmailNoticeSchema,
  level2InspectionStatusSchema,
  level2PendingReportSchema,
} from "@/features/level2-inspection/api/level2-intake"
import { breachCaseSchema } from "@/features/milestones/api/milestones"
import {
  elevatedRiskPairPageSchema,
  reputationActionPageSchema,
  reputationActiveLockPageSchema,
} from "@/features/reputation/api/governance"

vi.mock("@/shared/api/client", () => ({ apiClient: {} }))
vi.mock("@/shared/auth/keycloak", () => ({ keycloak: {} }))

const golden = load(
  readFileSync(
    new URL("../../contracts/openapi/golden-flow-api.yaml", import.meta.url),
    "utf8"
  )
) as { components: { schemas: Record<string, SchemaShape> } }

const supp = load(
  readFileSync(
    new URL(
      "../../contracts/events/supplementary-services-api.yaml",
      import.meta.url
    ),
    "utf8"
  )
) as { components: { schemas: Record<string, SchemaShape> } }

type SchemaShape = {
  required?: string[]
  properties: Record<
    string,
    {
      type?: string | string[]
      enum?: unknown[]
      $ref?: string
      anyOf?: Array<{ type?: string }>
      oneOf?: Array<{ type?: string; $ref?: string; enum?: unknown[] }>
    }
  >
}

function checkRequiredKeys(frozen: SchemaShape, zodSchema: z.ZodTypeAny) {
  const runtime = z.toJSONSchema(zodSchema, { io: "input" }) as SchemaShape
  const frozenKeys = Object.keys(frozen.properties).sort()
  const runtimeKeys = Object.keys(runtime.properties).sort()
  for (const key of runtimeKeys) {
    expect(frozenKeys, `Unexpected runtime key: ${key}`).toContain(key)
  }
  for (const req of frozen.required ?? []) {
    expect(runtimeKeys, `Missing required contract key: ${req}`).toContain(req)
  }
}

describe("frozen Level 2 and reputation governance contracts", () => {
  it("matches Level 2 schemas in supplementary-services-api.yaml", () => {
    checkRequiredKeys(
      supp.components.schemas.Level2Organisation!,
      level2OrganisationSchema
    )
    checkRequiredKeys(
      supp.components.schemas.Level2InspectionStatus!,
      level2InspectionStatusSchema
    )
    checkRequiredKeys(
      supp.components.schemas.Level2Commission!,
      level2CommissionSchema
    )
    checkRequiredKeys(
      supp.components.schemas.Level2EmailNotice!,
      level2EmailNoticeSchema
    )
    checkRequiredKeys(
      supp.components.schemas.Level2PendingReport!,
      level2PendingReportSchema
    )
  })

  it("matches BreachCase (contestTier) and reputation maker-checker schemas in golden-flow-api.yaml", () => {
    checkRequiredKeys(golden.components.schemas.BreachCase!, breachCaseSchema)
    checkRequiredKeys(
      golden.components.schemas.ReputationActionPage!,
      reputationActionPageSchema
    )
    checkRequiredKeys(
      golden.components.schemas.ReputationActiveLockPage!,
      reputationActiveLockPageSchema
    )
    checkRequiredKeys(
      golden.components.schemas.ElevatedRiskPairPage!,
      elevatedRiskPairPageSchema
    )
  })
})
