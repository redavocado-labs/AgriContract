import { Banner } from "@/shared/ui/banner"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TextInput } from "@/shared/ui/text-input"
import type { StoredReportFile } from "../api/inspections"

export function InspectorEvidenceUploadSection({
  contractId,
  milestoneId,
  uploading,
  uploadedFile,
  uploadError,
  onContractIdChange,
  onMilestoneIdChange,
  onFileUpload,
}: {
  contractId: string
  milestoneId: string
  uploading: boolean
  uploadedFile: StoredReportFile | null
  uploadError: string
  onContractIdChange: (value: string) => void
  onMilestoneIdChange: (value: string) => void
  onFileUpload: (file: File | undefined) => void
}) {
  return (
    <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
      <h2 className="text-base font-medium">
        1. Chọn đợt giao & tải tệp biên bản
      </h2>
      <div className="grid gap-3 sm:grid-cols-2">
        <TextInput
          id="insp-contract-id"
          className="font-mono text-xs"
          label="Mã hợp đồng (contractId)"
          required
          value={contractId}
          onChange={(event) => onContractIdChange(event.target.value)}
        />
        <TextInput
          id="insp-milestone-id"
          className="font-mono text-xs"
          label="Mã đợt giao (milestoneId)"
          required
          value={milestoneId}
          onChange={(event) => onMilestoneIdChange(event.target.value)}
        />
      </div>

      <div className="space-y-2">
        <label
          htmlFor="insp-report-file"
          className="block text-caption text-text-primary"
        >
          Tệp biên bản giám định (JPEG, PNG hoặc PDF)
        </label>
        <input
          id="insp-report-file"
          type="file"
          accept="image/jpeg,image/png,application/pdf"
          disabled={uploading}
          className="w-full rounded-sm border-[0.5px] border-border bg-surface px-3 py-2 text-sm text-text-primary"
          onChange={(event) => onFileUpload(event.target.files?.[0])}
        />
      </div>

      {uploadedFile && (
        <div className="flex flex-wrap items-center gap-3 rounded-sm border border-border bg-page-bg px-3 py-2 text-xs">
          <span className="font-mono text-text-primary">
            reportFileId: {uploadedFile.fileId}
          </span>
          <StatusBadge
            variant={
              uploadedFile.status === "READY"
                ? "success"
                : uploadedFile.status === "FAILED"
                  ? "danger"
                  : "warning"
            }
          >
            {uploadedFile.status === "READY"
              ? "Đã quét an toàn (READY)"
              : uploadedFile.status === "FAILED"
                ? "Quét tệp thất bại"
                : "Đang quét virus (PROCESSING)"}
          </StatusBadge>
        </div>
      )}

      {uploadError && (
        <Banner role="alert" variant="danger">
          {uploadError}
        </Banner>
      )}
    </section>
  )
}
