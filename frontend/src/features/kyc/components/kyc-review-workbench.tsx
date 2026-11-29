import { useState } from "react"
import { ROLE_LABELS, type AppRole } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { cn } from "@/shared/lib/utils"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { EmptyState } from "@/shared/ui/empty-state"
import { Modal } from "@/shared/ui/modal"
import { Pagination } from "@/shared/ui/pagination"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TabsUnderline } from "@/shared/ui/tabs-underline"
import { Textarea } from "@/shared/ui/textarea"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import {
  kycErrorMessage,
  type AdminUserProfile,
  type VerificationStatus,
} from "../api/kyc"
import {
  useKycProfile,
  useKycQueue,
  useRejectKycUser,
  useVerifyKycUser,
} from "../hooks/use-kyc"

const statusTabs: { key: VerificationStatus; label: string }[] = [
  { key: "PENDING", label: "Chờ duyệt" },
  { key: "VERIFIED", label: "Đã duyệt" },
  { key: "REJECTED", label: "Đã từ chối" },
]

const statusMeta: Record<
  VerificationStatus,
  { label: string; variant: "warning" | "success" | "danger" }
> = {
  PENDING: { label: "Chờ xác minh", variant: "warning" },
  VERIFIED: { label: "Đã xác minh", variant: "success" },
  REJECTED: { label: "Từ chối", variant: "danger" },
}

export function KycReviewWorkbench() {
  const [status, setStatus] = useState<VerificationStatus>("PENDING")
  const [page, setPage] = useState(0)
  const [selectedId, setSelectedId] = useState<string | null>(null)

  const queue = useKycQueue(status, page)
  const items = queue.data?.content ?? []
  const activeId =
    selectedId && items.some((item) => item.userId === selectedId)
      ? selectedId
      : (items[0]?.userId ?? null)
  const profile = useKycProfile(activeId)

  function switchStatus(next: string) {
    const resolved = statusTabs.some((t) => t.key === next)
      ? (next as VerificationStatus)
      : "PENDING"
    setStatus(resolved)
    setPage(0)
    setSelectedId(null)
  }

  return (
    <div className="space-y-4">
      <Banner variant="info">
        Mỗi lần mở chi tiết hồ sơ sẽ được hệ thống ghi nhận nhật ký truy cập dữ liệu hạn chế.
      </Banner>

      <TabsUnderline
        tabs={statusTabs}
        value={status}
        onChange={switchStatus}
        scrollable
      />

      {queue.isPending ? (
        <div className="space-y-3 rounded-md border border-border bg-surface p-4">
          <Skeleton className="h-6 w-48" />
          <Skeleton className="h-16 w-full" />
          <Skeleton className="h-16 w-full" />
        </div>
      ) : queue.isError ? (
        <Banner
          variant="danger"
          actionLabel="Thử lại"
          onAction={() => void queue.refetch()}
        >
          {kycErrorMessage(queue.error)}
        </Banner>
      ) : items.length === 0 ? (
        <EmptyState
          title="Không có hồ sơ nào trong mục này"
          description="Danh sách hồ sơ theo trạng thái đã chọn hiện đang trống."
        />
      ) : (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-[320px_minmax(0,1fr)]">
          <section
            aria-label="Hàng chờ hồ sơ KYC"
            className="flex flex-col overflow-hidden rounded-md border-[0.5px] border-border bg-surface"
          >
            {items.map((item, index) => {
              const isActive = item.userId === activeId
              const badge = statusMeta[item.verificationStatus]
              const roleLabel =
                ROLE_LABELS[item.role as AppRole] ?? item.role ?? "Chưa rõ vai trò"
              return (
                <button
                  key={item.userId}
                  type="button"
                  onClick={() => setSelectedId(item.userId)}
                  className={cn(
                    "flex flex-col items-start gap-1.5 border-l-2 px-4 py-3 text-left",
                    index > 0 && "border-t-[0.5px] border-t-border",
                    isActive
                      ? "border-l-primary bg-primary-tint"
                      : "border-l-transparent hover:bg-surface-muted"
                  )}
                >
                  <div
                    className={cn(
                      "w-full truncate text-sm",
                      isActive ? "font-medium text-primary" : "text-text-primary"
                    )}
                  >
                    {item.organizationName || item.userId}
                  </div>
                  <div className="flex flex-wrap items-center gap-2 text-xs text-text-secondary">
                    <span>{roleLabel}</span>
                    <span className="font-mono text-[11px]">{item.userId.slice(0, 8)}</span>
                  </div>
                  <StatusBadge variant={badge.variant}>{badge.label}</StatusBadge>
                </button>
              )
            })}
            {queue.data && queue.data.totalPages > 1 && (
              <div className="border-t-[0.5px] border-border p-3">
                <Pagination
                  page={page + 1}
                  totalPages={queue.data.totalPages}
                  onPageChange={(next) => {
                    setPage(next - 1)
                    setSelectedId(null)
                  }}
                />
              </div>
            )}
          </section>

          <section
            aria-label="Chi tiết hồ sơ KYC"
            className="min-w-0 self-start rounded-md border-[0.5px] border-border bg-surface p-4 sm:p-5 md:sticky md:top-6"
          >
            {profile.isPending ? (
              <div className="space-y-3">
                <Skeleton className="h-6 w-56" />
                <Skeleton className="h-28 w-full" />
              </div>
            ) : profile.isError ? (
              <Banner
                variant="danger"
                actionLabel="Tải lại"
                onAction={() => void profile.refetch()}
              >
                {kycErrorMessage(profile.error)}
              </Banner>
            ) : profile.data ? (
              <KycProfileDetail
                key={profile.data.userId}
                profile={profile.data}
              />
            ) : null}
          </section>
        </div>
      )}
    </div>
  )
}

