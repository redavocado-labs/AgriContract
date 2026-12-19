import { useState } from "react"
import type { UseQueryResult } from "@tanstack/react-query"
import { Banner } from "@/shared/ui/banner"
import { Skeleton } from "@/shared/ui/skeleton"
import {
  downloadKycDocument,
  kycDocumentErrorMessage,
  type KycDocument,
} from "../api/kyc-documents"
import { KycDocumentRow } from "./kyc-document-row"

interface KycReviewDocumentsProps {
  userId: string
  documentsQuery: UseQueryResult<KycDocument[], Error>
}

export function KycReviewDocuments({
  userId,
  documentsQuery,
}: KycReviewDocumentsProps) {
  const [viewingId, setViewingId] = useState<string | null>(null)
  const [viewError, setViewError] = useState<string | null>(null)

  const documents = documentsQuery.data ?? []

  async function handleView(doc: KycDocument) {
    setViewError(null)
    setViewingId(doc.documentId)
    try {
      const blob = await downloadKycDocument(userId, doc.documentId)
      const url = URL.createObjectURL(blob)
      window.open(url, "_blank", "noopener")
      window.setTimeout(() => URL.revokeObjectURL(url), 60_000)
    } catch (error) {
      setViewError(kycDocumentErrorMessage(error))
    } finally {
      setViewingId(null)
    }
  }

  return (
    <section
      className="overflow-hidden rounded-lg border border-border bg-surface"
      aria-labelledby="kyc-review-documents-title"
    >
      <div className="px-5 py-4">
        <h3
          id="kyc-review-documents-title"
          className="text-h2 font-bold text-text-primary"
        >
          Giấy tờ KYC
        </h3>
      </div>

      {viewError ? (
        <div className="border-t border-border-soft p-5">
          <Banner role="alert" variant="danger">
            {viewError}
          </Banner>
        </div>
      ) : null}

      {documentsQuery.isPending ? (
        <div
          className="space-y-3 border-t border-border-soft px-5 py-4"
          aria-busy="true"
        >
          <Skeleton className="h-14 w-full" />
          <Skeleton className="h-14 w-full" />
        </div>
      ) : documentsQuery.isError ? (
        <div className="border-t border-border-soft p-5">
          <Banner
            role="alert"
            variant="danger"
            actionLabel="Thử lại"
            onAction={() => void documentsQuery.refetch()}
          >
            {kycDocumentErrorMessage(documentsQuery.error)}
          </Banner>
        </div>
      ) : documents.length === 0 ? (
        <p className="border-t border-border-soft px-5 py-4 text-meta text-text-secondary">
          Người dùng chưa tải giấy tờ nào.
        </p>
      ) : (
        <ul className="list-none p-0">
          {documents.map((doc) => (
            <KycDocumentRow
              key={doc.documentId}
              document={doc}
              onView={(item) => void handleView(item)}
              viewing={viewingId === doc.documentId}
            />
          ))}
        </ul>
      )}
    </section>
  )
}
