import { Button } from "@/shared/ui/button"
import { StatusBadge } from "@/shared/ui/status-badge"
import { kycDocumentFileName, type KycDocument } from "../api/kyc-documents"
import {
  formatBytes,
  formatDocumentUploadedAt,
  KYC_DOCUMENT_TYPE_LABELS,
  kycDocumentStatusMeta,
} from "../lib/kyc-document-presentation"

interface KycDocumentRowProps {
  document: KycDocument
  onView: (doc: KycDocument) => void
  viewing: boolean
  onDelete?: (doc: KycDocument) => void
  deleting?: boolean
}

export function KycDocumentRow({
  document,
  onView,
  viewing,
  onDelete,
  deleting = false,
}: KycDocumentRowProps) {
  const statusMeta = kycDocumentStatusMeta[document.status]
  const canView = document.status === "READY"
  const fileName = kycDocumentFileName(document)
  const sizeLabel = formatBytes(document.sizeBytes)
  const uploadedLabel = formatDocumentUploadedAt(document.uploadedAt)

  return (
    <li className="border-t border-border-soft px-5 py-4">
      <div className="space-y-2">
        <div className="space-y-1">
          <p className="text-body-sm font-semibold text-text-primary">
            {KYC_DOCUMENT_TYPE_LABELS[document.type]}
          </p>
          <div>
            <StatusBadge variant={statusMeta.variant}>
              {statusMeta.label}
            </StatusBadge>
          </div>
          <p className="text-caption text-text-muted">
            <span className="break-all">{fileName}</span>
            {" · "}
            <span className="whitespace-nowrap">{sizeLabel}</span>
            {" · "}
            <span className="whitespace-nowrap">{uploadedLabel}</span>
          </p>
        </div>

        {document.status === "FAILED" ? (
          <p className="text-caption text-danger">
            {onDelete
              ? "Tệp không qua kiểm tra virus. Xoá và tải tệp khác."
              : "Tệp không qua kiểm tra virus."}
          </p>
        ) : null}

        {canView || onDelete ? (
          <div className="flex flex-wrap gap-2 pt-1">
            {canView ? (
              <Button
                type="button"
                variant="outline"
                className="w-full sm:w-auto"
                disabled={viewing || deleting}
                onClick={() => onView(document)}
              >
                <span className="ms text-base" aria-hidden="true">
                  visibility
                </span>
                <span>{viewing ? "Đang mở…" : "Xem"}</span>
              </Button>
            ) : null}
            {onDelete ? (
              <Button
                type="button"
                variant="destructive"
                className="w-full sm:w-auto"
                disabled={deleting || viewing}
                onClick={() => onDelete(document)}
              >
                <span>Xoá</span>
              </Button>
            ) : null}
          </div>
        ) : null}
      </div>
    </li>
  )
}
