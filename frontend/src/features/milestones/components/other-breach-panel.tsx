import { useRef, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import {
  breachActionError,
  type ParticipantRole,
} from "@/features/contracts"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EvidenceUploader } from "@/shared/ui/evidence-uploader"
import { RadioButton, RadioGroup } from "@/shared/ui/radio-group"
import { useToast } from "@/shared/ui/toast"
import {
  reportBreachCase,
  type MilestoneDetail,
} from "../api/milestones"
import { useEvidenceSlot, useMilestoneBreachCase } from "../hooks/use-milestone"
import { ALLOWED_BREACH_REPORT_STATUSES, isBreachPending } from "../lib/contest"
import { EvidenceGallery, Panel } from "./milestone-parts"

type OtherReasonCode =
  | "LATE_DELIVERY"
  | "SIDE_SELLING"
  | "WRONGFUL_REJECTION"

const ROLE_REASONS: Record<
  ParticipantRole,
  { code: OtherReasonCode; label: string }[]
> = {
  BUYER: [
    { code: "LATE_DELIVERY", label: "Giao trễ hạn" },
    { code: "SIDE_SELLING", label: "Bán hàng cam kết ra ngoài" },
  ],
  SELLER: [
    {
      code: "WRONGFUL_REJECTION",
      label: "Từ chối hàng không có căn cứ",
    },
  ],
}

