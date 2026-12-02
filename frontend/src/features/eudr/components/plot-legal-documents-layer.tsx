import { useState } from "react"

import { parseApiError } from "@/shared/api/errors"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Button } from "@/shared/ui/button"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import type { PlotLegalDocument } from "../api/eudr"
import { useUploadPlotLegalDocument } from "../hooks/use-eudr"
import { LEGAL_DOC_KIND_LABEL } from "../lib/presentation"

interface PlotLegalDocumentsLayerProps {
  registryEntryId: string
  legalDocuments: PlotLegalDocument[]
}

export function PlotLegalDocumentsLayer({
  registryEntryId,
  legalDocuments,
}: PlotLegalDocumentsLayerProps) {
  const toast = useToast()
  const uploadMutation = useUploadPlotLegalDocument(registryEntryId)
  const [uploadOpen, setUploadOpen] = useState(false)
  const [docKind, setDocKind] = useState<
    "LAND_USE_CERTIFICATE" | "LOCAL_AUTHORITY_LETTER"
  >("LAND_USE_CERTIFICATE")
  const [selectedFile, setSelectedFile] = useState<File | null>(null)

  async function handleUpload(event: React.FormEvent) {
    event.preventDefault()
    if (!selectedFile) return
    if (selectedFile.size > 10 * 1024 * 1024) {
      toast.add({ title: "Tệp vượt quá giới hạn 10 MB.", type: "error" })
      return
    }
    try {
      await uploadMutation.mutateAsync({ kind: docKind, file: selectedFile })
      setSelectedFile(null)
      setUploadOpen(false)
      toast.add({
        title: "Đã tải lên giấy tờ pháp lý đất cho lô.",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  return (
    <div className="space-y-3 py-4">
      <div className="grid gap-2 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
        <div className="space-y-0.5">
          <div className="text-meta font-semibold text-text-primary">
            Tầng 3 — Giấy tờ pháp lý sử dụng đất
          </div>
          <p className="text-caption text-text-secondary">
            Chỉ chia sẻ với bên mua khi bạn chấp thuận trong gói bằng chứng hợp đồng.
          </p>
        </div>
        <Button
          type="button"
          variant="outline"
          onClick={() => setUploadOpen((v) => !v)}
        >
          <span className="ms text-base" aria-hidden="true">
            {uploadOpen ? "close" : "upload_file"}
          </span>
          <span>{uploadOpen ? "Đóng tải tệp" : "Nộp giấy tờ pháp lý"}</span>
        </Button>
      </div>

      {legalDocuments.length > 0 ? (
        <div className="divide-y divide-border-soft rounded-md border border-border-soft">
          {legalDocuments.map((doc) => (
            <div
              key={doc.fileId}
              className="flex flex-wrap items-center justify-between gap-2 px-3.5 py-2.5 text-caption"
            >
              <div className="space-y-0.5">
                <div className="font-semibold text-text-primary">
                  {LEGAL_DOC_KIND_LABEL[doc.kind]}
                </div>
                <div className="text-text-muted">
                  {`Tải lên ${vietnamTime(doc.uploadedAt).replace(" (giờ Việt Nam)", "")}`}
                </div>
              </div>
              <StatusBadge
                variant={
                  doc.checkedAgainstPlot === true
                    ? "success"
                    : doc.checkedAgainstPlot === false
                      ? "danger"
                      : "neutral"
                }
              >
                {doc.checkedAgainstPlot === true
                  ? "Đã đối chiếu khớp lô"
                  : doc.checkedAgainstPlot === false
                    ? "Chưa khớp lô"
                    : "Chờ đối chiếu"}
              </StatusBadge>
            </div>
          ))}
        </div>
      ) : null}

      {uploadOpen ? (
        <form
          onSubmit={(event) => void handleUpload(event)}
          className="space-y-3 rounded-md border border-border-soft bg-surface-subtle p-4"
        >
          <SegmentedControl
            options={[
              { key: "LAND_USE_CERTIFICATE", label: "Sổ đỏ / GCN QSDĐ" },
              { key: "LOCAL_AUTHORITY_LETTER", label: "Xác nhận địa phương" },
            ]}
            value={docKind}
            onChange={(next) =>
              setDocKind(
                next as "LAND_USE_CERTIFICATE" | "LOCAL_AUTHORITY_LETTER"
              )
            }
            aria-label="Loại giấy tờ pháp lý đất"
          />
          <div className="grid gap-3 md:grid-cols-[minmax(0,1fr)_auto] md:items-center">
            <label className="flex min-h-11 cursor-pointer items-center gap-2.5 rounded-md border border-dashed border-border bg-surface px-3.5 py-2 text-caption text-text-secondary hover:bg-surface-muted">
              <span className="ms text-base text-primary">attach_file</span>
              <span className="truncate">
                {selectedFile
                  ? selectedFile.name
                  : "Chọn tệp PDF, JPG hoặc PNG (tối đa 10 MB)"}
              </span>
              <input
                type="file"
                accept=".pdf,.jpg,.jpeg,.png"
                aria-label="Chọn tệp giấy tờ pháp lý đất"
                className="sr-only"
                onChange={(event) =>
                  setSelectedFile(event.target.files?.[0] ?? null)
                }
              />
            </label>
            <Button
              type="submit"
              disabled={!selectedFile || uploadMutation.isPending}
            >
              <span>
                {uploadMutation.isPending ? "Đang tải lên…" : "Tải giấy tờ lên"}
              </span>
            </Button>
          </div>
        </form>
      ) : null}
    </div>
  )
}
