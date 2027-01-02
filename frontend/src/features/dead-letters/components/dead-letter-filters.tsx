import { useEffect, useState, type FormEvent } from "react"
import { Button } from "@/shared/ui/button"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { TextInput } from "@/shared/ui/text-input"
import {
  DEAD_LETTER_STATUS_OPTIONS,
  parseDeadLetterStatusFilter,
} from "../lib/query-params"
import {
  DLQ_SERVICE_OPTIONS,
  isDlqService,
  MAX_DEAD_LETTER_QUEUE_LENGTH,
  type DeadLetterRoleMode,
  type DeadLetterStatusFilter,
  type DlqService,
} from "../types/dead-letter"

interface DeadLetterFiltersProps {
  roleMode: DeadLetterRoleMode
  service: DlqService
  statusFilter: DeadLetterStatusFilter
  queueFilter: string
  onServiceChange: (service: DlqService) => void
  onStatusChange: (status: DeadLetterStatusFilter) => void
  onQueueChange: (queue: string) => void
}

export function DeadLetterFilters({
  roleMode,
  service,
  statusFilter,
  queueFilter,
  onServiceChange,
  onStatusChange,
  onQueueChange,
}: DeadLetterFiltersProps) {
  const [queueDraft, setQueueDraft] = useState(queueFilter)

  useEffect(() => {
    setQueueDraft(queueFilter)
  }, [queueFilter])

  function handleQueueSubmit(event: FormEvent) {
    event.preventDefault()
    onQueueChange(queueDraft)
  }

  return (
    <div className="space-y-4">
      <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
        <SelectDropdown
          id="dead-letter-service"
          label="Dịch vụ"
          options={DLQ_SERVICE_OPTIONS}
          value={service}
          onChange={(nextValue) => {
            if (!isDlqService(nextValue)) return
            onServiceChange(nextValue)
          }}
        />

        <form
          onSubmit={handleQueueSubmit}
          className="flex flex-col gap-2 sm:flex-row sm:items-end md:col-span-2"
        >
          <TextInput
            id="dead-letter-queue"
            label="Hàng đợi (khớp chính xác)"
            value={queueDraft}
            maxLength={MAX_DEAD_LETTER_QUEUE_LENGTH}
            onChange={(event) => setQueueDraft(event.target.value)}
            placeholder="Nhập tên hàng đợi đầy đủ…"
            containerClassName="flex-1"
          />
          <div className="flex gap-2">
            <Button
              type="submit"
              variant="outline"
              className="flex-1 sm:flex-none"
            >
              <span>Lọc</span>
            </Button>
            {queueFilter ? (
              <Button
                type="button"
                variant="ghost"
                onClick={() => {
                  setQueueDraft("")
                  onQueueChange("")
                }}
                className="flex-1 sm:flex-none"
              >
                <span>Xoá lọc</span>
              </Button>
            ) : null}
          </div>
        </form>
      </div>

      <SegmentedControl
        options={DEAD_LETTER_STATUS_OPTIONS}
        value={statusFilter}
        onChange={(nextStatus) =>
          onStatusChange(parseDeadLetterStatusFilter(nextStatus, roleMode))
        }
        aria-label="Lọc trạng thái thông điệp lỗi"
      />
    </div>
  )
}
