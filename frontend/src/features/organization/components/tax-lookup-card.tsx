import { useState } from "react"

import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TextInput } from "@/shared/ui/text-input"
import { useTaxLookup } from "../hooks/use-organizations"
import { organizationError, taxStatusMeta } from "../lib/org-presentation"

/** Câu chữ của thiết kế §11 (D176), hiện cả khi ô MST đang báo lỗi. */
const TAX_LOOKUP_NOTICE =
  "Mã số thuế sẽ được tra qua dịch vụ bên ngoài (VietQR) để đối chiếu tên, địa chỉ và trạng thái hoạt động."

interface TaxLookupCardProps {
  initialTaxCode?: string
}

export function TaxLookupCard({ initialTaxCode = "" }: TaxLookupCardProps) {
  const [taxCode, setTaxCode] = useState(initialTaxCode)
  const [validationError, setValidationError] = useState<string | null>(null)
  const lookup = useTaxLookup()

  function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    const clean = taxCode.trim()
    if (!/^[0-9]{10}(-[0-9]{3})?$/.test(clean)) {
      setValidationError("Mã số thuế phải gồm 10 số (hoặc 10 số + gạch ngang + 3 số chi nhánh).")
      return
    }
    setValidationError(null)
    lookup.mutate(clean)
  }

  const result = lookup.data
  const statusMeta = result ? taxStatusMeta(result.taxStatus) : null

  return (
    <section className="space-y-4 rounded-lg border border-border bg-surface p-5">
      <div className="space-y-1">
        <h2 className="text-h2 font-bold text-text-primary">
          Tra cứu mã số thuế
        </h2>
        <p className="text-caption text-text-secondary">
          Đối chiếu thông tin công khai từ sổ thuế quốc gia. Chỉ xác minh pháp nhân, không thay thế kiểm duyệt đại diện pháp luật.
        </p>
      </div>

      <form onSubmit={handleSubmit} className="space-y-3">
        <div>
          <TextInput
            id="org-tax-lookup"
            label="Mã số thuế"
            placeholder="VD: 0316892451"
            value={taxCode}
            error={validationError ?? undefined}
            aria-describedby="org-tax-lookup-notice"
            onChange={(event) => setTaxCode(event.target.value)}
          />
          <p
            id="org-tax-lookup-notice"
            className="mt-1 text-caption text-text-secondary"
          >
            {TAX_LOOKUP_NOTICE}
          </p>
        </div>
        <Button
          type="submit"
          size="lg"
          disabled={lookup.isPending}
          className="w-full"
        >
          <span>{lookup.isPending ? "Đang tra cứu…" : "Tra cứu MST"}</span>
        </Button>
      </form>

      {lookup.isError ? (
        <Banner variant="danger">{organizationError(lookup.error)}</Banner>
      ) : null}

      {result && statusMeta ? (
        <div className="rounded-md border border-border-soft bg-surface-subtle px-4 pt-3 pb-1">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-border-soft pb-3">
            <span className="font-mono text-meta font-semibold text-text-primary">
              {`MST ${result.taxCode}`}
            </span>
            <StatusBadge variant={statusMeta.variant}>
              {statusMeta.label}
            </StatusBadge>
          </div>
          <KeyValueList
            layout="stacked"
            variant="plain"
            items={[
              {
                label: "Tên pháp lý",
                value: result.legalName ?? "Không có dữ liệu",
              },
              {
                label: "Địa chỉ thuế",
                value: result.address ?? "Không có dữ liệu",
              },
              {
                label: "Nguồn tra cứu",
                value: `${result.source} · ${vietnamTime(result.checkedAt).replace(" (giờ Việt Nam)", "")}`,
              },
            ]}
          />
        </div>
      ) : null}
    </section>
  )
}
