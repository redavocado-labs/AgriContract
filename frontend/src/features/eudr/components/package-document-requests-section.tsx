import { useState } from "react"

import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Button } from "@/shared/ui/button"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import type { EvidencePackage } from "../api/eudr"
import {
  useDecideEvidenceDocumentRequest,
  useEvidenceDocumentRequests,
  useRequestEvidenceOriginalDocuments,
} from "../hooks/use-eudr"
import { getEvidencePackageActions } from "../lib/available-actions"
import { docRequestStatusMeta, eudrError } from "../lib/presentation"

export function PackageDocumentRequestsSection({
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
    if (clean.length > 1000) {
      toast.add({
        title: "Lý do yêu cầu giấy tờ gốc tối đa 1.000 ký tự.",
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
      toast.add({ title: eudrError(err), type: "error" })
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
      toast.add({ title: eudrError(err), type: "error" })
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
            maxLength={1000}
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
