import { useState } from "react"
import { parseApiError } from "@/shared/api/errors"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { SkeletonRow } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import {
  downloadMyPlotFile,
  plotFileDownloadError,
  type PlotFileRow,
} from "../api/inventory"
import { useMyPlotFiles } from "../hooks/use-seller-inventory"

const KIND_LABELS: Record<PlotFileRow["kind"], string> = {
  CADASTRAL_EXTRACT: "Trích lục địa chính",
  FIELD_PHOTO: "Ảnh thực địa",
}

const FILE_STATUS_META: Record<
  PlotFileRow["status"],
  { label: string; variant: "info" | "success" | "danger" }
> = {
  PROCESSING: { label: "Đang kiểm tra an toàn", variant: "info" },
  READY: { label: "Sẵn sàng tải", variant: "success" },
  FAILED: { label: "Không đạt kiểm tra", variant: "danger" },
}

export function PlotFilesSection({
  registryEntryId,
}: {
  registryEntryId: string
}) {
  const query = useMyPlotFiles(registryEntryId)
  const [downloadingId, setDownloadingId] = useState<string | null>(null)
  const [downloadError, setDownloadError] = useState<{
    fileId: string
    message: string
    retryable: boolean
  } | null>(null)

  async function handleDownload(file: PlotFileRow) {
    if (downloadingId) return
    setDownloadingId(file.fileId)
    setDownloadError(null)
    try {
      const ext =
        file.contentType === "application/pdf"
          ? "pdf"
          : file.contentType === "image/png"
            ? "png"
            : "jpg"
      await downloadMyPlotFile(
        registryEntryId,
        file.fileId,
        `${file.kind.toLowerCase()}-${file.fileId.slice(0, 8)}.${ext}`
      )
    } catch (error) {
      const parsed = parseApiError(error)
      setDownloadError({
        fileId: file.fileId,
        message: plotFileDownloadError(error),
        retryable: parsed.status === 503,
      })
    } finally {
      setDownloadingId(null)
    }
  }

  const files = query.data ?? []

  return (
    <section className="space-y-3 rounded-lg border border-border bg-surface p-5">
      <div className="space-y-1">
        <h2 className="text-h2 font-bold text-text-primary">
          Tệp đã nộp của lô đất
        </h2>
        <p className="text-caption text-text-secondary">
          Trích lục địa chính và ảnh thực địa đã tải lên cho lô đất này.
        </p>
      </div>

      {query.isPending ? (
        <div role="status" aria-label="Đang tải danh sách tệp lô đất" className="space-y-2">
          <SkeletonRow className="h-14" />
          <SkeletonRow className="h-14" />
        </div>
      ) : query.isError ? (
        <Banner role="alert" variant="danger">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span>Không tải được danh sách tệp của lô đất.</span>
            <Button
              type="button"
              variant="outline"
              onClick={() => void query.refetch()}
            >
              <span>Thử lại</span>
            </Button>
          </div>
        </Banner>
      ) : files.length === 0 ? (
        <p className="text-meta text-text-secondary">
          Chưa có tệp địa chính hoặc ảnh thực địa nào được nộp cho lô đất này.
        </p>
      ) : (
        <ul className="divide-y divide-border-soft rounded-md border border-border-soft">
          {files.map((file) => {
            const statusMeta = FILE_STATUS_META[file.status]
            const fileErr =
              downloadError?.fileId === file.fileId ? downloadError : null
            const busy = downloadingId === file.fileId

            return (
              <li key={file.fileId} className="space-y-2 px-4 py-3">
                <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
                  <div className="min-w-0 space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-body-sm font-semibold text-text-primary">
                        {KIND_LABELS[file.kind]}
                      </span>
                      <StatusBadge variant={statusMeta.variant}>
                        {statusMeta.label}
                      </StatusBadge>
                    </div>
                    <p className="text-caption text-text-secondary">
                      {`Tải lên lúc ${vietnamTime(file.uploadedAt)}`}
                    </p>
                  </div>

                  <Button
                    type="button"
                    variant="outline"
                    disabled={Boolean(downloadingId)}
                    onClick={() => void handleDownload(file)}
                    className="w-full sm:w-auto"
                  >
                    <span className="ms text-base" aria-hidden="true">
                      download
                    </span>
                    <span>{busy ? "Đang tải…" : "Tải xuống"}</span>
                  </Button>
                </div>

                {fileErr ? (
                  <Banner role="alert" variant="danger">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span>{fileErr.message}</span>
                      {fileErr.retryable ? (
                        <Button
                          type="button"
                          variant="outline"
                          onClick={() => void handleDownload(file)}
                        >
                          <span>Thử lại</span>
                        </Button>
                      ) : null}
                    </div>
                  </Banner>
                ) : null}
              </li>
            )
          })}
        </ul>
      )}
    </section>
  )
}
