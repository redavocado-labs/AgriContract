import { useState } from "react"
import { Link } from "react-router-dom"

import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { ErrorState } from "@/shared/ui/error-state"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"
import {
  consentCapabilities,
  isConsentLedgerEnabled,
} from "../api/capabilities"
import {
  getConsentStatement,
  type ConsentState,
} from "../api/consents"
import {
  useMyConsentHistory,
  useMyConsents,
  useSetConsent,
} from "../hooks/use-consents"
import { getConsentAvailableActions } from "../lib/available-actions"
import {
  CONSENT_CODE_META,
  CONSENT_SCOPE_LABEL,
  consentActionMeta,
  consentErrorMessage,
} from "../lib/presentation"

export function ConsentSettingsPanel() {
  const { roles } = useAuthStore()
  const toast = useToast()
  const ledgerEnabled = isConsentLedgerEnabled()
  const consentsQuery = useMyConsents()
  const [showHistory, setShowHistory] = useState(false)
  const historyQuery = useMyConsentHistory({ page: 0, size: 20 }, showHistory)
  const setConsentMutation = useSetConsent()
  const [pendingKey, setPendingKey] = useState<string | null>(null)
  const [inlineError, setInlineError] = useState<string | null>(null)

  async function handleToggle(item: ConsentState) {
    const key = `${item.code}:${item.scopeType}:${item.scopeId}`
    setPendingKey(key)
    setInlineError(null)
    try {
      const statement = await getConsentStatement(item.code)
      const nextGranted = !item.granted
      await setConsentMutation.mutateAsync({
        code: item.code,
        scopeType: item.scopeType,
        scopeId: item.scopeId,
        granted: nextGranted,
        statementVersion: statement.statementVersion,
        presentedStatementHash: statement.statementHash,
      })
      toast.add({
        title: nextGranted ? "Đã bật đồng ý" : "Đã rút đồng ý",
        description: CONSENT_CODE_META[item.code].title,
        type: "success",
      })
    } catch (failure) {
      const message = consentErrorMessage(failure)
      setInlineError(message)
    } finally {
      setPendingKey(null)
    }
  }

  return (
    <section
      aria-labelledby="consent-settings-heading"
      className="space-y-4 rounded-lg border border-border bg-surface p-5 sm:p-6"
    >
      <div className="flex flex-wrap items-start justify-between gap-3 border-b border-border-soft pb-4">
        <div className="space-y-1">
          <h2
            id="consent-settings-heading"
            className="text-h3 font-bold text-text-primary"
          >
            Quản lý đồng ý &amp; quyền chia sẻ
          </h2>
          <p className="text-meta text-text-secondary">
            Mọi thay đổi bật hoặc rút đồng ý đều được ghi nhận vào nhật ký kèm
            phiên bản văn bản cam kết tại thời điểm thao tác.
          </p>
        </div>
        <Link
          to="/terms"
          className="text-meta font-semibold text-primary underline underline-offset-4 hover:text-primary-hover"
        >
          Xem điều khoản sử dụng
        </Link>
      </div>

      {!ledgerEnabled ? (
        <Banner variant="info">{consentCapabilities.ledger.reason}</Banner>
      ) : (
        <>
          {inlineError ? (
            <Banner role="alert" variant="danger">
              {inlineError}
            </Banner>
          ) : null}

          {consentsQuery.isPending ? (
        <div className="space-y-3">
          <Skeleton className="h-16 w-full" />
          <Skeleton className="h-16 w-full" />
          <Skeleton className="h-16 w-full" />
        </div>
      ) : consentsQuery.isError ? (
        <ErrorState
          error={consentsQuery.error}
          title="Không tải được danh sách đồng ý"
          description="Vui lòng thử tải lại sau ít phút."
          onRetry={() => void consentsQuery.refetch()}
        />
      ) : (consentsQuery.data ?? []).length === 0 ? (
        <p className="text-meta text-text-secondary">
          Chưa có mục đồng ý nào được ghi nhận cho tổ chức của bạn.
        </p>
      ) : (
        <div className="divide-y divide-border-soft">
          {(consentsQuery.data ?? []).map((item) => {
            const key = `${item.code}:${item.scopeType}:${item.scopeId}`
            const meta = CONSENT_CODE_META[item.code]
            const actions = getConsentAvailableActions(item, roles)
            const isBusy = pendingKey === key

            return (
              <div
                key={key}
                className="grid gap-3 py-4 first:pt-0 last:pb-0 md:grid-cols-[minmax(0,1fr)_auto] md:items-center"
              >
                <div className="min-w-0 space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <h3 className="text-body-sm font-semibold text-text-primary">
                      {meta.title}
                    </h3>
                    <StatusBadge
                      variant={item.granted ? "success" : "neutral"}
                    >
                      {item.granted ? "Đang bật" : "Đang tắt"}
                    </StatusBadge>
                  </div>
                  <p className="text-meta text-text-secondary">
                    {meta.summary}
                  </p>
                  <p className="text-caption text-text-muted">
                    {[
                      `Phạm vi: ${CONSENT_SCOPE_LABEL[item.scopeType]}`,
                      item.statementVersion
                        ? `Phiên bản ${item.statementVersion}`
                        : null,
                      item.changedAt
                        ? `Cập nhật ${vietnamTime(item.changedAt)}`
                        : null,
                    ]
                      .filter(Boolean)
                      .join(" · ")}
                  </p>
                  {actions.lockedReason ? (
                    <p className="text-caption text-text-secondary">
                      {actions.lockedReason}
                    </p>
                  ) : null}
                </div>

                <div className="flex shrink-0 items-center">
                  {actions.canToggle ? (
                    <Button
                      type="button"
                      size="sm"
                      variant={item.granted ? "outline" : "default"}
                      disabled={isBusy || pendingKey !== null}
                      onClick={() => void handleToggle(item)}
                    >
                      <span>
                        {isBusy
                          ? "Đang lưu…"
                          : item.granted
                            ? "Rút đồng ý"
                            : "Bật đồng ý"}
                      </span>
                    </Button>
                  ) : (
                    <StatusBadge variant="info">Bắt buộc</StatusBadge>
                  )}
                </div>
              </div>
            )
          })}
        </div>
      )}

      <div className="border-t border-border-soft pt-4">
        <Button
          type="button"
          variant="outline"
          size="sm"
          aria-expanded={showHistory}
          onClick={() => setShowHistory((open) => !open)}
        >
          <span className="ms text-base" aria-hidden="true">
            {showHistory ? "expand_less" : "history"}
          </span>
          <span>
            {showHistory
              ? "Ẩn lịch sử thay đổi đồng ý"
              : "Xem lịch sử thay đổi đồng ý"}
          </span>
        </Button>

        {showHistory ? (
          <div className="mt-4 space-y-2">
            {historyQuery.isPending ? (
              <Skeleton className="h-20 w-full" />
            ) : historyQuery.isError ? (
              <ErrorState
                error={historyQuery.error}
                title="Không tải được lịch sử đồng ý"
                description="Vui lòng thử lại."
                onRetry={() => void historyQuery.refetch()}
              />
            ) : (historyQuery.data?.content ?? []).length === 0 ? (
              <p className="text-meta text-text-secondary">
                Chưa có bản ghi thay đổi nào.
              </p>
            ) : (
              <ul className="divide-y divide-border-soft rounded-md border border-border-soft bg-surface-subtle px-4">
                {(historyQuery.data?.content ?? []).map((record) => {
                  const actionMeta = consentActionMeta(record.action)
                  const codeMeta = CONSENT_CODE_META[record.code]
                  return (
                    <li
                      key={record.consentRecordId}
                      className="flex flex-wrap items-center justify-between gap-2 py-3 text-meta"
                    >
                      <div className="min-w-0 space-y-0.5">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="font-semibold text-text-primary">
                            {codeMeta.title}
                          </span>
                          <StatusBadge variant={actionMeta.variant}>
                            {actionMeta.label}
                          </StatusBadge>
                        </div>
                        <p className="text-caption text-text-muted">
                          {`${CONSENT_SCOPE_LABEL[record.scopeType]} · Phiên bản ${record.statementVersion}`}
                        </p>
                      </div>
                      <span className="text-caption text-text-secondary">
                        {vietnamTime(record.recordedAt)}
                      </span>
                    </li>
                  )
                })}
              </ul>
            )}
              </div>
            ) : null}
          </div>
        </>
      )}
    </section>
  )
}