function KycProfileDetail({ profile }: { profile: AdminUserProfile }) {
  const toast = useToast()
  const verify = useVerifyKycUser()
  const reject = useRejectKycUser()

  const [noExpiry, setNoExpiry] = useState(true)
  const [expiryDate, setExpiryDate] = useState("")
  const [actionError, setActionError] = useState("")
  const [rejectOpen, setRejectOpen] = useState(false)
  const [rejectReason, setRejectReason] = useState("")

  const badge = statusMeta[profile.verificationStatus]
  const roleLabel =
    ROLE_LABELS[profile.role as AppRole] ?? profile.role ?? "Chưa xác định"
  const busy = verify.isPending || reject.isPending

  async function handleVerify() {
    setActionError("")
    let authorizationExpiresAt: string | null = null
    if (!noExpiry) {
      if (!expiryDate) {
        setActionError("Vui lòng chọn ngày hết hạn ủy quyền hoặc tick Không thời hạn.")
        return
      }
      const parsed = new Date(`${expiryDate}T23:59:59+07:00`)
      if (Number.isNaN(parsed.getTime()) || parsed.getTime() <= Date.now()) {
        setActionError("Ngày hết hạn ủy quyền phải nằm ở tương lai.")
        return
      }
      authorizationExpiresAt = parsed.toISOString()
    }
    try {
      await verify.mutateAsync({
        userId: profile.userId,
        authorizationExpiresAt,
      })
      toast.add({
        title: `Đã duyệt hồ sơ ${profile.organizationName || profile.userId}`,
        type: "success",
      })
    } catch (failure) {
      setActionError(kycErrorMessage(failure))
    }
  }

  async function handleReject() {
    setActionError("")
    if (!rejectReason.trim()) {
      setActionError("Vui lòng nhập lý do từ chối hồ sơ.")
      return
    }
    try {
      await reject.mutateAsync({
        userId: profile.userId,
        reason: rejectReason.trim(),
      })
      setRejectOpen(false)
      setRejectReason("")
      toast.add({
        title: `Đã từ chối hồ sơ ${profile.organizationName || profile.userId}`,
        type: "info",
      })
    } catch (failure) {
      setActionError(kycErrorMessage(failure))
    }
  }

  const fields: [string, string][] = [
    ["Tên tổ chức", profile.organizationName || "Chưa có thông tin"],
    ["Vai trò", roleLabel],
    ["Mã tài khoản", profile.userId],
    ["Email liên hệ", profile.email || "Chưa có thông tin"],
    ["Số điện thoại", profile.phone || "Chưa có thông tin"],
    [
      "Hạn giấy ủy quyền",
      profile.authorizationExpiresAt
        ? vietnamTime(profile.authorizationExpiresAt)
        : "Không giới hạn hoặc chưa thiết lập",
    ],
    [
      "Thời điểm duyệt",
      profile.verifiedAt ? vietnamTime(profile.verifiedAt) : "Chưa duyệt",
    ],
    ["Người duyệt", profile.verifiedByActorId || "Chưa có"],
  ]

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 className="break-words text-lg font-medium text-text-primary">
            {profile.organizationName || "Hồ sơ chưa có tên tổ chức"}
          </h2>
          <p className="mt-0.5 break-all font-mono text-xs text-text-secondary">
            {profile.userId}
          </p>
        </div>
        <StatusBadge variant={badge.variant}>{badge.label}</StatusBadge>
      </div>

      {profile.verificationStatus === "REJECTED" && profile.rejectionReason && (
        <Banner variant="danger">
          Lý do từ chối: {profile.rejectionReason}
        </Banner>
      )}

      <dl className="grid gap-3 sm:grid-cols-2">
        {fields.map(([label, value]) => (
          <div key={label} className="rounded-sm border border-border bg-page-bg px-3 py-2.5">
            <dt className="text-xs text-text-secondary">{label}</dt>
            <dd className="mt-1 break-all text-sm text-text-primary">{value}</dd>
          </div>
        ))}
      </dl>

      <Banner variant="info">
        Danh sách tệp giấy tờ đính kèm chưa được API hồ sơ quản trị cung cấp; đối chiếu hồ sơ tổ chức và thông tin liên hệ trước khi ra quyết định.
      </Banner>

      {actionError && (
        <Banner role="alert" variant="danger">
          {actionError}
        </Banner>
      )}

      {profile.verificationStatus === "PENDING" && (
        <div className="space-y-4 border-t-[0.5px] border-border pt-4">
          <h3 className="text-sm font-medium text-text-primary">
            Quyết định thẩm định KYC
          </h3>
          <div className="space-y-3">
            <Checkbox
              checked={noExpiry}
              onCheckedChange={(checked) => setNoExpiry(Boolean(checked))}
              label="Giấy ủy quyền không có ngày hết hạn (gửi null)"
            />
            {!noExpiry && (
              <TextInput
                id="kyc-auth-expiry"
                type="date"
                label="Ngày hết hạn ủy quyền (giờ Việt Nam)"
                value={expiryDate}
                disabled={busy}
                onChange={(event) => setExpiryDate(event.target.value)}
                containerClassName="max-w-xs"
              />
            )}
          </div>
          <div className="flex flex-wrap gap-3">
            <Button
              type="button"
              disabled={busy}
              onClick={() => void handleVerify()}
            >
              {verify.isPending ? "Đang duyệt…" : "Duyệt hồ sơ"}
            </Button>
            <Button
              type="button"
              variant="outline"
              disabled={busy}
              onClick={() => {
                setActionError("")
                setRejectOpen(true)
              }}
            >
              Từ chối hồ sơ
            </Button>
          </div>
        </div>
      )}

      <Modal
        open={rejectOpen}
        onOpenChange={setRejectOpen}
        size="sm"
        title="Từ chối hồ sơ KYC"
        footer={
          <>
            <Button
              type="button"
              variant="outline"
              disabled={reject.isPending}
              onClick={() => setRejectOpen(false)}
            >
              Đóng
            </Button>
            <Button
              type="button"
              variant="destructive-solid"
              disabled={reject.isPending || !rejectReason.trim()}
              onClick={() => void handleReject()}
            >
              {reject.isPending ? "Đang gửi…" : "Xác nhận từ chối"}
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <p>
            Nhập lý do từ chối để lưu vết thẩm định và hiển thị cho doanh nghiệp.
          </p>
          <Textarea
            id="kyc-reject-reason"
            label="Lý do từ chối"
            required
            rows={4}
            placeholder="Ví dụ: Thiếu giấy ủy quyền người đại diện hợp lệ."
            value={rejectReason}
            disabled={reject.isPending}
            onChange={(event) => setRejectReason(event.target.value)}
          />
        </div>
      </Modal>
    </div>
  )
}
