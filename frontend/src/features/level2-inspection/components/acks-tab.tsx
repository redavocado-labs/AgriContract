import { useRef, useState } from "react"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { vietnamDateTimeShort } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { Modal } from "@/shared/ui/modal"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { SkeletonPanel } from "@/shared/ui/skeleton"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import type { Level2EmailNotice } from "../api/level2-intake"
import {
  useConfirmLevel2CaseId,
  useLevel2Commissions,
  useLevel2EmailNotices,
} from "../hooks/use-level2-intake"
import { level2ErrorMessage } from "../lib/errors"
import {
  formatEmailNoticeSuggestion,
  selectableAckCommissions,
} from "../lib/level2-status"
import { SpfDkimBadge } from "./spf-dkim-badge"

export function AcksTab() {
  const toast = useToast()
  const notices = useLevel2EmailNotices(false, true)
  const commissions = useLevel2Commissions("REQUESTED", true)
  const confirmMut = useConfirmLevel2CaseId()

  const [activeNotice, setActiveNotice] = useState<Level2EmailNotice | null>(
    null
  )
  const [selectedCommissionId, setSelectedCommissionId] = useState("")
  const [caseId, setCaseId] = useState("")
  const [error, setError] = useState("")
  const keyRef = useRef<string | undefined>(undefined)

  function openConfirm(notice: Level2EmailNotice) {
    setActiveNotice(notice)
    setSelectedCommissionId(notice.suggestedCommissionId ?? "")
    setCaseId(notice.suggestedCaseId ?? "")
    setError("")
    keyRef.current = undefined
  }

  async function submitConfirm(event: React.FormEvent) {
    event.preventDefault()
    if (!activeNotice) return
    setError("")
    if (!selectedCommissionId) {
      setError("Vui lòng chọn hồ sơ yêu cầu.")
      return
    }
    if (!caseId.trim()) {
      setError("Vui lòng nhập mã hồ sơ của tổ chức.")
      return
    }
    if (!keyRef.current) keyRef.current = newIdempotencyKey()
    try {
      await confirmMut.mutateAsync({
        commissionId: selectedCommissionId,
        caseId: caseId.trim(),
        emailNoticeId: activeNotice.emailNoticeId,
        idempotencyKey: keyRef.current,
      })
      keyRef.current = undefined
      setActiveNotice(null)
      toast.add({ title: "Đã xác nhận mã hồ sơ giám định cấp 2", type: "success" })
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) keyRef.current = undefined
      setError(level2ErrorMessage(failure))
    }
  }

  if (notices.isPending) return <SkeletonPanel className="h-64" />
  if (notices.isError)
    return (
      <Banner
        variant="danger"
        actionLabel="Thử lại"
        onAction={() => void notices.refetch()}
      >
        {level2ErrorMessage(notices.error)}
      </Banner>
    )

  const items = notices.data ?? []
  if (items.length === 0)
    return (
      <EmptyState
        title="Không có mail xác nhận chờ xử lý"
        description="Khi tổ chức giám định gửi mail xác nhận tiếp nhận yêu cầu (không đính kèm báo cáo), mail sẽ xuất hiện ở đây."
      />
    )

  const candidateCommissions = activeNotice
    ? selectableAckCommissions(
        commissions.data ?? [],
        activeNotice.suggestedCommissionId
      )
    : []

  return (
    <div className="space-y-3">
      {items.map((item) => {
        const suggestion = formatEmailNoticeSuggestion(
          item.suggestedCaseId,
          item.suggestedCommissionId
        )
        return (
          <article
            key={item.emailNoticeId}
            className="space-y-3 rounded-md border border-border bg-surface p-4"
          >
            <div className="flex flex-wrap items-start justify-between gap-2">
              <div className="space-y-1">
                <h2 className="text-h3 font-bold text-text-primary">{item.subject}</h2>
                <p className="text-xs text-text-secondary">
                  Tên miền gửi:{" "}
                  <span className="font-mono text-text-primary">
                    {item.senderDomain}
                  </span>{" "}
                  · Nhận lúc {vietnamDateTimeShort(item.receivedAt)}
                </p>
              </div>
              <SpfDkimBadge result={item.spfDkimResult} />
            </div>

            <p className="text-sm text-text-secondary">{item.snippet}</p>

            {suggestion && (
              <Banner variant="info">{suggestion}</Banner>
            )}

            <div className="flex justify-end">
              <Button
                type="button"
                variant="outline"
                onClick={() => openConfirm(item)}
              >
                Xác nhận mã hồ sơ
              </Button>
            </div>
          </article>
        )
      })}

      <Modal
        open={activeNotice !== null}
        onOpenChange={(open) =>
          !confirmMut.isPending && !open && setActiveNotice(null)
        }
        title="Xác nhận mã hồ sơ từ tổ chức"
        footer={
          <>
            <Button
              type="button"
              variant="outline"
              disabled={confirmMut.isPending}
              onClick={() => setActiveNotice(null)}
            >
              Huỷ
            </Button>
            <Button
              type="submit"
              form="l2-confirm-case-form"
              disabled={confirmMut.isPending}
            >
              {confirmMut.isPending ? "Đang xác nhận…" : "Xác nhận mã hồ sơ"}
            </Button>
          </>
        }
      >
        <form
          id="l2-confirm-case-form"
          className="space-y-3"
          onSubmit={(event) => void submitConfirm(event)}
        >
          <p className="text-xs text-text-secondary">
            Gợi ý tự động không tự áp dụng. Kiểm tra đúng yêu cầu đang chờ và mã
            hồ sơ trước khi xác nhận.
          </p>
          <SelectDropdown
            id="l2-ack-commission"
            label="Yêu cầu giám định (REQUESTED)"
            required
            disabled={confirmMut.isPending || commissions.isPending}
            value={selectedCommissionId || null}
            placeholder="Chọn yêu cầu giám định..."
            options={candidateCommissions.map((c) => ({
              value: c.commissionId,
              label: `${c.org} · HĐ ${c.contractId.slice(0, 8)} · ${c.commissionId.slice(0, 8)}`,
            }))}
            onChange={(val) => setSelectedCommissionId(val ?? "")}
          />
          <TextInput
            id="l2-ack-case-id"
            label="Mã hồ sơ tại tổ chức"
            required
            disabled={confirmMut.isPending}
            value={caseId}
            onChange={(event) => setCaseId(event.target.value)}
          />
          {error && (
            <Banner role="alert" variant="danger">
              {error}
            </Banner>
          )}
        </form>
      </Modal>
    </div>
  )
}
