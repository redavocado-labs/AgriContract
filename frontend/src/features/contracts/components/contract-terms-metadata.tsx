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
      {deliveryItems.length > 0 ||
      inspectionItems.length > 0 ||
      legalItems.length > 0 ? (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
          {deliveryItems.length > 0 ? (
            <div className="flex flex-col gap-3">
              <h2 className="text-h3 font-bold text-text-primary">Giao nhận</h2>
              <KeyValueList
                className="flex-1"
                layout="stacked"
                items={deliveryItems}
              />
            </div>
          ) : null}
          {inspectionItems.length > 0 ? (
            <div className="flex flex-col gap-3">
              <h2 className="text-h3 font-bold text-text-primary">Kiểm định</h2>
              <KeyValueList
                className="flex-1"
                layout="stacked"
                items={inspectionItems}
              />
            </div>
          ) : null}
          {legalItems.length > 0 ? (
            <div className="flex flex-col gap-3">
              <h2 className="text-h3 font-bold text-text-primary">Pháp lý</h2>
              <KeyValueList
                className="flex-1"
                layout="stacked"
                items={legalItems}
              />
            </div>
          ) : null}
        </div>
      ) : null}

      <details className="rounded-lg border border-border bg-surface p-5">
        <summary className="cursor-pointer text-meta font-semibold text-text-primary">
          Thông số kỹ thuật, mẫu hợp đồng &amp; truy xuất nguồn gốc
        </summary>
        <div className="mt-4 space-y-4">
          <KeyValueList layout="stacked" items={technicalItems} />
          {extraKeys.length > 0 ? (
            <KeyValueList
              layout="stacked"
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
