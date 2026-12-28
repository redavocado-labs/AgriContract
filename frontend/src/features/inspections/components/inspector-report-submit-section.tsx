import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { TextInput } from "@/shared/ui/text-input"
import type { SettlementResultDraft } from "../lib/settlement-result"
import { InspectionSettlementResultFields } from "./settlement-result-fields"

export function InspectorReportSubmitSection({
  reportFileId,
  draft,
  submitting,
  uploading,
  submitError,
  submitted,
  onReportFileIdChange,
  onDraftChange,
  onSubmit,
}: {
  reportFileId: string
  draft: SettlementResultDraft
  submitting: boolean
  uploading: boolean
  submitError: string
  submitted: boolean
  onReportFileIdChange: (value: string) => void
  onDraftChange: (next: SettlementResultDraft) => void
  onSubmit: (event: React.FormEvent) => void
}) {
  return (
    <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
      <h2 className="text-h3 font-bold text-text-primary">
        2. Số liệu giám định
      </h2>
      <form className="space-y-4" onSubmit={onSubmit}>
        <TextInput
          id="insp-file-id"
          className="font-mono text-xs"
          label="Mã tệp biên bản"
          hint="Tự điền sau khi tải tệp ở bước 1."
          required
          value={reportFileId}
          onChange={(event) => onReportFileIdChange(event.target.value)}
        />

        <InspectionSettlementResultFields
          idPrefix="insp"
          draft={draft}
          onChange={onDraftChange}
          disabled={submitting || uploading}
        />

        {submitError && (
          <Banner role="alert" variant="danger">
            {submitError}
          </Banner>
        )}

        {submitted && (
          <Banner role="status" variant="success">
            Biên bản giám định đã được ghi nhận. Kết quả sẽ đồng bộ về hồ sơ vi phạm của hợp đồng.
          </Banner>
        )}

        <Button type="submit" size="lg" className="w-full sm:w-auto" disabled={submitting || uploading}>
          {submitting ? "Đang nộp biên bản…" : "Xác nhận & nộp biên bản"}
        </Button>
      </form>
    </section>
  )
}
