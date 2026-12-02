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
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import {
  downloadEvidencePackageFile,
  type EvidencePackage,
  type EvidencePackageFileFormat,
} from "../api/eudr"
import {
  useContractEvidencePackages,
  useDecideEvidenceDocumentRequest,
  useEvidenceDocumentRequests,
  useRequestEvidenceOriginalDocuments,
} from "../hooks/use-eudr"
import { getEvidencePackageActions } from "../lib/available-actions"
import {
  docRequestStatusMeta,
  EUDR_DISCLAIMER,
  eudrStatusMeta,
  evidencePackageStatusMeta,
} from "../lib/presentation"

function PackageDocumentRequestsSection({
  contractId,
  pkg,
  roles,
}: {
  contractId: string
  pkg: EvidencePackage
  roles: readonly string[]
}) {
  const toast = useToast()
  const actions = getEvidencePackageActions(pkg, roles)
  const requestsQuery = useEvidenceDocumentRequests(
    pkg.packageId,
    pkg.kind === "MAIN"
  )
  const requestMutation = useRequestEvidenceOriginalDocuments(
    contractId,
    pkg.packageId
  )
  const decideMutation = useDecideEvidenceDocumentRequest(
    contractId,
    pkg.packageId
  )

  const [reason, setReason] = useState("")
  const [formOpen, setFormOpen] = useState(false)

  if (pkg.kind !== "MAIN") return null

  async function handleRequest(event: React.FormEvent) {
    event.preventDefault()
    const clean = reason.trim()
    if (clean.length < 10) {
      toast.add({
        title: "Lý do yêu cầu giấy tờ gốc cần ít nhất 10 ký tự.",
        type: "error",
      })
      return
    }
    try {
      await requestMutation.mutateAsync({ reason: clean })
      setReason("")
      setFormOpen(false)
      toast.add({
        title: "Đã gửi yêu cầu chia sẻ giấy tờ gốc tới bên bán.",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  async function handleDecide(requestId: string, approve: boolean) {
    try {
      await decideMutation.mutateAsync({ requestId, approve })
      toast.add({
        title: approve
          ? "Đã chấp thuận chia sẻ giấy tờ gốc — gói bổ sung ZIP đã được tạo."
          : "Đã từ chối yêu cầu chia sẻ giấy tờ gốc.",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  const requests = requestsQuery.data ?? []

  return (
    <div className="space-y-3 border-t border-border-soft pt-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="space-y-0.5">
          <div className="text-caption font-semibold text-text-primary">
            Yêu cầu chia sẻ giấy tờ gốc của lô đất
          </div>
          <p className="text-caption text-text-secondary">
            Gói chính không kèm bản chụp giấy tờ cá nhân. Bên mua có thể gửi yêu cầu nếu cơ quan EU yêu cầu đối chiếu; bên bán toàn quyền quyết định.
          </p>
        </div>
        {actions.canRequestOriginals ? (
          <Button
            type="button"
            variant="outline"
            onClick={() => setFormOpen((v) => !v)}
          >
            <span>{formOpen ? "Đóng yêu cầu" : "Yêu cầu giấy tờ gốc"}</span>
          </Button>
        ) : null}
      </div>

      {formOpen && actions.canRequestOriginals ? (
        <form
          onSubmit={(event) => void handleRequest(event)}
          className="grid gap-3 rounded-md border border-border-soft bg-surface-subtle p-4 md:grid-cols-[minmax(0,1fr)_auto] md:items-end"
        >
          <TextInput
            id={`orig-doc-reason-${pkg.packageId}`}
            label="Lý do yêu cầu giấy tờ gốc"
            required
            placeholder="VD: Cơ quan thẩm quyền EU yêu cầu đối chiếu bản gốc sổ đỏ của lô đất"
            value={reason}
            onChange={(event) => setReason(event.target.value)}
          />
          <Button type="submit" disabled={requestMutation.isPending}>
            <span>
              {requestMutation.isPending ? "Đang gửi…" : "Gửi yêu cầu"}
            </span>
          </Button>
        </form>
      ) : null}

      {requests.length > 0 ? (
        <div className="divide-y divide-border-soft rounded-md border border-border-soft">
          {requests.map((req) => {
            const meta = docRequestStatusMeta(req.status)
            return (
              <div
                key={req.requestId}
                className="flex flex-wrap items-center justify-between gap-3 px-4 py-3 text-caption"
              >
                <div className="min-w-0 space-y-0.5">
                  <div className="font-semibold text-text-primary">
                    {req.reason}
                  </div>
                  <div className="text-text-muted">
                    {`Gửi lúc ${vietnamTime(req.requestedAt).replace(" (giờ Việt Nam)", "")}`}
                  </div>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <StatusBadge variant={meta.variant}>{meta.label}</StatusBadge>
                  {req.status === "PENDING" && actions.canDecideRequests ? (
                    <>
                      <Button
                        type="button"
                        variant="outline"
                        disabled={decideMutation.isPending}
                        onClick={() => void handleDecide(req.requestId, false)}
                      >
                        <span>Từ chối</span>
                      </Button>
                      <Button
                        type="button"
                        disabled={decideMutation.isPending}
                        onClick={() => void handleDecide(req.requestId, true)}
                      >
                        <span>Chấp thuận chia sẻ</span>
                      </Button>
                    </>
                  ) : null}
                </div>
              </div>
            )
          })}
        </div>
      ) : null}
    </div>
  )
}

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
