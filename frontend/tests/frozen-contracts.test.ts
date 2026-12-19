import { readFileSync } from "node:fs"
import { load } from "js-yaml"
import { describe, expect, it, vi } from "vitest"
import { z } from "zod"
import { kycDocumentSchema } from "@/features/kyc/api/kyc-documents"
import { milestoneDetailSchema } from "@/features/milestones/api/milestones"

// Compatibility exercises the actual runtime schema without initializing a browser session.
vi.mock("@/shared/api/client", () => ({ apiClient: {} }))

const api = load(readFileSync(
  new URL("../../contracts/openapi/golden-flow-api.yaml", import.meta.url),
  "utf8",
))
const supplementaryApi = load(readFileSync(
  new URL("../../contracts/events/supplementary-services-api.yaml", import.meta.url),
  "utf8",
))

function resolveFrom(spec: typeof api, reference: string) {
  const prefix = "#/components/schemas/"
  if (!reference?.startsWith(prefix)) throw new Error(`Unexpected schema reference: ${reference}`)
  const schema = spec.components.schemas[reference.slice(prefix.length)]
  if (!schema) throw new Error(`Unknown schema reference: ${reference}`)
  return schema
}

function resolve(reference: string) {
  return resolveFrom(api, reference)
}

type Shape = {
  required?: string[]
  properties: Record<string, {
    type?: string | string[]
    enum?: unknown[]
    $ref?: string
    anyOf?: Array<{ type?: string }>
    oneOf?: Array<{ type?: string; $ref?: string }>
  }>
}

function checkShape(frozen: Shape, runtime: Shape, spec: typeof api = api) {
  expect([...frozen.required ?? []].sort()).toEqual([...runtime.required ?? []].sort())
  for (const [key, field] of Object.entries(runtime.properties)) {
    const rawExpected = frozen.properties[key]
    expect(rawExpected, key).toBeDefined()
    const expected = rawExpected.$ref ? resolveFrom(spec, rawExpected.$ref) : rawExpected
    if (expected.enum || field.enum) {
      expect(field.enum, key).toEqual(expected.enum)
      continue
    }
    const variants = expected.oneOf?.map((part) => part.$ref ? resolveFrom(spec, part.$ref).type : part.type)
      ?? [expected.type].flat()
    const accepted = field.anyOf?.map((part) => part.type) ?? [field.type].flat()
    expect(accepted.sort(), key).toEqual(variants.sort())
  }
}

const endpoint = api.paths["/api/v1/contracts/{contractId}/milestones/{milestoneId}"].get
const response = resolve(endpoint.responses["200"].content["application/json"].schema.$ref)
const evidence = resolve(response.properties.evidence.items.$ref)
const milestone = resolve(response.properties.milestone.$ref)
const runtime = z.toJSONSchema(milestoneDetailSchema, { io: "input" })

describe("frozen milestone read model compatibility", () => {
  it("agrees with the milestone summary and evidence DTOs that gate delivery actions", () => {
    checkShape(milestone, runtime.properties.milestone)
    checkShape(evidence, runtime.properties.evidence.items)
  })

  it("detects new required fields, new statuses and changed wire types", () => {
    const schema = runtime.properties.evidence.items
    const variants = [
      { ...evidence, required: [...evidence.required, "reviewer"] },
      { ...evidence, properties: { ...evidence.properties, status: { enum: ["PROCESSING", "READY", "FAILED", "REVIEW"] } } },
      { ...evidence, properties: { ...evidence.properties, fileId: { type: "integer" } } },
    ]
    for (const variant of variants) expect(() => checkShape(variant, schema)).toThrow()
  })

  it("accepts an additional optional field that the frontend does not consume", () => {
    checkShape({ ...evidence, properties: { ...evidence.properties, optionalNote: { type: "string" } } }, runtime.properties.evidence.items)
  })
})

const frozenKycDocument = resolveFrom(supplementaryApi, "#/components/schemas/KycDocument")
const runtimeKycDocument = z.toJSONSchema(kycDocumentSchema, { io: "input" })

describe("supplementary KYC document contract compatibility (#748)", () => {
  it("matches KycDocument fields, required list and enums in supplementary-services-api.yaml", () => {
    expect(Object.keys(runtimeKycDocument.properties).sort()).toEqual(
      Object.keys(frozenKycDocument.properties).sort()
    )
    checkShape(frozenKycDocument, runtimeKycDocument, supplementaryApi)
  })
})
