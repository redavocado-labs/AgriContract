import { useState } from "react"
import { useNavigate, useParams } from "react-router-dom"

import { provinceNameByCode, useProvinces } from "@/features/listings"
import {
  COFFEE_TYPE_LABEL,
  formatKg,
  getRfqAvailableActions,
  rfqCloseReasonLabel,
  RfqDetailAside,
  rfqError,
  RfqForm,
  RfqMatchList,
  rfqStatusMeta,
  useCloseRfq,
  useCopyRfq,
  usePublishRfq,
  useRfq,
  useRfqMatches,
  useUpdateRfq,
  type RfqInput,
} from "@/features/rfq"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { TwoColumn } from "@/shared/layout"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { DropdownMenu, type DropdownMenuItem } from "@/shared/ui/dropdown-menu"
import { ErrorState } from "@/shared/ui/error-state"
import { PageHeader } from "@/shared/ui/page-header"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { useToast } from "@/shared/ui/toast"

export function RfqDetailPage() {
  const { rfqId = "" } = useParams()
  const provincesQuery = useProvinces()
  const navigate = useNavigate()
  const toast = useToast()
  const [editing, setEditing] = useState(false)

  const rfqQuery = useRfq(rfqId)
  const rfq = rfqQuery.data
  const actions = rfq ? getRfqAvailableActions(rfq) : null

  const matchesQuery = useRfqMatches(rfqId, Boolean(actions?.canViewMatches))
  const updateMutation = useUpdateRfq(rfqId)
  const publishMutation = usePublishRfq(rfqId)
  const closeMutation = useCloseRfq(rfqId)
  const copyMutation = useCopyRfq()

  if (rfqQuery.isPending) {
    return (
      <AppPageShell crumbs={[{ label: "Yêu cầu báo giá", to: "/workspace/rfq" }]}>
        <Skeleton className="h-12 w-2/3" />
        <Skeleton className="h-64 w-full" />
      </AppPageShell>
    )
  }

  if (rfqQuery.isError) {
    return (
      <AppPageShell crumbs={[{ label: "Yêu cầu báo giá", to: "/workspace/rfq" }]}>
        <ErrorState
          error={rfqQuery.error}
          entityName="yêu cầu báo giá"
          backHref="/workspace/rfq"
          backLabel="Về danh sách yêu cầu"
          forbiddenDescription="Yêu cầu báo giá chỉ hiển thị cho tổ chức đã tạo."
          onRetry={() => void rfqQuery.refetch()}
        />
      </AppPageShell>
    )
  }

  if (!rfq || !actions) {
    return (
      <AppPageShell crumbs={[{ label: "Yêu cầu báo giá", to: "/workspace/rfq" }]}>
        <ErrorState
          kind="not_found"
          entityName="yêu cầu báo giá"
          backHref="/workspace/rfq"
          backLabel="Về danh sách yêu cầu"
        />
      </AppPageShell>
    )
  }

  const status = rfqStatusMeta(rfq.status)
  const closeReason = rfqCloseReasonLabel(rfq.closeReason)
  const title = `${COFFEE_TYPE_LABEL[rfq.coffeeType]} · ${formatKg(rfq.quantityKg)}`
  const provincesText =
    rfq.sourceProvinceCodes.length > 0
      ? rfq.sourceProvinceCodes
          .map((code) => provinceNameByCode(provincesQuery.data, code))
          .join(", ")
      : "Mọi tỉnh"

  async function handleUpdate(input: RfqInput) {
    try {
      await updateMutation.mutateAsync(input)
      setEditing(false)
      toast.add({
        title: "Đã cập nhật yêu cầu báo giá",
        type: "success",
      })
    } catch {
      /* Shown via updateMutation.error */
    }
  }

  async function handlePublish() {
    try {
      await publishMutation.mutateAsync()
      toast.add({
        title: "Đã đăng yêu cầu báo giá và tìm nguồn phù hợp",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: rfqError(err), type: "error" })
    }
  }

  async function handleClose() {
    try {
      await closeMutation.mutateAsync()
      toast.add({ title: "Đã đóng yêu cầu báo giá", type: "success" })
    } catch (err) {
      toast.add({ title: rfqError(err), type: "error" })
    }
  }

  async function handleCopy() {
    try {
      const copied = await copyMutation.mutateAsync(rfqId)
      toast.add({
        title: "Đã tạo bản nháp mới từ yêu cầu cũ",
        type: "success",
      })
      navigate(`/workspace/rfq/${encodeURIComponent(copied.rfqId)}`)
    } catch (err) {
      toast.add({ title: rfqError(err), type: "error" })
    }
  }

  const moreItems: DropdownMenuItem[] = [
    ...(actions.canEdit
      ? [
          {
            key: "edit",
            label: editing ? "Đóng chỉnh sửa" : "Sửa yêu cầu",
            onSelect: () => setEditing((open) => !open),
          },
        ]
      : []),
    ...(actions.canCopy
      ? [
          {
            key: "copy",
            label: "Tạo bản sao RFQ mới",
            onSelect: () => void handleCopy(),
          },
        ]
      : []),
    ...(actions.canClose
      ? [
          {
            key: "close",
            label: "Đóng yêu cầu",
            danger: true,
            onSelect: () => void handleClose(),
          },
        ]
      : []),
  ]

  return (
    <AppPageShell crumbs={[]}>
      <title>{`${title} — AgriContract`}</title>

      <PageHeader
        crumbs={[
          { label: "Yêu cầu báo giá", to: "/workspace/rfq" },
          { label: title },
        ]}
        badges={[
          <StatusBadge key="status" variant={status.variant}>
            {status.label}
          </StatusBadge>,
          ...(rfq.requireEudrPass
            ? [
                <StatusBadge key="eudr" variant="success">
                  Bắt buộc EUDR
                </StatusBadge>,
              ]
            : []),
        ]}
        title={title}
        subtitle={
          closeReason
            ? `${closeReason}${rfq.closedAt ? ` · ${vietnamTime(rfq.closedAt)}` : ""}`
            : `Phiên bản ${rfq.version} · Cần trước ${vietnamTime(rfq.needByDate)} · ${provincesText}`
        }
        action={
          actions.canPublish ? (
            <Button
              size="lg"
              className="w-full sm:w-auto"
              disabled={publishMutation.isPending}
              onClick={() => void handlePublish()}
            >
              <span>
                {publishMutation.isPending
                  ? "Đang đăng…"
                  : "Đăng tìm nguồn ngay"}
              </span>
            </Button>
          ) : undefined
        }
        menu={
          moreItems.length > 0 ? (
            <DropdownMenu
              triggerLabel="Thao tác khác"
              triggerText="Thêm"
              items={moreItems}
            />
          ) : undefined
        }
      />

      {rfq.overOffered ? (
        <Banner variant="warning">
          Tổng khối lượng đã gửi đề nghị và đã ký vượt quá khối lượng cần mua của yêu cầu này. Bạn vẫn có thể tiếp tục nhưng nên kiểm tra lại trước khi gửi thêm đề nghị.
        </Banner>
      ) : null}

      <TwoColumn
        aside={<RfqDetailAside rfq={rfq} provincesText={provincesText} />}
      >
        {editing && actions.canEdit ? (
          <RfqForm
            initial={rfq}
            lockCoffeeType={!actions.canChangeCoffeeType}
            submitLabel="Lưu thay đổi"
            busy={updateMutation.isPending}
            errorMessage={
              updateMutation.isError ? rfqError(updateMutation.error) : null
            }
            onSubmit={(input) => void handleUpdate(input)}
            onCancel={() => setEditing(false)}
          />
        ) : actions.canViewMatches ? (
          <section className="space-y-4">
            <div className="space-y-1">
              <h2 className="text-h2 font-bold text-text-primary">
                Nguồn hàng phù hợp (từ 75/100 điểm)
              </h2>
              <p className="text-meta text-text-secondary">
                Chấm điểm theo 5 tiêu chí: Chất lượng 40 · Giá 30 · Ngày có hàng 15 · Tỉnh 10 · Khối lượng 5.
              </p>
            </div>
            {matchesQuery.isPending ? (
              <div className="space-y-3" role="status" aria-label="Đang tải nguồn phù hợp">
                <Skeleton className="h-44 w-full rounded-lg" />
                <Skeleton className="h-44 w-full rounded-lg" />
              </div>
            ) : matchesQuery.isError ? (
              <ErrorState
                error={matchesQuery.error}
                title="Chưa tải được danh sách nguồn hàng phù hợp"
                onRetry={() => void matchesQuery.refetch()}
              />
            ) : (
              <RfqMatchList
                rfqId={rfq.rfqId}
                matches={matchesQuery.data?.content ?? []}
              />
            )}
          </section>
        ) : (
          <section className="space-y-4 rounded-lg border border-border bg-surface p-6">
            <h2 className="text-h2 font-bold text-text-primary">
              Bản nháp chưa đăng
            </h2>
            <p className="text-meta text-text-secondary">
              Kiểm tra lại thông số bên phải rồi bấm «Đăng tìm nguồn ngay» để hệ thống chấm điểm các tin bán phù hợp.
            </p>
            {rfq.note ? (
              <div className="rounded-md bg-surface-subtle p-4 text-meta text-text-secondary">
                {rfq.note}
              </div>
            ) : null}
          </section>
        )}
      </TwoColumn>
    </AppPageShell>
  )
}