export function OtherBreachPanel({
  detail,
  role,
}: {
  detail: MilestoneDetail
  role: ParticipantRole
}) {
  const m = detail.milestone
  const userId = useAuthStore((state) => state.userId)
  const cache = useQueryClient()
  const toast = useToast()
  const slot = useEvidenceSlot(detail)
  const breach = useMilestoneBreachCase(detail)

  const reasons = ROLE_REASONS[role]
  const [expanded, setExpanded] = useState(false)
  const [reasonCode, setReasonCode] = useState<OtherReasonCode>(
    reasons[0]!.code
  )
  const [severity, setSeverity] = useState<"MINOR" | "MATERIAL">("MATERIAL")
  const [files, setFiles] = useState<string[]>([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const lock = useRef(false)
  const keyRef = useRef<string | null>(null)

  const hasOpenBreach = Boolean(
    detail.breachCaseId &&
      (breach.isPending ||
        breach.isError ||
        (breach.data && isBreachPending(breach.data)))
  )
  if (!ALLOWED_BREACH_REPORT_STATUSES.has(m.status) || hasOpenBreach) {
    return null
  }

  const activeReason = reasons.some((r) => r.code === reasonCode)
    ? reasonCode
    : reasons[0]!.code

  const selected = [
    ...new Set([...files, ...(slot.fileId ? [slot.fileId] : [])]),
  ]
  const ready =
    !slot.pending && !(slot.item && !slot.fileId) && !busy

  async function refresh() {
    if (!userId) return
    await Promise.allSettled([
      cache.invalidateQueries({
        queryKey: ["milestone", userId, detail.contractId, m.milestoneId],
      }),
      cache.invalidateQueries({ queryKey: ["breach-case", detail.contractId] }),
      cache.invalidateQueries({ queryKey: ["contract", userId, detail.contractId] }),
      cache.invalidateQueries({ queryKey: ["arbitration"] }),
    ])
  }

  async function submit() {
    if (!ready || lock.current) return
    lock.current = true
    keyRef.current ??= newIdempotencyKey()
    setBusy(true)
    setError("")
    try {
      await reportBreachCase(
        detail.contractId,
        {
          milestoneId: m.milestoneId,
          allegedBreachingRole: role === "BUYER" ? "SELLER" : "BUYER",
          breachReasonCode: activeReason,
          severity,
          evidenceFileIds: selected,
        },
        keyRef.current
      )
      keyRef.current = null
      setFiles([])
      slot.clear()
      setExpanded(false)
      toast.add({
        title: "Đã gửi hồ sơ vi phạm chờ Trọng tài viên xem xét.",
        type: "success",
      })
      await refresh()
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) {
        keyRef.current = null
      }
      setError(breachActionError(failure))
      if (status === 409) {
        await refresh()
      }
    } finally {
      lock.current = false
      setBusy(false)
    }
  }

  return (
    <Panel
      title="Báo vi phạm khác"
      description="Gửi hồ sơ vi phạm hợp đồng trong đợt giao để Trọng tài viên xem xét và kết luận."
    >
      {!expanded ? (
        <Button
          variant="outline"
          className="w-full sm:w-auto"
          onClick={() => {
            setError("")
            setExpanded(true)
          }}
        >
          Báo vi phạm khác
        </Button>
      ) : (
        <form
          className="space-y-4"
          onSubmit={(event) => {
            event.preventDefault()
            void submit()
          }}
        >
          <div className="space-y-2">
            <p className="text-sm font-medium text-text-primary">Lý do vi phạm</p>
            <RadioGroup
              value={activeReason}
              onValueChange={(value) => setReasonCode(value as OtherReasonCode)}
              className="grid gap-2 sm:grid-cols-2"
            >
              {reasons.map((item) => (
                <div
                  key={item.code}
                  className="rounded-md border border-border bg-page-bg p-3"
                >
                  <RadioButton
                    value={item.code}
                    disabled={busy}
                    label={<span className="font-medium">{item.label}</span>}
                  />
                </div>
              ))}
            </RadioGroup>
          </div>

          <div className="space-y-2">
            <p className="text-sm font-medium text-text-primary">Mức độ</p>
            <RadioGroup
              value={severity}
              onValueChange={(value) =>
                setSeverity(value === "MINOR" ? "MINOR" : "MATERIAL")
              }
              className="grid gap-2 sm:grid-cols-2"
            >
              <div className="rounded-md border border-border bg-page-bg p-3">
                <RadioButton
                  value="MINOR"
                  disabled={busy}
                  label={<span className="font-medium">Nhẹ</span>}
                />
              </div>
              <div className="rounded-md border border-border bg-page-bg p-3">
                <RadioButton
                  value="MATERIAL"
                  disabled={busy}
                  label={<span className="font-medium">Nghiêm trọng</span>}
                />
              </div>
            </RadioGroup>
          </div>

          {files.length > 0 && (
            <div className="space-y-2">
              <EvidenceGallery detail={detail} role={role} fileIds={files} />
              <Button
                type="button"
                variant="ghost"
                disabled={busy}
                onClick={() => setFiles([])}
              >
                Bỏ các tệp đã chọn
              </Button>
            </div>
          )}

          {files.length < 10 && (
            <EvidenceUploader
              label="Bằng chứng (tải lên qua đợt giao)"
              value={slot.item}
              onSelect={slot.select}
              disabled={busy || slot.pending}
            />
          )}

          {slot.item && !slot.pending && (
            <Button
              type="button"
              variant="outline"
              disabled={busy}
              onClick={() => {
                if (slot.fileId) setFiles(selected)
                slot.clear()
              }}
            >
              {slot.fileId ? "Giữ tệp và chọn thêm" : "Bỏ tệp này"}
            </Button>
          )}

          <Banner variant="info">
            Trọng tài của nền tảng chỉ kết luận bên có lỗi và ảnh hưởng uy tín. Yêu cầu bồi thường tiền cho các lỗi này thực hiện qua trọng tài thương mại (VIAC) hoặc toà án; hồ sơ trên nền tảng được giữ làm bằng chứng.
          </Banner>

          {error && (
            <Banner role="alert" variant="danger">
              {error}
            </Banner>
          )}

          <div className="flex flex-wrap gap-2">
            <Button
              type="button"
              variant="outline"
              disabled={busy}
              onClick={() => setExpanded(false)}
            >
              Đóng
            </Button>
            <Button
              type="submit"
              variant="destructive-solid"
              disabled={!ready}
            >
              {busy ? "Đang gửi…" : "Gửi báo vi phạm"}
            </Button>
          </div>
        </form>
      )}
    </Panel>
  )
}
