import { useState } from "react"
import { vietnamDateTimeShort } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { EmptyState } from "@/shared/ui/empty-state"
import { Pagination } from "@/shared/ui/pagination"
import { SkeletonPanel } from "@/shared/ui/skeleton"
import type { EmailIntakeFailure } from "../api/level2-intake"
import { useEmailIntakeFailures } from "../hooks/use-level2-intake"
import { level2ErrorMessage } from "../lib/errors"

const PAGE_SIZE = 20

export function IntakeFailuresTab() {
  const [page, setPage] = useState(0)
  const failures = useEmailIntakeFailures(page, PAGE_SIZE)

  if (failures.isPending) return <SkeletonPanel className="h-64" />
  if (failures.isError)
    return (
      <Banner
        role="alert"
        variant="danger"
        actionLabel="Thử lại"
        onAction={() => void failures.refetch()}
      >
        {level2ErrorMessage(failures.error)}
      </Banner>
    )

  const { content, totalElements } = failures.data
  if (totalElements === 0)
    return (
      <EmptyState
        title="Không có mail lỗi"
        description="Mail báo cáo hệ thống không nhận được, ví dụ sai loại tệp, quá dung lượng hoặc có virus, sẽ hiện ở đây."
      />
    )

  const totalPages = Math.ceil(totalElements / PAGE_SIZE)

  return (
    <div className="space-y-4">
      <Banner variant="info">
        Các mail này chưa vào hệ thống. Liên hệ tổ chức giám định gửi lại, hoặc
        nhận tệp rồi nộp ở mục “Tải lên thủ công”.
      </Banner>
      <ul className="list-none space-y-3 p-0">
        {content.map((item) => (
          <IntakeFailureRow key={item.id} item={item} />
        ))}
      </ul>
      {totalPages > 1 ? (
        <Pagination
          page={page + 1}
          totalPages={totalPages}
          onPageChange={(next) => setPage(next - 1)}
        />
      ) : null}
    </div>
  )
}

/** The mail's own details are often null: then `reason` is all there is. */
function IntakeFailureRow({ item }: { item: EmailIntakeFailure }) {
  return (
    <li className="space-y-1 rounded-md border border-border bg-surface p-4">
      {item.subject ? (
        <h2 className="text-h3 font-bold break-words text-text-primary">
          {item.subject}
        </h2>
      ) : null}
      <p className="text-sm break-words text-text-primary">{item.reason}</p>
      {item.attachmentName ? (
        <p className="text-meta break-words text-text-secondary">
          {`Tệp: ${item.attachmentName}`}
        </p>
      ) : null}
      <p className="text-meta text-text-secondary">
        {[
          `Nhận lúc ${vietnamDateTimeShort(item.receivedAt)}`,
          item.senderDomain ? `Từ ${item.senderDomain}` : null,
        ]
          .filter(Boolean)
          .join(" · ")}
      </p>
    </li>
  )
}
