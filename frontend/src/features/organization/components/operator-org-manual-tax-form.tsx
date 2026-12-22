import { useState } from "react"

import { Button } from "@/shared/ui/button"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import type { OrgReview } from "../api/organizations"
import { useRecordManualTaxLookup } from "../hooks/use-organizations"
import { organizationError } from "../lib/org-presentation"

interface OperatorOrgManualTaxFormProps {
  review: OrgReview
  onClose: () => void
}

export function OperatorOrgManualTaxForm({
  review,
  onClose,
}: OperatorOrgManualTaxFormProps) {
  const toast = useToast()
  const manualTaxMutation = useRecordManualTaxLookup()
  const [manualStatus, setManualStatus] = useState<
    "VALID_ACTIVE" | "INVALID" | "INACTIVE"
  >("VALID_ACTIVE")
  const [manualLegalName, setManualLegalName] = useState(
    review.taxVerification?.legalName ?? ""
  )
  const [manualSource, setManualSource] = useState("tracuunnt.gdt.gov.vn")
  const [manualRef, setManualRef] = useState("")

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    const legalName = manualLegalName.trim()
    const source = manualSource.trim()
    const lookupReference = manualRef.trim()
    if (!legalName || !source || !lookupReference) {
      toast.add({
        title: "Nhập đủ tên pháp lý, nguồn tra cứu và mã/liên kết tra cứu.",
        type: "error",
      })
      return
    }
    try {
      await manualTaxMutation.mutateAsync({
        reviewId: review.reviewId,
        input: {
          taxStatus: manualStatus,
          legalName,
          address: review.taxVerification?.address ?? null,
          source,
          lookupReference,
          checkedAt: new Date().toISOString(),
        },
      })
      onClose()
      toast.add({
        title: "Đã lưu kết quả tra tay trên cổng chính thức (hiệu lực 30 ngày)",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: organizationError(err), type: "error" })
    }
  }

  return (
    <form
      onSubmit={(event) => void handleSubmit(event)}
      className="space-y-3 rounded-md border border-border-soft bg-surface-subtle p-4"
    >
      <p className="text-caption text-text-secondary">
        Ghi nhận kết quả tra cứu thủ công trên cổng chính thức của cơ quan thuế (lưu với phương thức tra tay, không gắn nhãn xác minh tự động).
      </p>
      <SegmentedControl
        options={[
          { key: "VALID_ACTIVE", label: "Đang hoạt động" },
          { key: "INACTIVE", label: "Ngừng hoạt động" },
          { key: "INVALID", label: "Không tồn tại" },
        ]}
        value={manualStatus}
        onChange={(next) =>
          setManualStatus(next as "VALID_ACTIVE" | "INVALID" | "INACTIVE")
        }
        aria-label="Trạng thái thuế tra tay"
      />
      <div className="grid gap-3 md:grid-cols-3">
        <TextInput
          id={`manual-tax-name-${review.reviewId}`}
          label="Tên pháp lý theo sổ thuế"
          required
          value={manualLegalName}
          onChange={(event) => setManualLegalName(event.target.value)}
        />
        <TextInput
          id={`manual-tax-source-${review.reviewId}`}
          label="Nguồn tra cứu"
          required
          placeholder="tracuunnt.gdt.gov.vn"
          value={manualSource}
          onChange={(event) => setManualSource(event.target.value)}
        />
        <TextInput
          id={`manual-tax-ref-${review.reviewId}`}
          label="Link hoặc mã tra cứu"
          required
          placeholder="VD: https://tracuunnt.gdt.gov.vn/..."
          value={manualRef}
          onChange={(event) => setManualRef(event.target.value)}
        />
      </div>
      <div className="flex justify-end gap-2">
        <Button type="button" variant="outline" onClick={onClose}>
          <span>Huỷ</span>
        </Button>
        <Button type="submit" disabled={manualTaxMutation.isPending}>
          <span>
            {manualTaxMutation.isPending ? "Đang lưu…" : "Lưu kết quả tra tay"}
          </span>
        </Button>
      </div>
    </form>
  )
}
