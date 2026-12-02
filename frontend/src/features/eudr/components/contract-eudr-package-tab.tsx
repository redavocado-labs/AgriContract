import { useState } from "react"

import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import {
  downloadEvidencePackageFile,
  type EvidencePackageFileFormat,
} from "../api/eudr"
import { useContractEvidencePackages } from "../hooks/use-eudr"
import { getEvidencePackageActions } from "../lib/available-actions"
import {
  EUDR_DISCLAIMER,
  eudrStatusMeta,
  evidencePackageStatusMeta,
} from "../lib/presentation"
import { PackageDocumentRequestsSection } from "./package-document-requests-section"

export function ContractEudrPackageTab({
  contractId,
  active,
}: {
  contractId: string
  active: boolean
}) {
  const { roles } = useAuthStore()
  const toast = useToast()
  const query = useContractEvidencePackages(contractId, active)
  const [downloadingKey, setDownloadingKey] = useState<string | null>(null)

  async function handleDownload(
    packageId: string,
    format: EvidencePackageFileFormat
  ) {
    const key = `${packageId}:${format}`
    setDownloadingKey(key)
    try {
      const blob = await downloadEvidencePackageFile(packageId, format)
      const url = URL.createObjectURL(blob)
      const a = document.createElement("a")
      const ext =
        format === "PDF"
          ? "pdf"
          : format === "GEOJSON"
            ? "geojson"
            : format === "CSV"
              ? "csv"
              : "zip"
      a.href = url
      a.download = `eudr-package-${packageId.slice(0, 8)}.${ext}`
      document.body.appendChild(a)
      a.click()
      a.remove()
      URL.revokeObjectURL(url)
      toast.add({ title: `Đã tải tệp ${format}.`, type: "success" })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    } finally {
      setDownloadingKey(null)
    }
  }

  if (query.isPending) {
    return <Skeleton className="h-48 w-full rounded-lg" />
  }

  if (query.isError) {
    return (
      <ErrorState
        error={query.error}
        title="Chưa tải được gói bằng chứng EUDR"
        onRetry={() => void query.refetch()}
      />
    )
  }

  const packages = query.data ?? []

  if (packages.length === 0) {
    return (
      <EmptyState
        icon="verified"
        title="Chưa có gói bằng chứng EUDR"
        description="Gói bằng chứng EUDR sẽ được đóng băng tự động ngay khi hợp đồng hoàn tất ký kết."
      />
    )
  }

  return (
    <div className="space-y-4">
      <Banner variant="info">{EUDR_DISCLAIMER}</Banner>

      {packages.map((pkg) => {
        const statusMeta = evidencePackageStatusMeta(pkg.status)
        const freezeMeta = eudrStatusMeta(pkg.eudrStatusAtFreeze)
        const actions = getEvidencePackageActions(pkg, roles)

        return (
          <article
            key={pkg.packageId}
            className="space-y-4 rounded-lg border border-border bg-surface p-5"
          >
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div className="space-y-1">
                <h3 className="text-h3 font-bold text-text-primary">
                  {pkg.kind === "ORIGINAL_DOCUMENTS_SUPPLEMENT"
                    ? "Gói bổ sung giấy tờ gốc (ZIP)"
                    : "Gói bằng chứng EUDR chính thức"}
                </h3>
                <p className="text-caption text-text-secondary">
                  {`Đóng băng lúc ${vietnamTime(pkg.frozenAt).replace(" (giờ Việt Nam)", "")} · Kết luận tại thời điểm đóng băng: ${freezeMeta.label}`}
                </p>
              </div>
              <StatusBadge variant={statusMeta.variant}>
                {statusMeta.label}
              </StatusBadge>
            </div>

            <div className="space-y-1">
              <div className="text-caption font-medium text-text-secondary">
                Mã băm toàn vẹn gói bằng chứng (SHA-256)
              </div>
              <ContentHashDisplay
                hash={pkg.packageHash}
                className="max-w-full break-all"
              />
            </div>

            {actions.canDownloadBaseFiles ? (
              <div className="flex flex-wrap gap-2">
                {(["PDF", "GEOJSON", "CSV"] as const).map((fmt) => (
                  <Button
                    key={fmt}
                    type="button"
                    variant={fmt === "PDF" ? "default" : "outline"}
                    disabled={downloadingKey === `${pkg.packageId}:${fmt}`}
                    onClick={() => void handleDownload(pkg.packageId, fmt)}
                  >
                    <span className="ms text-base">download</span>
                    <span>
                      {downloadingKey === `${pkg.packageId}:${fmt}`
                        ? "Đang tải…"
                        : `Tải ${fmt}`}
                    </span>
                  </Button>
                ))}
              </div>
            ) : null}

            {actions.canDownloadOriginalsZip ? (
              <div className="flex flex-wrap gap-2">
                <Button
                  type="button"
                  disabled={
                    downloadingKey === `${pkg.packageId}:ORIGINALS_ZIP`
                  }
                  onClick={() =>
                    void handleDownload(pkg.packageId, "ORIGINALS_ZIP")
                  }
                >
                  <span className="ms text-base">folder_zip</span>
                  <span>Tải ZIP giấy tờ gốc</span>
                </Button>
              </div>
            ) : null}

            <PackageDocumentRequestsSection
              contractId={contractId}
              pkg={pkg}
              roles={roles}
            />
          </article>
        )
      })}
    </div>
  )
}
