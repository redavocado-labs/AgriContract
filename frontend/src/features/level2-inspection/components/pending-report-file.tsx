import { useState } from "react"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { downloadLevel2ReportFile } from "../api/level2-intake"
import { level2ErrorMessage } from "../lib/errors"

/** Opens the report file in a new tab. The reviewer must do it before deciding. */
export function PendingReportFile({
  reportId,
  opened,
  onOpened,
}: {
  reportId: string
  opened: boolean
  onOpened: () => void
}) {
  const [opening, setOpening] = useState(false)
  const [error, setError] = useState("")

  async function handleOpen() {
    setError("")
    setOpening(true)
    try {
      const url = URL.createObjectURL(await downloadLevel2ReportFile(reportId))
      window.open(url, "_blank", "noopener")
      window.setTimeout(() => URL.revokeObjectURL(url), 60_000)
      onOpened()
    } catch (failure) {
      setError(level2ErrorMessage(failure))
    } finally {
      setOpening(false)
    }
  }

  const label = opened ? "Mở lại tệp báo cáo" : "Mở tệp báo cáo"

  return (
    <div className="space-y-3">
      <Button
        type="button"
        variant="outline"
        className="w-full sm:w-auto"
        disabled={opening}
        onClick={() => void handleOpen()}
      >
        {opening ? "Đang mở tệp…" : label}
      </Button>
      <p className="text-meta text-text-secondary">
        {opened
          ? "Tệp mở ở thẻ mới. Đối chiếu nội dung trước khi duyệt hoặc từ chối."
          : "Bạn cần mở tệp báo cáo trước khi duyệt hoặc từ chối."}
      </p>
      {error ? (
        <Banner role="alert" variant="danger">
          {error}
        </Banner>
      ) : null}
    </div>
  )
}
