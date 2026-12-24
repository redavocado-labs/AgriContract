import { useEffect, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { parseApiError } from "@/shared/api/errors"
import { useIdempotentKey } from "@/shared/api/use-idempotent-key"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { MoneyDisplay } from "@/shared/ui/money-display"
import type { FailedMoneyLeg, FailedMoneyLegKind } from "../api/failed-legs"
import { failedLegKeys, useRetryFailedMoneyLeg } from "../hooks/use-failed-legs"
import {
  failedLegKindMeta,
  failedLegReasonLabel,
  failedLegRetryErrorMessage,
} from "../lib/failed-legs-presentation"
import { shortContractCode } from "../lib/presentation"

type RetryableLegKind = Extract<FailedMoneyLegKind, "DEPOSIT_LOCK" | "REMEDY_LEG">

interface FailedMoneyLegConfirmDialogProps {
  leg: (FailedMoneyLeg & { kind: RetryableLegKind }) | null
  onOpenChange: (open: boolean) => void
  onAccepted: (leg: FailedMoneyLeg) => void
}

export function FailedMoneyLegConfirmDialog({
  leg,
  onOpenChange,
  onAccepted,
}: FailedMoneyLegConfirmDialogProps) {
  const qc = useQueryClient()
  const retryMutation = useRetryFailedMoneyLeg()
  const [submitError, setSubmitError] = useState<string | null>(null)

  const submitKey = useIdempotentKey(
    leg ? `${leg.kind}|${leg.contractId}` : "idle"
  )

  useEffect(() => {
    if (!leg) {
      setSubmitError(null)
      submitKey.reset()
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [leg?.contractId, leg?.kind])

  async function handleConfirm() {
    if (!leg || retryMutation.isPending) return
    setSubmitError(null)
    try {
      await retryMutation.mutateAsync({
        kind: leg.kind,
        contractId: leg.contractId,
        idempotencyKey: submitKey.getKey(),
      })
      submitKey.reset()
      onAccepted(leg)
      onOpenChange(false)
    } catch (failure) {
      if (parseApiError(failure).status === 409) {
        void qc.invalidateQueries({ queryKey: failedLegKeys.all })
      }
      setSubmitError(failedLegRetryErrorMessage(failure))
    }
  }

  const isDeposit = leg?.kind === "DEPOSIT_LOCK"
  const contractCode = leg ? shortContractCode(leg.contractId) : ""

  return (
    <Modal
      open={leg !== null}
      onOpenChange={onOpenChange}
      size="md"
      title={
        isDeposit
          ? "Xác nhận gửi lại lệnh khoá cọc"
          : "Xác nhận gửi lại lệnh chế tài"
      }
      footer={
        <div className="flex w-full flex-col-reverse gap-2 sm:w-auto sm:flex-row">
          <Button
            type="button"
            variant="outline"
            disabled={retryMutation.isPending}
            onClick={() => onOpenChange(false)}
            className="w-full sm:w-auto"
          >
            <span>Huỷ</span>
          </Button>
          <Button
            type="button"
            disabled={retryMutation.isPending}
            onClick={() => void handleConfirm()}
            className="w-full sm:w-auto"
          >
            <span>
              {retryMutation.isPending ? "Đang gửi…" : "Gửi lại cho hợp đồng"}
            </span>
          </Button>
        </div>
      }
    >
      {leg ? (
        <div className="space-y-4">
          <div className="space-y-1.5 rounded-md bg-surface-subtle p-4 text-body-sm text-text-primary">
            <p className="font-mono font-semibold">{contractCode}</p>
            <p className="text-caption text-text-secondary">
              {`${failedLegKindMeta(leg.kind).label} · `}
              <MoneyDisplay amount={leg.amount} className="text-caption" />
            </p>
            <p className="text-caption text-text-secondary">
              {`Nguyên nhân gần nhất: ${failedLegReasonLabel(leg.failureReason)}`}
            </p>
          </div>

          <Banner variant="warning">
            {isDeposit
              ? `Thao tác áp dụng cho toàn bộ hợp đồng ${contractCode}: mọi lệnh khoá cọc đang bị lỗi của hợp đồng này sẽ được gửi lại. Các khoản cọc đã khoá thành công sẽ không bị gửi lại.`
              : `Thao tác áp dụng cho toàn bộ hợp đồng ${contractCode}: mọi lệnh chế tài đang bị lỗi của hợp đồng này sẽ được gửi lại. Các lệnh đã hoàn tất sẽ không bị gửi lại.`}
          </Banner>

          {submitError ? (
            <Banner role="alert" variant="danger">
              {submitError}
            </Banner>
          ) : null}
        </div>
      ) : null}
    </Modal>
  )
}
