import { useEffect, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { useIdempotentKey } from "@/shared/api/use-idempotent-key"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { Textarea } from "@/shared/ui/textarea"
import {
  deadLetterKeys,
  useDecideDeadLetterReplay,
  useParkDeadLetter,
  useReplayDeadLetter,
} from "../hooks/use-dead-letters"
import {
  deadLetterDialogCopy,
  deadLetterEventTypeLabel,
  mapDeadLetterMutationError,
} from "../lib/presentation"
import {
  DLQ_SERVICE_LABELS,
  MAX_DEAD_LETTER_REASON_LENGTH,
  MIN_DEAD_LETTER_REASON_LENGTH,
  type DeadLetter,
  type DeadLetterActionKind,
  type DlqService,
} from "../types/dead-letter"

export interface DeadLetterActionTarget {
  item: DeadLetter
  action: DeadLetterActionKind
}

interface DeadLetterActionDialogProps {
  target: DeadLetterActionTarget | null
  service: DlqService
  onOpenChange: (open: boolean) => void
  onCompleted: (updated: DeadLetter) => void
}

export function DeadLetterActionDialog({
  target,
  service,
  onOpenChange,
  onCompleted,
}: DeadLetterActionDialogProps) {
  const qc = useQueryClient()
  const replayMutation = useReplayDeadLetter()
  const parkMutation = useParkDeadLetter()
  const decideMutation = useDecideDeadLetterReplay()

  const [reason, setReason] = useState("")
  const [submitError, setSubmitError] = useState<string | null>(null)

  const trimmedReason = reason.trim()
  const approveFlag =
    target?.action === "approve"
      ? "true"
      : target?.action === "reject"
        ? "false"
        : "none"

  const fingerprint = target
    ? `${target.action}|${service}|${target.item.deadLetterId}|${approveFlag}|${trimmedReason}`
    : "idle"
  const submitKey = useIdempotentKey(fingerprint)

  const isPending =
    replayMutation.isPending ||
    parkMutation.isPending ||
    decideMutation.isPending

  useEffect(() => {
    setReason("")
    setSubmitError(null)
    submitKey.reset()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [target?.item.deadLetterId, target?.action, service])

  const trimmedLength = trimmedReason.length
  const isOverLimit = trimmedLength > MAX_DEAD_LETTER_REASON_LENGTH
  const isReasonValid =
    trimmedLength >= MIN_DEAD_LETTER_REASON_LENGTH && !isOverLimit

  async function handleConfirm() {
    if (!target || !isReasonValid || isPending) return
    setSubmitError(null)

    const idempotencyKey = submitKey.getKey()

    try {
      let updated: DeadLetter
      if (target.action === "replay") {
        updated = await replayMutation.mutateAsync({
          service,
          deadLetterId: target.item.deadLetterId,
          reason: trimmedReason,
          idempotencyKey,
        })
      } else if (target.action === "park") {
        updated = await parkMutation.mutateAsync({
          service,
          deadLetterId: target.item.deadLetterId,
          reason: trimmedReason,
          idempotencyKey,
        })
      } else {
        updated = await decideMutation.mutateAsync({
          service,
          deadLetterId: target.item.deadLetterId,
          approve: target.action === "approve",
          reason: trimmedReason,
          idempotencyKey,
        })
      }
      submitKey.reset()
      onCompleted(updated)
      onOpenChange(false)
    } catch (failure) {
      const mapped = mapDeadLetterMutationError(failure)
      if (mapped.shouldRefetch) {
        void qc.invalidateQueries({ queryKey: deadLetterKeys.all })
      }
      setSubmitError(mapped.message)
    }
  }

  const copy = target
    ? deadLetterDialogCopy(target.action, target.item.approvalRequired)
    : null

  return (
    <Modal
      open={target !== null}
      onOpenChange={(nextOpen) => {
        if (isPending) return
        onOpenChange(nextOpen)
      }}
      size="md"
      title={copy?.title ?? "Xác nhận thao tác"}
      footer={
        <div className="flex w-full flex-col-reverse gap-2 sm:w-auto sm:flex-row">
          <Button
            type="button"
            variant="outline"
            disabled={isPending}
            onClick={() => onOpenChange(false)}
            className="w-full sm:w-auto"
          >
            <span>Huỷ</span>
          </Button>
          <Button
            type="button"
            variant={copy?.confirmVariant ?? "default"}
            disabled={!isReasonValid || isPending}
            onClick={() => void handleConfirm()}
            className="w-full sm:w-auto"
          >
            <span>
              {isPending
                ? (copy?.pendingLabel ?? "Đang xử lý…")
                : (copy?.confirmLabel ?? "Xác nhận")}
            </span>
          </Button>
        </div>
      }
    >
      {target && copy ? (
        <div className="space-y-4">
          <div className="space-y-1 rounded-md bg-surface-subtle p-4 text-body-sm text-text-primary">
            <p className="break-words font-semibold">
              {deadLetterEventTypeLabel(target.item.eventType)}
            </p>
            <p className="break-all font-mono text-caption text-text-secondary">
              {`${DLQ_SERVICE_LABELS[service]} · ${target.item.queue}`}
            </p>
          </div>

          <Banner variant={copy.bannerVariant}>{copy.bannerText}</Banner>

          <div className="space-y-1.5">
            <Textarea
              id="dead-letter-action-reason"
              label="Lý do thực hiện"
              required
              rows={4}
              value={reason}
              disabled={isPending}
              onChange={(event) => {
                setReason(event.target.value)
                if (submitError) setSubmitError(null)
              }}
              placeholder="Ghi rõ nguyên nhân sự cố hoặc căn cứ xử lý (tối thiểu 10 ký tự)…"
              error={
                isOverLimit
                  ? `Lý do không được vượt quá ${MAX_DEAD_LETTER_REASON_LENGTH} ký tự.`
                  : undefined
              }
            />
            <div className="flex items-center justify-between gap-2 text-caption text-text-secondary">
              <span>
                {`Tối thiểu ${MIN_DEAD_LETTER_REASON_LENGTH} ký tự sau khi bỏ khoảng trắng đầu cuối`}
              </span>
              <span className="whitespace-nowrap tabular-nums">
                {`${trimmedLength} / ${MAX_DEAD_LETTER_REASON_LENGTH}`}
              </span>
            </div>
          </div>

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
