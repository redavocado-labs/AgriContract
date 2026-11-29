import { useRef, useState } from "react"
import { z } from "zod"
import { useFreshLogin } from "@/features/auth"
import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Textarea } from "@/shared/ui/textarea"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import {
  inspectionErrorMessage,
  submitInspectionReport,
  uploadInspectionReportFile,
  type StoredReportFile,
} from "../api/inspections"

export function InspectorReportWorkbench({
  initialContractId = "",
  initialMilestoneId = "",
}: {
  initialContractId?: string
  initialMilestoneId?: string
}) {
  const toast = useToast()
  const fresh = useFreshLogin(300)

  const [contractId, setContractId] = useState(initialContractId)
  const [milestoneId, setMilestoneId] = useState(initialMilestoneId)

  const [uploading, setUploading] = useState(false)
  const [uploadError, setUploadError] = useState("")
  const [uploadedFile, setUploadedFile] = useState<StoredReportFile | null>(null)
  const [reportFileId, setReportFileId] = useState("")
  const uploadKeyRef = useRef<string | undefined>(undefined)

  const [measuredQty, setMeasuredQty] = useState("")
  const [acceptedQty, setAcceptedQty] = useState("")
  const [measurementStatus, setMeasurementStatus] = useState<
    "COMPLETE" | "INCONCLUSIVE"
  >("COMPLETE")
  const [coffeeType, setCoffeeType] = useState<"ROBUSTA" | "ARABICA">("ROBUSTA")
  const [moisture, setMoisture] = useState("12.5")
  const [foreignMatter, setForeignMatter] = useState("0.5")
  const [blackBroken, setBlackBroken] = useState("2.0")
  const [inconclusiveText, setInconclusiveText] = useState("")
  const [determinedAt, setDeterminedAt] = useState(() =>
    new Date(Date.now() + 7 * 3600_000).toISOString().slice(0, 16)
  )

  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState("")
  const [submitted, setSubmitted] = useState(false)
  const submitKeyRef = useRef<string | undefined>(undefined)

  const validPair =
    z.uuid().safeParse(contractId.trim()).success &&
    z.uuid().safeParse(milestoneId.trim()).success

  async function handleFileUpload(file: File | undefined) {
    if (!file) return
    setUploadError("")
    if (!validPair) {
      setUploadError("Nhập đúng UUID Hợp đồng và Đợt giao trước khi tải tệp.")
      return
    }
    if (!uploadKeyRef.current) uploadKeyRef.current = newIdempotencyKey()
    setUploading(true)
    try {
      const stored = await uploadInspectionReportFile(
        contractId.trim(),
        milestoneId.trim(),
        file,
        uploadKeyRef.current
      )
      uploadKeyRef.current = undefined
      setUploadedFile(stored)
      setReportFileId(stored.fileId)
      toast.add({ title: "Đã tải tệp biên bản giám định", type: "success" })
    } catch (failure) {
      uploadKeyRef.current = undefined
      setUploadError(inspectionErrorMessage(failure))
    } finally {
      setUploading(false)
    }
  }

  async function handleSubmitReport(event: React.FormEvent) {
    event.preventDefault()
    setSubmitError("")
    setSubmitted(false)

    if (!validPair) {
      setSubmitError("Mã hợp đồng và mã đợt giao phải là UUID hợp lệ.")
      return
    }
    if (!z.uuid().safeParse(reportFileId.trim()).success) {
      setSubmitError("Cần mã tệp biên bản (UUID) đã tải lên ở bước 1.")
      return
    }
    const measured = Number(measuredQty)
    const accepted = Number(acceptedQty)
    const moist = Number(moisture)
    const foreign = Number(foreignMatter)
    const broken = Number(blackBroken)
    if (
      !Number.isFinite(measured) ||
      measured < 0 ||
      !Number.isFinite(accepted) ||
      accepted < 0 ||
      accepted > measured
    ) {
      setSubmitError(
        "Khối lượng thực cân và khối lượng đạt chuẩn phải >= 0, và khối lượng đạt <= thực cân."
      )
      return
    }
    for (const pct of [moist, foreign, broken]) {
      if (!Number.isFinite(pct) || pct < 0 || pct > 100) {
        setSubmitError("Các chỉ số chất lượng (%) phải nằm trong khoảng 0–100.")
        return
      }
    }
    const reasons = inconclusiveText
      .split("\n")
      .map((line) => line.trim())
      .filter(Boolean)
    if (measurementStatus === "INCONCLUSIVE" && reasons.length === 0) {
      setSubmitError(
        "Khi chọn Không kết luận được, vui lòng nhập ít nhất 1 lý do."
      )
      return
    }

    const isoDeterminedAt = determinedAt
      ? new Date(`${determinedAt}:00+07:00`).toISOString()
      : new Date().toISOString()

    const intent = {
      action: "inspect",
      contractId: contractId.trim(),
      step: "submit-report",
    }
    fresh.consumeIntent("inspect")
    if (!(await fresh.ensureFreshLogin(intent))) return

    if (!submitKeyRef.current) submitKeyRef.current = newIdempotencyKey()
    setSubmitting(true)
    try {
      await submitInspectionReport(
        contractId.trim(),
        milestoneId.trim(),
        {
          reportFileId: reportFileId.trim(),
          measuredQuantityKg: measured,
          acceptedQuantityKg: accepted,
          measurementStatus,
          coffeeType,
          moisturePercent: moist,
          foreignMatterPercent: foreign,
          blackBrokenBeansPercent: broken,
          inconclusiveReasons:
            measurementStatus === "INCONCLUSIVE" ? reasons : undefined,
          determinedAt: isoDeterminedAt,
        },
        submitKeyRef.current
      )
      submitKeyRef.current = undefined
      setSubmitted(true)
      toast.add({
        title: "Đã ký nộp biên bản giám định thành công",
        type: "success",
      })
    } catch (failure) {
      submitKeyRef.current = undefined
      setSubmitError(inspectionErrorMessage(failure))
      await fresh.handleStepUpError(failure, intent)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="space-y-6">
      <Banner variant="info">
        Dịch vụ giám định hiện chưa có API liệt kê danh sách phân công; nhập mã hợp đồng và mã đợt giao từ thông báo phân công để tải tệp và ký nộp biên bản.
      </Banner>

      {import.meta.env.VITE_MOCK_API === "bf04" && (
        <div className="flex flex-wrap items-center gap-2 rounded-sm border border-border bg-surface-muted px-3 py-2 text-xs">
          <span className="text-text-secondary">Dữ liệu thử (DEV mock):</span>
          <Button
            type="button"
            variant="outline"
            onClick={() => {
              setContractId("44444444-4444-4444-8444-444444444444")
              setMilestoneId("10000000-0000-4000-8000-000000000001")
            }}
          >
            Điền mã đợt tranh chấp mẫu
          </Button>
        </div>
      )}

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
            onChange={(event) => {
              setContractId(event.target.value)
              setSubmitted(false)
            }}
          />
          <TextInput
            id="insp-milestone-id"
            className="font-mono text-xs"
            label="Mã đợt giao (milestoneId)"
            required
            value={milestoneId}
            onChange={(event) => {
              setMilestoneId(event.target.value)
              setSubmitted(false)
            }}
          />
        </div>

        <div className="space-y-2">
          <label
            htmlFor="insp-report-file"
            className="block text-[13px] text-text-primary"
          >
            Tệp biên bản giám định (JPEG, PNG hoặc PDF)
          </label>
          <input
            id="insp-report-file"
            type="file"
            accept="image/jpeg,image/png,application/pdf"
            disabled={uploading}
            className="w-full rounded-sm border-[0.5px] border-border bg-surface px-3 py-2 text-sm text-text-primary"
            onChange={(event) => void handleFileUpload(event.target.files?.[0])}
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

      <section className="space-y-4 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h2 className="text-base font-medium">
          2. Số liệu giám định & ký nộp kết quả
        </h2>
        <form
          className="space-y-4"
          onSubmit={(event) => void handleSubmitReport(event)}
        >
          <TextInput
            id="insp-file-id"
            className="font-mono text-xs"
            label="Mã tệp biên bản (reportFileId)"
            required
            value={reportFileId}
            onChange={(event) => setReportFileId(event.target.value)}
          />

          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            <TextInput
              id="insp-measured"
              label="Khối lượng thực cân"
              unit="kg"
              required
              placeholder="9850"
              value={measuredQty}
              onChange={(event) => setMeasuredQty(event.target.value)}
            />
            <TextInput
              id="insp-accepted"
              label="Khối lượng đạt chuẩn"
              unit="kg"
              required
              placeholder="9600"
              value={acceptedQty}
              onChange={(event) => setAcceptedQty(event.target.value)}
            />
            <SelectDropdown
              id="insp-status"
              label="Trạng thái kết luận"
              required
              options={[
                { value: "COMPLETE", label: "Đủ cơ sở kết luận (COMPLETE)" },
                {
                  value: "INCONCLUSIVE",
                  label: "Không kết luận được (INCONCLUSIVE)",
                },
              ]}
              value={measurementStatus}
              onChange={(val) =>
                setMeasurementStatus(
                  val === "INCONCLUSIVE" ? "INCONCLUSIVE" : "COMPLETE"
                )
              }
            />
            <SelectDropdown
              id="insp-coffee-type"
              label="Loại cà phê thực tế"
              required
              options={[
                { value: "ROBUSTA", label: "Robusta" },
                { value: "ARABICA", label: "Arabica" },
              ]}
              value={coffeeType}
              onChange={(val) =>
                setCoffeeType(val === "ARABICA" ? "ARABICA" : "ROBUSTA")
              }
            />
            <TextInput
              id="insp-moisture"
              label="Độ ẩm thực tế"
              unit="%"
              required
              value={moisture}
              onChange={(event) => setMoisture(event.target.value)}
            />
            <TextInput
              id="insp-foreign"
              label="Tạp chất thực tế"
              unit="%"
              required
              value={foreignMatter}
              onChange={(event) => setForeignMatter(event.target.value)}
            />
            <TextInput
              id="insp-broken"
              label="Hạt đen / vỡ thực tế"
              unit="%"
              required
              value={blackBroken}
              onChange={(event) => setBlackBroken(event.target.value)}
            />
            <TextInput
              id="insp-determined-at"
              type="datetime-local"
              label="Thời điểm chốt kết quả (giờ VN)"
              required
              value={determinedAt}
              onChange={(event) => setDeterminedAt(event.target.value)}
            />
          </div>

          {measurementStatus === "INCONCLUSIVE" && (
            <Textarea
              id="insp-reasons"
              label="Lý do không kết luận được (mỗi dòng một lý do)"
              required
              rows={3}
              placeholder="Ví dụ: Lô hàng bị trộn nhiều lô không đồng nhất"
              value={inconclusiveText}
              onChange={(event) => setInconclusiveText(event.target.value)}
            />
          )}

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

          <Button type="submit" disabled={submitting || uploading}>
            {submitting ? "Đang nộp biên bản…" : "Xác nhận & nộp biên bản"}
          </Button>
        </form>
      </section>
    </div>
  )
}
