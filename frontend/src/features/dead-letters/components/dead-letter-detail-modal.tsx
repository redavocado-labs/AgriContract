import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { KeyValueList, type KeyValueItem } from "@/shared/ui/key-value-list"
import { Modal } from "@/shared/ui/modal"
import { StatusBadge } from "@/shared/ui/status-badge"
import { getDeadLetterAvailableActions } from "../lib/available-actions"
import {
  deadLetterEventTypeLabel,
  deadLetterStatusMeta,
} from "../lib/presentation"
import {
  DLQ_SERVICE_LABELS,
  type DeadLetter,
  type DeadLetterActionKind,
  type DeadLetterRoleMode,
  type DlqService,
} from "../types/dead-letter"
import { CopyableId } from "./copyable-id"

interface DeadLetterDetailModalProps {
  item: DeadLetter | null
  service: DlqService
  roleMode: DeadLetterRoleMode
  viewerUserId?: string | null
  onOpenChange: (open: boolean) => void
  onSelectAction: (item: DeadLetter, action: DeadLetterActionKind) => void
}

export function DeadLetterDetailModal({
  item,
  service,
  roleMode,
  viewerUserId,
  onOpenChange,
  onSelectAction,
}: DeadLetterDetailModalProps) {
  if (!item) {
    return (
      <Modal
        open={false}
        onOpenChange={onOpenChange}
        size="lg"
        title="Chi tiết thông điệp lỗi"
      >
        <div />
      </Modal>
    )
  }

  const actions = getDeadLetterAvailableActions(item, roleMode, viewerUserId)
  const statusMeta = deadLetterStatusMeta(item.status)

  const items: KeyValueItem[] = [
    { key: "service", label: "Dịch vụ", value: DLQ_SERVICE_LABELS[service] },
    {
      key: "eventType",
      label: "Loại sự kiện",
      value: deadLetterEventTypeLabel(item.eventType),
      wrapValue: true,
    },
    {
      key: "status",
      label: "Trạng thái",
      value: (
        <span className="inline-flex flex-wrap items-center gap-1.5 sm:justify-end">
          <StatusBadge variant={statusMeta.variant}>
            {statusMeta.label}
          </StatusBadge>
          {item.approvalRequired ? (
            <StatusBadge variant="locked">Cần ADMIN duyệt</StatusBadge>
          ) : null}
        </span>
      ),
    },
    {
      key: "queue",
      label: "Hàng đợi",
      value: <span className="break-all font-mono">{item.queue}</span>,
      wrapValue: true,
    },
    {
      key: "routingKey",
      label: "Khoá định tuyến",
      value: (
        <span className="break-all font-mono">{item.originalRoutingKey}</span>
      ),
      wrapValue: true,
    },
    {
      key: "eventId",
      label: "Mã sự kiện",
      value: item.eventId ? (
        <CopyableId value={item.eventId} fieldName="mã sự kiện" />
      ) : (
        "Không đọc được"
      ),
      wrapValue: true,
    },
    {
      key: "correlationId",
      label: "Mã tương quan",
      value: item.correlationId ? (
        <CopyableId value={item.correlationId} fieldName="mã tương quan" />
      ) : (
        "Chưa có"
      ),
      wrapValue: true,
    },
    {
      key: "deadLetterId",
      label: "Mã bản ghi lỗi",
      value: (
        <CopyableId value={item.deadLetterId} fieldName="mã bản ghi lỗi" />
      ),
      wrapValue: true,
    },
    {
      key: "failureCount",
      label: "Số lần lỗi",
      value: `${item.failureCount} lần`,
    },
    {
      key: "occurredAt",
      label: "Thời điểm sự kiện",
      value: item.occurredAt ? vietnamTime(item.occurredAt) : "Chưa có",
      wrapValue: true,
    },
    {
      key: "firstFailedAt",
      label: "Lần lỗi đầu",
      value: vietnamTime(item.firstFailedAt),
      wrapValue: true,
    },
    {
      key: "lastFailedAt",
      label: "Lần lỗi cuối",
      value: vietnamTime(item.lastFailedAt),
      wrapValue: true,
    },
    {
      key: "proposedBy",
      label: "Người đề xuất",
      value: item.proposedBy ? (
        <span className="break-all font-mono">{item.proposedBy}</span>
      ) : (
        "Chưa có"
      ),
      wrapValue: true,
    },
    {
      key: "proposedAt",
      label: "Lúc đề xuất",
      value: item.proposedAt ? vietnamTime(item.proposedAt) : "Chưa có",
      wrapValue: true,
    },
    {
      key: "lastReason",
      label: "Lý do gần nhất",
      value: item.lastReason ?? "Chưa có",
      wrapValue: true,
    },
  ]

  function triggerAction(action: DeadLetterActionKind) {
    if (!item) return
    onOpenChange(false)
    onSelectAction(item, action)
  }

  return (
    <Modal
      open={true}
      onOpenChange={onOpenChange}
      size="lg"
      title="Chi tiết thông điệp lỗi"
      footer={
        <div className="flex w-full flex-col-reverse gap-2 sm:w-auto sm:flex-row sm:flex-wrap">
          <Button
            type="button"
            variant="outline"
            onClick={() => onOpenChange(false)}
            className="w-full sm:w-auto"
          >
            <span>Đóng</span>
          </Button>
          {actions.canPark ? (
            <Button
              type="button"
              variant="outline"
              onClick={() => triggerAction("park")}
              className="w-full sm:w-auto"
            >
              <span>Cất đi</span>
            </Button>
          ) : null}
          {actions.canReplay ? (
            <Button
              type="button"
              onClick={() => triggerAction("replay")}
              className="w-full sm:w-auto"
            >
              <span>{actions.replayLabel}</span>
            </Button>
          ) : null}
          {actions.canReject ? (
            <Button
              type="button"
              variant="destructive"
              onClick={() => triggerAction("reject")}
              className="w-full sm:w-auto"
            >
              <span>Từ chối</span>
            </Button>
          ) : null}
          {actions.canApprove ? (
            <Button
              type="button"
              onClick={() => triggerAction("approve")}
              className="w-full sm:w-auto"
            >
              <span>Duyệt gửi lại</span>
            </Button>
          ) : null}
        </div>
      }
    >
      <div className="space-y-4">
        {actions.statusHint ? (
          <Banner
            variant={
              actions.isUnreadable || actions.isSameActorBlocked
                ? "warning"
                : "info"
            }
          >
            {actions.statusHint}
          </Banner>
        ) : null}

        <KeyValueList items={items} variant="plain" />

        <p className="text-caption text-text-muted">
          Vì lý do bảo mật, hệ thống chỉ hiển thị siêu dữ liệu và không hiển thị
          nội dung bên trong thông điệp.
        </p>
      </div>
    </Modal>
  )
}
