import { useRef, useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { z } from "zod"
import { useFreshLogin } from "@/features/auth"
import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { useToast } from "@/shared/ui/toast"
import {
  inspectionErrorMessage,
  listInspectorAssignments,
  submitInspectionReport,
  uploadInspectionReportFile,
  type StoredReportFile,
} from "../api/inspections"
import {
  defaultSettlementResultDraft,
  validateSettlementResultDraft,
  type SettlementResultDraft,
} from "../lib/settlement-result"
import { InspectorAssignmentList } from "./inspector-assignment-list"
import { InspectorEvidenceUploadSection } from "./inspector-evidence-upload-section"
import { InspectorReportSubmitSection } from "./inspector-report-submit-section"

export function InspectorReportWorkbench({
  initialContractId = "",
  initialMilestoneId = "",
}: {
  initialContractId?: string
  initialMilestoneId?: string
}) {
  const toast = useToast()
  const cache = useQueryClient()
  const fresh = useFreshLogin(300)

  const [contractId, setContractId] = useState(initialContractId)
  const [milestoneId, setMilestoneId] = useState(initialMilestoneId)

  const [uploading, setUploading] = useState(false)
  const [uploadError, setUploadError] = useState("")
  const [uploadedFile, setUploadedFile] = useState<StoredReportFile | null>(null)
  const [reportFileId, setReportFileId] = useState("")
  const uploadKeyRef = useRef<string | undefined>(undefined)

  const [draft, setDraft] = useState<SettlementResultDraft>(() =>
    defaultSettlementResultDraft()
  )

  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState("")
  const [submitted, setSubmitted] = useState(false)
  const submitKeyRef = useRef<string | undefined>(undefined)

  const assignmentsQuery = useQuery({
    queryKey: ["inspector", "assignments"],
    queryFn: ({ signal }) => listInspectorAssignments(signal),
    retry: false,
  })
  const selectedAssignment = assignmentsQuery.data?.find(
    (item) =>
      item.contractId === contractId.trim() &&
      item.milestoneId === milestoneId.trim()
  )
  const isAssignmentClosed =
    selectedAssignment !== undefined && selectedAssignment.status !== "PENDING"

  const validPair =
    z.uuid().safeParse(contractId.trim()).success &&
    z.uuid().safeParse(milestoneId.trim()).success

  async function handleFileUpload(file: File | undefined) {
    if (!file) return
    setUploadError("")
    if (!validPair) {
      setUploadError("Chọn một phân công ở trên trước khi tải tệp.")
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
      setSubmitError("Mã hợp đồng hoặc mã đợt giao chưa đúng.")
      return
    }
    if (!z.uuid().safeParse(reportFileId.trim()).success) {
      setSubmitError("Chưa có tệp biên bản. Tải tệp ở bước 1 trước.")
      return
    }
    const validated = validateSettlementResultDraft(draft)
    if (!validated.ok) {
      setSubmitError(validated.error)
      return
    }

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
          ...validated.value,
        },
        submitKeyRef.current
      )
      submitKeyRef.current = undefined
      setSubmitted(true)
      void cache.invalidateQueries({ queryKey: ["inspector", "assignments"] })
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
      <section className="space-y-3 rounded-md border border-border bg-surface p-4 sm:p-5">
        <h2 className="text-h3 font-bold text-text-primary">Phân công của bạn</h2>
        <InspectorAssignmentList
          compact
          selected={{
            contractId: contractId.trim(),
            milestoneId: milestoneId.trim(),
          }}
          onSelect={(assignment) => {
            setContractId(assignment.contractId)
            setMilestoneId(assignment.milestoneId)
            setSubmitted(false)
          }}
        />
      </section>

      {isAssignmentClosed ? (
        <Banner
          role="status"
          variant={
            selectedAssignment.status === "SUBMITTED"
              ? "success"
              : selectedAssignment.status === "EXPIRED"
                ? "danger"
                : "info"
          }
        >
          {selectedAssignment.status === "SUBMITTED"
            ? "Biên bản giám định cho đợt giao này đã được nộp. Không thể chỉnh sửa hoặc nộp lại."
            : selectedAssignment.status === "EXPIRED"
              ? "Phân công giám định này đã quá hạn nộp biên bản."
              : "Phân công giám định này đã bị huỷ. Không cần nộp biên bản."}
        </Banner>
      ) : (
        <>
          <InspectorEvidenceUploadSection
            contractId={contractId}
            milestoneId={milestoneId}
            assignmentSelected={selectedAssignment !== undefined}
            uploading={uploading}
            uploadedFile={uploadedFile}
            uploadError={uploadError}
            onContractIdChange={(value) => {
              setContractId(value)
              setSubmitted(false)
            }}
            onMilestoneIdChange={(value) => {
              setMilestoneId(value)
              setSubmitted(false)
            }}
            onFileUpload={(file) => void handleFileUpload(file)}
          />

          <InspectorReportSubmitSection
            reportFileId={reportFileId}
            draft={draft}
            submitting={submitting}
            uploading={uploading}
            submitError={submitError}
            submitted={submitted}
            onReportFileIdChange={setReportFileId}
            onDraftChange={setDraft}
            onSubmit={(event) => void handleSubmitReport(event)}
          />
        </>
      )}
    </div>
  )
}
