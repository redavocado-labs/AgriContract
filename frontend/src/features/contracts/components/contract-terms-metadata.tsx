import { KeyValueList, type KeyValueItem } from "@/shared/ui/key-value-list"
import type { Contract } from "../types/contract"
import {
  KNOWN_TOP_LEVEL_KEYS,
  TERM_LABELS,
  asRecord,
  formatDays,
  formatRate,
  formatText,
} from "./contract-terms-formatters"

export function ContractTermsMetadata({ contract }: { contract: Contract }) {
  const t = contract.terms
  const delivery = asRecord(t.deliveryTerms)
  const inspection = asRecord(t.inspectionTerms)
  const legal = asRecord(t.legalProfile)
  const origin = asRecord(t.originSnapshot)
  const traceability = asRecord(t.traceabilitySnapshot)

  const deliveryItems: KeyValueItem[] = delivery
    ? Object.entries(delivery).map(([k, v]) => ({
        label: TERM_LABELS[k] ?? k,
        value: formatText(v),
      }))
    : []

  const inspectionItems: KeyValueItem[] = inspection
    ? Object.entries(inspection).map(([k, v]) => ({
        label: TERM_LABELS[k] ?? k,
        value:
          k === "reportDueBusinessDays" ? formatDays(v, true) : formatText(v),
      }))
    : []

  const legalItems: KeyValueItem[] = legal
    ? Object.entries(legal).map(([k, v]) => ({
        label: TERM_LABELS[k] ?? k,
        value:
          k === "maxContractualPenaltyRate" ? formatRate(v) : formatText(v),
        wrapValue: true,
      }))
    : []

  const groups = [
    { title: "Giao nhận", items: deliveryItems },
    { title: "Kiểm định", items: inspectionItems },
    { title: "Pháp lý", items: legalItems },
  ].filter((group) => group.items.length > 0)

  const technicalItems: KeyValueItem[] = [
    { label: "Mã nguồn hàng", value: contract.listingId, wrapValue: true },
    ...(t.contractTemplateCode
      ? [
          {
            label: "Mẫu hợp đồng",
            value: `${String(t.contractTemplateCode)} (v${String(t.contractTemplateVersion ?? "—")})`,
          },
        ]
      : []),
    ...(t.coffeeQualityProfileVersion
      ? [
          {
            label: "Hồ sơ chất lượng",
            value: `v${String(t.coffeeQualityProfileVersion)}`,
          },
        ]
      : []),
    ...(origin?.regionText
      ? [
          {
            label: "Vùng trồng",
            value: formatText(origin.regionText),
            wrapValue: true,
          },
        ]
      : []),
    ...(traceability?.evidencePackageId
      ? [
          {
            label: "Mã bộ chứng cứ gốc",
            value: String(traceability.evidencePackageId),
            wrapValue: true,
          },
        ]
      : []),
    ...(t.contractTemplateHash
      ? [
          {
            label: "Hash mẫu hợp đồng",
            value: String(t.contractTemplateHash),
            wrapValue: true,
          },
        ]
      : []),
  ]

  const extraKeys = Object.entries(t).filter(
    ([key]) => !KNOWN_TOP_LEVEL_KEYS.has(key)
  )

  return (
    <>
      {groups.length > 0 ? (
        <div className="grid grid-cols-1 divide-y divide-border-soft rounded-lg border border-border bg-surface lg:auto-cols-fr lg:grid-flow-col lg:divide-x lg:divide-y-0">
          {groups.map((group) => (
            <div key={group.title} className="p-5">
              <h2 className="mb-1 text-h3 font-bold text-text-primary">
                {group.title}
              </h2>
              <KeyValueList variant="plain" layout="stacked" items={group.items} />
            </div>
          ))}
        </div>
      ) : null}

      <details className="rounded-lg border border-border bg-surface p-5">
        <summary className="cursor-pointer text-meta font-semibold text-text-primary">
          Thông số kỹ thuật, mẫu hợp đồng &amp; truy xuất nguồn gốc
        </summary>
        <div className="mt-3 border-t border-border-soft">
          <KeyValueList variant="plain" layout="stacked" items={technicalItems} />
          {extraKeys.length > 0 ? (
            <KeyValueList
              variant="plain"
              layout="stacked"
              className="border-t border-border-soft"
              items={extraKeys.map(([key, value]) => ({
                label: TERM_LABELS[key] ?? key,
                value:
                  typeof value === "object"
                    ? JSON.stringify(value)
                    : formatText(value),
              }))}
            />
          ) : null}
        </div>
      </details>
    </>
  )
}
