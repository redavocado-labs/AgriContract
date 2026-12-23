import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import type { ActionStatement } from "../hooks/use-consents"

/** In place of the checkbox while the server's sentence is loading or could not be loaded. */
export function StatementUnavailable({
  statement,
}: {
  statement: ActionStatement
}) {
  if (!statement.failed)
    return (
      <p role="status" className="text-sm text-text-secondary">
        Đang tải nội dung cam kết…
      </p>
    )
  return (
    <Banner role="alert" variant="danger">
      <div className="flex flex-wrap items-center gap-3">
        <span>Không tải được nội dung cam kết từ máy chủ.</span>
        <Button variant="outline" onClick={statement.retry}>
          Thử lại
        </Button>
      </div>
    </Banner>
  )
}
