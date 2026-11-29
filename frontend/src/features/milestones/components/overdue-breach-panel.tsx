import { useRef, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import {
  breachActionError,
  type ParticipantRole,
} from "@/features/contracts"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { useToast } from "@/shared/ui/toast"
import {
  reportBreachCase,
  type MilestoneDetail,
} from "../api/milestones"
import { useMilestoneBreachCase } from "../hooks/use-milestone"
import { isBreachPending } from "../lib/contest"
import { isVietnamDayPassed } from "../lib/presentation"
import { Panel } from "./milestone-parts"

export function OverdueBreachPanel({
  detail,
  role,
}: {
  detail: MilestoneDetail
  role: ParticipantRole
}) {
  const m = detail.milestone
  const d = detail.sellerDeclaration
  const userId = useAuthStore((state) => state.userId)
  const cache = useQueryClient()
  const toast = useToast()
  const breach = useMilestoneBreachCase(detail)

  const [open, setOpen] = useState(false)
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

  const canReportNonDelivery =
    role === "BUYER" &&
    m.status === "IN_PROGRESS" &&
    !hasOpenBreach &&
    isVietnamDayPassed(m.effectiveDeliveryDeadline)

  const canReportFailureToReceive =
    role === "SELLER" &&
    m.status === "SELLER_WEIGHED" &&
    !hasOpenBreach &&
    d?.buyerReceiveWindowClosesAt != null &&
    Date.parse(d.buyerReceiveWindowClosesAt) <= Date.now()

  if (!canReportNonDelivery && !canReportFailureToReceive) return null

  const hasDeliveryCert = Boolean(d?.deliveryCertificateFileId)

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
    if (lock.current) return
    lock.current = true
    keyRef.current ??= newIdempotencyKey()
    setBusy(true)
    setError("")
    try {
      const evidenceFileIds = canReportFailureToReceive && d
        ? [
            d.sellerEvidenceFileId,
            ...(d.deliveryCertificateFileId ? [d.deliveryCertificateFileId] : []),
          ]
        : []
      const created = await reportBreachCase(
        detail.contractId,
        {
          milestoneId: m.milestoneId,
          allegedBreachingRole: canReportNonDelivery ? "SELLER" : "BUYER",
          breachReasonCode: canReportNonDelivery
            ? "NON_DELIVERY"
            : "FAILURE_TO_RECEIVE",
          severity: "MATERIAL",
          evidenceFileIds,
        },
        keyRef.current
      )
      keyRef.current = null
      setOpen(false)
      if (canReportNonDelivery) {
        toast.add({
          title: "Đã ghi nhận vi phạm không giao hàng (chờ hết hạn phản đối 2 ngày làm việc)",
          type: "success",
        })
      } else if (created.status === "REPORTED") {
        toast.add({
          title: "Chưa có chứng từ giao hàng, hồ sơ chuyển Arbitrator xem xét.",
          type: "info",
        })
      } else {
        toast.add({
          title: "Đã ghi nhận vi phạm không nhận hàng (chờ hết hạn phản đối 2 ngày làm việc)",
          type: "success",
        })
      }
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
      title={
        canReportNonDelivery
          ? "Quá hạn giao hàng"
          : "Quá hạn bên mua nhận hàng"
      }
      description={
        canReportNonDelivery
          ? `Đã qua hạn giao cuối ${vietnamTime(m.effectiveDeliveryDeadline)} mà bên bán chưa cân giao hàng.`
          : `Đã qua hạn nhận hàng (${vietnamTime(d!.buyerReceiveWindowClosesAt!)}) mà bên mua chưa ghi nhận cân.`
      }
    >
      {error && !open && (
        <Banner role="alert" variant="danger">
          {error}
        </Banner>
      )}
      <Button
        variant="destructive-solid"
        className="w-full sm:w-auto"
        onClick={() => {
          setError("")
          setOpen(true)
        }}
      >
        {canReportNonDelivery
          ? "Seller không giao hàng"
          : "Buyer không nhận hàng"}
      </Button>

      <Modal
        open={open}
        onOpenChange={(next) => !busy && setOpen(next)}
        title={
          canReportNonDelivery
            ? "Báo bên bán không giao hàng?"
            : "Báo bên mua không nhận hàng?"
        }
        titleClassName="text-danger"
        footer={
          <>
            <Button
              variant="outline"
              disabled={busy}
              onClick={() => setOpen(false)}
            >
              Đóng
            </Button>
            <Button
              variant="destructive-solid"
              disabled={busy}
              onClick={() => void submit()}
            >
              {busy ? "Đang gửi…" : "Xác nhận báo vi phạm"}
            </Button>
          </>
        }
      >
        <div className="space-y-2.5">
          {canReportNonDelivery ? (
            <p>
              Hệ thống sẽ kết luận seller vi phạm thời hạn giao. Sau 2 ngày làm việc nếu seller không phản đối, tiền đợt được hoàn cho bạn và seller chịu phạt theo hợp đồng.
            </p>
          ) : hasDeliveryCert ? (
            <p>
              Bạn đã nộp chứng từ giao hàng: hệ thống sẽ tự kết luận bên mua vi phạm hạn nhận hàng. Sau 2 ngày làm việc nếu bên mua không phản đối, tiền đợt trả cho bạn theo số bạn đã cân (phần dư hoàn bên mua, không phạt tiền bên mua, chỉ hạ uy tín bên mua).
            </p>
          ) : (
            <p>
              Bạn mới nộp phiếu cân, chưa có chứng từ giao hàng: hồ sơ sẽ được chuyển Trọng tài viên xem xét bằng chứng bổ sung trước khi kết luận.
            </p>
          )}
          {error && (
            <Banner role="alert" variant="danger">
              {error}
            </Banner>
          )}
        </div>
      </Modal>
    </Panel>
  )
}
