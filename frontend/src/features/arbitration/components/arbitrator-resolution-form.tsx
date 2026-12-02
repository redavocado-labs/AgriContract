import { useRef, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { RadioButton, RadioGroup } from "@/shared/ui/radio-group"
import { useToast } from "@/shared/ui/toast"
import { breachActionError } from "@/features/contracts"
import {
  approveComputedResolution,
  resolveBreachCase,
  reviewBreachCase,
  type BreachCase,
} from "@/features/milestones"

const roleLabel = { BUYER: "Bên mua", SELLER: "Bên bán" } as const

export function ArbitratorResolutionForm({
  breachCase,
  directArbitrable,
  onApproved,
}: {
  breachCase: BreachCase
  directArbitrable: boolean
  onApproved?: () => void
}) {
  const toast = useToast()
  const cache = useQueryClient()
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

  function invalidateQueries() {
    return Promise.all([
      cache.invalidateQueries({ queryKey: ["arbitration"] }),
      cache.invalidateQueries({ queryKey: ["breach-case", breachCase.contractId] }),
      cache.invalidateQueries({ queryKey: ["milestone"] }),
    ])
  }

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
      await invalidateQueries()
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
      await invalidateQueries()
      lock.current = false
      setBusy(false)
    }
  }

  return (
    <>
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
    </>
  )
}
