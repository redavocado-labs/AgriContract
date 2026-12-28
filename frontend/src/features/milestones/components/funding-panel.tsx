import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { FactGrid } from "@/shared/ui/fact-grid"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { useToast } from "@/shared/ui/toast"
import { retryMilestoneFunding, type MilestoneDetail } from "../api/milestones"
import { useMilestoneCommand } from "../hooks/use-milestone"
import { fundingFailureReasonLabel, fundingLabel } from "../lib/presentation"
import { Panel, ServerDeadline } from "./milestone-parts"

export function FundingPanel({
  detail,
  operator,
}: {
  detail: MilestoneDetail
  operator: boolean
}) {
  const m = detail.milestone
  const cure = m.fundingCure ?? null
  const failureReason = m.fundingFailureReason ?? null
  const toast = useToast()
  const command = useMilestoneCommand(detail, "funding")
  const failed = m.fundingStatus === "FUNDING_FAILED"
  const hasFailureContext =
    failed ||
    (m.fundingStatus === "FUNDING_PENDING" && (!!failureReason || !!cure))
  return (
    <Panel
      title="Chờ khoá tiền đợt"
      description="Bên bán không bị tính trễ hạn giao khi tiền đợt chưa khoá xong; hạn giao tự động lùi trong hạn giao cuối."
    >
      <FactGrid
        variant="plain"
        columns={2}
        items={[
          {
            label: "Trạng thái khoá tiền",
            value: fundingLabel[m.fundingStatus],
          },
          {
            label: "Ngày yêu cầu khoá",
            value: vietnamTime(m.fundingScheduledDate),
          },
          {
            label: "Số tiền đợt",
            wide: "phone" as const,
            value: m.batchAmount ? (
              <MoneyDisplay amount={m.batchAmount} emphasis="inherit" />
            ) : (
              "Chốt khi yêu cầu khoá"
            ),
          },
          ...(hasFailureContext && failureReason
            ? [
                {
                  label: "Lý do khoá thất bại",
                  wide: "phone" as const,
                  value: fundingFailureReasonLabel(failureReason),
                },
              ]
            : []),
        ]}
      />
      {hasFailureContext && cure?.status === "RUNNING" && cure.deadline && (
        <ServerDeadline
          label="Hạn bên mua khắc phục nộp tiền"
          closesAt={cure.deadline}
        />
      )}
      {hasFailureContext &&
        (cure?.status === "PAUSED" ||
          (failed && !cure && failureReason !== "INSUFFICIENT_BALANCE")) && (
          <Banner variant="info">
            Đang lỗi ngân hàng hoặc hệ thống — đồng hồ khắc phục tạm dừng, không
            tính vào hạn của bên mua.
          </Banner>
        )}
      {hasFailureContext && cure?.status === "BREACH_DECIDED" && (
        <Banner variant="danger">
          Đã quá hạn khắc phục: hệ thống tự động kết luận bên mua vi phạm nghĩa
          vụ nạp tiền (uy tín bên mua bị ảnh hưởng). Bên bán có quyền chấm dứt
          hợp đồng hoặc chờ thêm; nhân viên vận hành vẫn có thể thử khoá lại
          tiền đợt.
        </Banner>
      )}
      {failed && cure?.status !== "BREACH_DECIDED" && (
        <Banner variant="danger">
          Khoá tiền đợt chưa thành công sau các lần thử tự động. Nếu quá hạn
          khắc phục mà tiền đợt vẫn chưa khoá được, hệ thống tự động quy lỗi bên
          mua (không nạp tiền đúng hạn) và bên bán có quyền chấm dứt hợp đồng.
        </Banner>
      )}
      {failed && operator && (
        <div className="space-y-3">
          <p className="text-xs text-text-secondary">
            Thử khoá lại gửi yêu cầu tới ngân hàng và giữ nguyên thời hạn khắc
            phục còn lại nếu bên mua vẫn thiếu tiền.
          </p>
          {command.error && (
            <Banner role="alert" variant="danger">
              {command.error}
            </Banner>
          )}
          <Button
            className="w-full sm:w-auto"
            disabled={command.busy}
            onClick={() =>
              void command
                .run(null, (key) =>
                  retryMilestoneFunding(detail.contractId, m.milestoneId, key)
                )
                .then(
                  (ok) =>
                    ok &&
                    toast.add({
                      title: "Đã gửi lệnh khoá lại tiền đợt",
                      type: "success",
                    })
                )
            }
          >
            {command.busy ? "Đang gửi…" : "Thử khoá lại tiền đợt"}
          </Button>
        </div>
      )}
    </Panel>
  )
}
