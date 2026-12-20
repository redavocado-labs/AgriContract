import { useState } from "react"
import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { Skeleton } from "@/shared/ui/skeleton"
import { useToast } from "@/shared/ui/toast"
import {
  downloadMyKycDocument,
  kycDocumentErrorMessage,
  type KycDocument,
  type KycDocumentType,
} from "../api/kyc-documents"
import {
  useDeleteMyKycDocument,
  useMyKycDocuments,
  useResubmitMyKyc,
  useUploadMyKycDocument,
} from "../hooks/use-kyc-documents"
import {
  getKycDocumentActions,
  getKycProfileBanner,
  isResubmitApplicable,
} from "../lib/kyc-document-actions"
import { KycDocumentRow } from "./kyc-document-row"
import { KycDocumentUpload } from "./kyc-document-upload"

interface KycDocumentsPanelProps {
  verificationStatus: string | null
  onProfileChanged?: () => void
}

export function KycDocumentsPanel({
  verificationStatus,
  onProfileChanged,
}: KycDocumentsPanelProps) {
  const toast = useToast()
  const documentsQuery = useMyKycDocuments()
  const uploadMutation = useUploadMyKycDocument(onProfileChanged)
  const deleteMutation = useDeleteMyKycDocument(onProfileChanged)
  const resubmitMutation = useResubmitMyKyc(onProfileChanged)

  const [actionError, setActionError] = useState<string | null>(null)
  const [viewingId, setViewingId] = useState<string | null>(null)
  const [deleteTarget, setDeleteTarget] = useState<KycDocument | null>(null)
  const [resubmitKey, setResubmitKey] = useState<string | null>(null)

  const documents = documentsQuery.data ?? []
  const actions = getKycDocumentActions(verificationStatus, documents)
  const profileBanner = documentsQuery.isPending
    ? null
    : getKycProfileBanner(verificationStatus, actions.hasReadyBusinessLicense)
  const showResubmit = isResubmitApplicable(verificationStatus)

  async function handleUpload(
    file: File,
    type: KycDocumentType,
    idempotencyKey: string
  ) {
    setActionError(null)
    try {
      await uploadMutation.mutateAsync({ file, type, idempotencyKey })
      toast.add({
        title: "Đã tải lên. Hệ thống đang kiểm tra virus tệp.",
        type: "success",
      })
    } catch (error) {
      setActionError(kycDocumentErrorMessage(error))
      throw error
    }
  }

  async function handleView(doc: KycDocument) {
    setActionError(null)
    setViewingId(doc.documentId)
    try {
      const blob = await downloadMyKycDocument(doc.documentId)
      const url = URL.createObjectURL(blob)
      window.open(url, "_blank", "noopener")
      window.setTimeout(() => URL.revokeObjectURL(url), 60_000)
    } catch (error) {
      setActionError(kycDocumentErrorMessage(error))
    } finally {
      setViewingId(null)
    }
  }

  async function handleConfirmDelete() {
    if (!deleteTarget) return
    setActionError(null)
    try {
      await deleteMutation.mutateAsync(deleteTarget.documentId)
      setDeleteTarget(null)
      toast.add({ title: "Đã xoá giấy tờ.", type: "success" })
    } catch (error) {
      setDeleteTarget(null)
      setActionError(kycDocumentErrorMessage(error))
    }
  }

  async function handleResubmit() {
    setActionError(null)
    const key = resubmitKey ?? newIdempotencyKey()
    if (!resubmitKey) setResubmitKey(key)
    try {
      await resubmitMutation.mutateAsync(key)
      setResubmitKey(null)
      toast.add({
        title: "Đã gửi lại hồ sơ. Hồ sơ quay lại hàng chờ duyệt.",
        type: "success",
      })
    } catch (error) {
      setActionError(kycDocumentErrorMessage(error))
    }
  }

  return (
    <section
      className="overflow-hidden rounded-lg border border-border bg-surface"
      aria-labelledby="kyc-documents-title"
    >
      <div className="space-y-1 px-5 py-4">
        <h2
          id="kyc-documents-title"
          className="text-h2 font-bold text-text-primary"
        >
          Giấy tờ doanh nghiệp
        </h2>
        <p className="text-caption text-text-secondary">
          Cần ít nhất một giấy phép kinh doanh để Điều phối viên duyệt hồ sơ.
          Nhận PDF, JPG, PNG tối đa 10 MB, tối đa 10 tệp.
        </p>
      </div>

      <div className="space-y-4 border-t border-border-soft p-5">
        {profileBanner ? (
          <Banner variant={profileBanner.variant}>
            {profileBanner.message}
          </Banner>
        ) : null}

        {actions.canUpload ? (
          <KycDocumentUpload
            disabled={deleteMutation.isPending || resubmitMutation.isPending}
            isUploading={uploadMutation.isPending}
            onUpload={handleUpload}
          />
        ) : actions.uploadBlockedReason ? (
          <p className="text-caption text-text-secondary">
            {actions.uploadBlockedReason}
          </p>
        ) : null}

        {actionError ? (
          <Banner role="alert" variant="danger">
            {actionError}
          </Banner>
        ) : null}

        {documentsQuery.isError ? (
          <Banner
            role="alert"
            variant="danger"
            actionLabel="Thử lại"
            onAction={() => void documentsQuery.refetch()}
          >
            {kycDocumentErrorMessage(documentsQuery.error)}
          </Banner>
        ) : null}
      </div>

      {documentsQuery.isPending ? (
        <div
          className="space-y-3 border-t border-border-soft px-5 py-4"
          aria-busy="true"
        >
          <Skeleton className="h-14 w-full" />
          <Skeleton className="h-14 w-full" />
        </div>
      ) : documentsQuery.isError ? null : documents.length === 0 ? (
        <p className="border-t border-border-soft px-5 py-4 text-meta text-text-secondary">
          Chưa có giấy tờ nào. Tải giấy phép kinh doanh để bắt đầu.
        </p>
      ) : (
        <ul className="list-none p-0">
          {documents.map((doc) => (
            <KycDocumentRow
              key={doc.documentId}
              document={doc}
              onView={(item) => void handleView(item)}
              viewing={viewingId === doc.documentId}
              onDelete={
                actions.canDelete ? (item) => setDeleteTarget(item) : undefined
              }
              deleting={
                deleteMutation.isPending &&
                deleteTarget?.documentId === doc.documentId
              }
            />
          ))}
        </ul>
      )}

      {showResubmit ? (
        <div className="space-y-2 border-t border-border-soft p-5">
          {!actions.hasReadyBusinessLicense ? (
            <p className="text-caption text-text-secondary">
              Cần một giấy phép kinh doanh ở trạng thái Sẵn sàng trước khi gửi
              lại.
            </p>
          ) : null}
          <Button
            type="button"
            size="lg"
            className="w-full"
            disabled={!actions.canResubmit || resubmitMutation.isPending}
            onClick={() => void handleResubmit()}
          >
            <span>
              {resubmitMutation.isPending ? "Đang gửi lại…" : "Gửi lại hồ sơ"}
            </span>
          </Button>
        </div>
      ) : null}

      <Modal
        open={Boolean(deleteTarget)}
        onOpenChange={(open) => {
          if (!open && !deleteMutation.isPending) setDeleteTarget(null)
        }}
        size="sm"
        title="Xoá giấy tờ này?"
        footer={
          <>
            <Button
              type="button"
              variant="outline"
              disabled={deleteMutation.isPending}
              onClick={() => setDeleteTarget(null)}
            >
              <span>Đóng</span>
            </Button>
            <Button
              type="button"
              variant="destructive"
              disabled={deleteMutation.isPending}
              onClick={() => void handleConfirmDelete()}
            >
              <span>{deleteMutation.isPending ? "Đang xoá…" : "Xoá"}</span>
            </Button>
          </>
        }
      >
        <p>Tệp sẽ bị xoá khỏi hồ sơ. Thao tác không hoàn tác.</p>
      </Modal>
    </section>
  )
}
