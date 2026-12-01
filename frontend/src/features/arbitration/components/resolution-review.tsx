import { useRef, useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { Link } from "react-router-dom"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { Modal } from "@/shared/ui/modal"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import {
  breachActionError,
  breachReasonLabel,
  decisionSourceLabels,
} from "@/features/contracts"
import { Level2StatusCard } from "@/features/level2-inspection"
import {
  approveComputedResolution,
  breachStatusLabel,
  displayKg,
  EvidenceGallery,
  getMilestoneDetail,
  issueTypeLabel,
  MilestoneDeltas,
  resolveBreachCase,
  reviewBreachCase,
  type BreachCase,
} from "@/features/milestones"
import { RadioButton, RadioGroup } from "@/shared/ui/radio-group"

const dispositionLabel = {
  CONFORMING: "Đạt chất lượng",
  PARTIALLY_CONFORMING: "Đạt một phần",
  NON_CONFORMING: "Không đạt",
} as const
const roleLabel = { BUYER: "Bên mua", SELLER: "Bên bán" } as const
const requestedByLabel = {
  BUYER: "Bên mua",
  SELLER: "Bên bán",
  SYSTEM: "Hệ thống tự động mở",
} as const

/**
 * D81: the Arbitrator approves the result computed from the confirmed Level 1.5
 * report. No figure is editable; the request equals computedResolution.
 */
export function ResolutionReview({
  breachCase,
  onApproved,
}: {
  breachCase: BreachCase
  onApproved?: () => void
}) {
  const toast = useToast()
  const cache = useQueryClient()
  const currentUserId = useAuthStore((s) => s.userId)
  const [open, setOpen] = useState(false)
  const [directOpen, setDirectOpen] = useState(false)
  const [directFault, setDirectFault] = useState<"SELLER" | "BUYER" | "NONE">(
    breachCase.allegedBreachingRole ?? "SELLER"
  )
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const lock = useRef(false)
  const keys = useRef<{ review: string; resolve: string } | null>(null)
  const resolution = breachCase.computedResolution
  const milestone = useQuery({
    queryKey: [
      "milestone-arbitration",
      breachCase.contractId,
      breachCase.milestoneId,
    ],
    queryFn: ({ signal }) =>
      getMilestoneDetail(
        breachCase.contractId,
        breachCase.milestoneId!,
        signal
      ),
    enabled: !!breachCase.milestoneId,
    retry: false,
  })
  async function approve() {
    if (!resolution || lock.current || breachCase.status === "RESOLVED") return
    lock.current = true
    keys.current ??= {
      review: newIdempotencyKey(),
      resolve: newIdempotencyKey(),
    }
    setBusy(true)
    setError("")
    try {
      if (breachCase.status === "REPORTED")
        await reviewBreachCase(
          breachCase.contractId,
          breachCase.breachCaseId,
          keys.current.review
        )
      await approveComputedResolution(
        breachCase,
        resolution,
        keys.current.resolve
      )
      keys.current = null
      setOpen(false)
      toast.add({ title: "Đã duyệt kết quả giám định", type: "success" })
      onApproved?.()
    } catch (failure) {
      setError(breachActionError(failure))
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) keys.current = null
    } finally {
      await Promise.all([
        cache.invalidateQueries({ queryKey: ["arbitration"] }),
        cache.invalidateQueries({ queryKey: ["breach-case", breachCase.contractId] }),
        cache.invalidateQueries({ queryKey: ["milestone"] }),
      ])
      lock.current = false
      setBusy(false)
    }
  }
  async function resolveDirect() {
    if (lock.current || breachCase.status === "RESOLVED") return
    lock.current = true
    keys.current ??= {
      review: newIdempotencyKey(),
      resolve: newIdempotencyKey(),
    }
    setBusy(true)
    setError("")
    try {
      if (breachCase.status === "REPORTED") {
        await reviewBreachCase(
          breachCase.contractId,
          breachCase.breachCaseId,
          keys.current.review
        )
      }
      await resolveBreachCase(
        breachCase,
        {
          finalBreachingRole: directFault === "NONE" ? null : directFault,
          decisionSource: "ARBITRATOR",
          evidenceRefs: breachCase.evidenceFileIds,
        },
        keys.current.resolve
      )
      keys.current = null
      setDirectOpen(false)
      toast.add({ title: "Đã ghi nhận quyết định vi phạm", type: "success" })
      onApproved?.()
    } catch (failure) {
      setError(breachActionError(failure))
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) keys.current = null
    } finally {
      await Promise.all([
        cache.invalidateQueries({ queryKey: ["arbitration"] }),
        cache.invalidateQueries({ queryKey: ["breach-case", breachCase.contractId] }),
        cache.invalidateQueries({ queryKey: ["milestone"] }),
      ])
      lock.current = false
      setBusy(false)
    }
  }
  const d = milestone.data
  const isInspectionDispute =
    Boolean(resolution) ||
    Boolean(d?.flag) ||
    Boolean(breachCase.contestTier) ||
    breachCase.decisionSource === "INSPECTOR_L1_5" ||
    breachCase.decisionSource === "INSPECTOR_L2"
  const sameArbitratorLocked =
    !isInspectionDispute &&
    breachCase.contestStatus === "CONTESTED" &&
    breachCase.decisionSource !== "SYSTEM" &&
    Boolean(breachCase.resolvedBy) &&
    breachCase.resolvedBy === currentUserId
  const directArbitrable =
    !isInspectionDispute &&
    breachCase.status !== "RESOLVED" &&
    d != null &&
    !sameArbitratorLocked
  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <h2 className="text-lg">
            {resolution
              ? issueTypeLabel[resolution.issueType]
              : breachReasonLabel(breachCase.breachReasonCode)}
            {d && ` · Đợt ${d.milestone.milestoneIndex}`}
          </h2>
          <p className="text-sm text-text-secondary">
            Hợp đồng{" "}
            <span className="font-mono text-text-primary">
              {breachCase.contractId.slice(0, 8)}
            </span>
            {" · "}mở lúc {vietnamTime(breachCase.reportedAt)}
          </p>
        </div>
        <StatusBadge
          variant={breachCase.status === "RESOLVED" ? "success" : "warning"}
        >
          {breachStatusLabel[breachCase.status]}
        </StatusBadge>
      </div>
      <KeyValueList
        items={[
          {
            label: "Lý do vi phạm",
            value: breachReasonLabel(breachCase.breachReasonCode),
          },
          {
            label: "Khởi tạo bởi",
            value: requestedByLabel[breachCase.requestedBy],
          },
          ...(breachCase.decisionSource
            ? [
                {
                  label: "Nguồn quyết định",
                  value: decisionSourceLabels[breachCase.decisionSource],
                },
              ]
            : []),
        ]}
      />
      {breachCase.breachReasonCode === "SHORTFALL" && breachCase.requestedBy === "SYSTEM" && (
        <Banner variant="info">
          Đợt giao đã tất toán tiền theo số thực giao. Hồ sơ tự mở do giao thiếu vượt 5% so với cam kết; nếu kết luận bên bán có lỗi, mức phạt chỉ tính trên giá trị phần thiếu (trừ vào cọc bên bán).
        </Banner>
      )}
      {breachCase.breachReasonCode === "FAILURE_TO_RECEIVE" &&
        !breachCase.decisionSource && (
          <Banner variant="info">
            Bên bán báo bên mua không nhận hàng nhưng chưa nộp chứng từ giao hàng (chỉ có phiếu cân). Trọng tài viên xem xét bằng chứng bổ sung trước khi kết luận.
          </Banner>
        )}
      {(breachCase.breachReasonCode === "LATE_DELIVERY" ||
        breachCase.breachReasonCode === "SIDE_SELLING" ||
        breachCase.breachReasonCode === "WRONGFUL_REJECTION") && (
        <Banner variant="info">
          Arbitrator chỉ kết luận bên có lỗi và ảnh hưởng uy tín. Yêu cầu bồi thường tiền cho các lỗi này thực hiện qua trọng tài VIAC hoặc toà án; hồ sơ trên nền tảng được giữ làm bằng chứng.
        </Banner>
      )}

      {breachCase.contestStatus === "CONTESTED" && (
        <div className="space-y-3">
          {isInspectionDispute ? (
            <>
              <Banner variant="info">
                {breachCase.contestTier === "LEVEL_2"
                  ? "Tranh chấp đang giám định cấp 2 theo lựa chọn của bên phản đối."
                  : "Đang giám định lại cấp 1.5 theo lựa chọn của bên phản đối."}
              </Banner>
              {breachCase.contestTier === "LEVEL_2" && breachCase.milestoneId && (
                <Level2StatusCard
                  contractId={breachCase.contractId}
                  milestoneId={breachCase.milestoneId}
                  showPartyNote={false}
                />
              )}
            </>
          ) : breachCase.status === "RESOLVED" ? (
            <Banner variant="info">
              Kết luận lần 2 là quyết định cuối cùng. Muốn khiếu nại tiếp: trọng tài VIAC hoặc toà án.
            </Banner>
          ) : sameArbitratorLocked ? (
            <Banner variant="warning">
              Bạn đã ra quyết định lần đầu cho hồ sơ này nên không thể phán quyết lại lần hai (cần Trọng tài viên khác xử lý).
            </Banner>
          ) : (
            <Banner variant="info">
              Hồ sơ đã bị phản đối, đang chờ Trọng tài viên kết luận lần hai (kết luận lần 2 là quyết định cuối cùng).
            </Banner>
          )}
        </div>
      )}

      {!resolution ? (
        !isInspectionDispute || directArbitrable || sameArbitratorLocked ? null : (
          <Banner variant="info">
            Chưa có báo cáo giám định được xác nhận. Kết quả sẽ hiện ở đây khi đơn
            vị giám định gửi báo cáo.
          </Banner>
        )
      ) : (
        <>
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="rounded-md border border-border bg-page-bg p-4">
              <p className="text-sm text-text-secondary">
                Giải ngân cho bên bán
              </p>
              <MoneyDisplay
                amount={resolution.sellerEntitlementAmount}
                sign={
                  Number(resolution.sellerEntitlementAmount) > 0
                    ? "positive"
                    : "neutral"
                }
                emphasis="large"
              />
            </div>
            <div className="rounded-md border border-border bg-page-bg p-4">
              <p className="text-sm text-text-secondary">Hoàn về bên mua</p>
              <MoneyDisplay
                amount={resolution.buyerRefundAmount}
                emphasis="large"
              />
            </div>
          </div>
          <KeyValueList
            items={[
              {
                label: "Khối lượng giám định chấp nhận",
                value: (
                  <span className="font-mono">
                    {displayKg(resolution.acceptedQuantityKg)} kg
                  </span>
                ),
              },
              ...(resolution.qualityDisposition
                ? [
                    {
                      label: "Kết luận chất lượng",
                      value: dispositionLabel[resolution.qualityDisposition],
                    },
                  ]
                : []),
              {
                label: "Bên được kết quả ủng hộ",
                value: roleLabel[resolution.prevailingRole],
              },
              {
                label: "Phí giám định",
                value: `${roleLabel[resolution.prevailingRole === "BUYER" ? "SELLER" : "BUYER"]} chịu`,
              },
              {
                label: "Lỗi vi phạm",
                value: resolution.finalBreachingRole
                  ? "Bên bán vi phạm"
                  : "Không bên nào vi phạm",
              },
            ]}
          />
          {resolution.finalBreachingRole && (
            <Banner variant="warning">
              Kết quả có lỗi của bên bán: sau khi duyệt, bên bán có 2 ngày làm
              việc để khiếu nại trước khi chế tài được áp dụng.
            </Banner>
          )}
        </>
      )}

      {milestone.isPending && breachCase.milestoneId ? (
        <Skeleton className="h-32" />
      ) : d ? (
        <div className="space-y-4">
          <MilestoneDeltas
            committed={d.milestone.committedQuantity}
            seller={d.sellerDeclaration?.sellerDeclaredWeight}
            buyer={d.buyerReceipt?.buyerReceivedWeight}
          />
          <div className="grid gap-4 md:grid-cols-2">
            <div className="space-y-2">
              <h3 className="text-sm font-medium">Ảnh bên bán</h3>
              <EvidenceGallery detail={d} role="SELLER" />
            </div>
            <div className="space-y-2">
              <h3 className="text-sm font-medium">Ảnh bên mua</h3>
              <EvidenceGallery detail={d} role="BUYER" />
            </div>
          </div>
          <Link
            to={`/contracts/${encodeURIComponent(breachCase.contractId)}/milestones/${encodeURIComponent(d.milestone.milestoneId)}`}
            className="inline-block text-sm text-primary hover:underline"
          >
            Xem chi tiết đợt giao
          </Link>
        </div>
      ) : null}

      {directArbitrable && (
        <div className="space-y-4 border-t border-border pt-4">
          <RadioGroup
            value={directFault}
            onValueChange={(value) =>
              setDirectFault(
                value === "BUYER" || value === "NONE" ? value : "SELLER"
              )
            }
            className="grid gap-3 sm:grid-cols-3"
          >
            <div className="rounded-md border border-border bg-page-bg p-3">
              <RadioButton
                value="SELLER"
                disabled={busy}
                label={<span className="font-medium">Bên bán vi phạm</span>}
              />
            </div>
            <div className="rounded-md border border-border bg-page-bg p-3">
              <RadioButton
                value="BUYER"
                disabled={busy}
                label={<span className="font-medium">Bên mua vi phạm</span>}
              />
            </div>
            <div className="rounded-md border border-border bg-page-bg p-3">
              <RadioButton
                value="NONE"
                disabled={busy}
                label={<span className="font-medium">Không bên nào vi phạm</span>}
              />
            </div>
          </RadioGroup>
          {error && !directOpen && (
            <Banner role="alert" variant="danger">
              {error}
            </Banner>
          )}
          <Button
            className="w-full sm:w-auto"
            onClick={() => setDirectOpen(true)}
          >
            <span className="ms text-h2">gavel</span> Phán quyết hồ sơ
          </Button>
          <Modal
            open={directOpen}
            onOpenChange={(next) => !busy && setDirectOpen(next)}
            title="Xác nhận phán quyết hồ sơ vi phạm?"
            footer={
              <>
                <Button
                  variant="outline"
                  disabled={busy}
                  onClick={() => setDirectOpen(false)}
                >
                  Xem lại
                </Button>
                <Button disabled={busy} onClick={() => void resolveDirect()}>
                  {busy ? "Đang gửi…" : "Xác nhận phán quyết"}
                </Button>
              </>
            }
          >
            <div className="space-y-2">
              <p>
                Kết luận:{" "}
                <strong className="text-text-primary">
                  {directFault === "NONE"
                    ? "Không bên nào vi phạm"
                    : `${roleLabel[directFault]} vi phạm`}
                </strong>
                . Bên bị kết luận có lỗi có 2 ngày làm việc để phản đối (nếu là quyết định có chế tài).
              </p>
              {error && (
                <Banner role="alert" variant="danger">
                  {error}
                </Banner>
              )}
            </div>
          </Modal>
        </div>
      )}
      {resolution && breachCase.status !== "RESOLVED" && (
        <div className="space-y-3 border-t border-border pt-4">
          <p className="text-sm text-text-secondary">
            Số liệu do hệ thống tính từ báo cáo giám định và điều khoản đã ký.
            Bạn chỉ duyệt, không sửa được con số.
          </p>
          {error && !open && (
            <Banner role="alert" variant="danger">
              {error}
            </Banner>
          )}
          <Button className="w-full sm:w-auto" onClick={() => setOpen(true)}>
            <span className="ms text-h2">gavel</span> Duyệt kết quả
          </Button>
        </div>
      )}
      {resolution && (
        <Modal
          open={open}
          onOpenChange={(next) => !busy && setOpen(next)}
          title="Duyệt kết quả giám định?"
          footer={
            <>
              <Button
                variant="outline"
                disabled={busy}
                onClick={() => setOpen(false)}
              >
                Xem lại
              </Button>
              <Button disabled={busy} onClick={() => void approve()}>
                {busy ? "Đang duyệt…" : "Duyệt kết quả"}
              </Button>
            </>
          }
        >
          <div className="space-y-3">
            <p>
              Bên bán nhận{" "}
              <MoneyDisplay
                amount={resolution.sellerEntitlementAmount}
                className="text-sm"
              />
              , bên mua được hoàn{" "}
              <MoneyDisplay
                amount={resolution.buyerRefundAmount}
                className="text-sm"
              />
              .
            </p>
            <p>Quyết định được ghi vào hồ sơ và gửi cho cả hai bên.</p>
            {error && (
              <Banner role="alert" variant="danger">
                {error}
              </Banner>
            )}
          </div>
        </Modal>
      )}
    </div>
  )
}
