import type { ActionConsentStatement } from "@/features/consents"
import { Banner } from "@/shared/ui/banner"
import { Checkbox } from "@/shared/ui/checkbox"
import { ContentHashDisplay } from "@/shared/ui/content-hash-display"
import type { TerminationRight } from "../types/contract"
import { breachReasonLabel } from "../types/presentation"

interface TerminationConsentBlockProps {
  mode: "propose" | "confirm" | "breach"
  right?: TerminationRight
  contractHash: string | null | undefined
  statementsPending: boolean
  statement: ActionConsentStatement | null
  accepted: boolean
  disabled: boolean
  onAcceptedChange: (accepted: boolean) => void
}

export function TerminationConsentBlock({
  mode,
  right,
  contractHash,
  statementsPending,
  statement,
  accepted,
  disabled,
  onAcceptedChange,
}: TerminationConsentBlockProps) {
  return (
    <>
      {mode === "breach" && right ? (
        <>
          <p className="text-meta text-text-secondary">
            Căn cứ quyết định cuối:{" "}
            <strong className="text-text-primary">
              {breachReasonLabel(right.breachReasonCode)}
            </strong>
            .
          </p>
          <ul className="list-disc space-y-1 pl-5 text-meta text-text-secondary">
            <li>
              Bên vi phạm mất toàn bộ tiền cọc đã khoá cho bên bị hại; cọc của
              bên bị hại được hoàn về chủ.
            </li>
            <li>
              Tiền các đợt đã khoá nhưng chưa cân giao hàng luôn hoàn về bên mua.
            </li>
            <li>
              Phạt vi phạm tính theo tỷ lệ phạt trên các đợt bị bỏ (tối đa 8 %),
              trừ phần cọc đã mất; phần vượt quá (nếu có) là khoản phạt chưa thu
              được chỉ dùng làm bằng chứng trọng tài/toà án.
            </li>
            <li>
              Bên vi phạm bị khoá uy tín theo quy định; hợp đồng khoá mọi thao
              tác giao nhận cho tới khi tiền về hết.
            </li>
          </ul>
        </>
      ) : (
        <ul className="list-disc space-y-1 pl-5 text-meta text-text-secondary">
          <li>
            Hai bên dừng toàn bộ các đợt chưa tất toán, không bên nào bị phạt vi
            phạm và không bị khoá uy tín.
          </li>
          <li>Tiền cọc của hai bên được hoàn trả về đúng chủ sở hữu.</li>
          <li>
            Tiền các đợt đã khoá nhưng chưa cân hàng được hoàn trả về bên mua.
          </li>
          {mode === "propose" && (
            <li>
              Đề nghị có hiệu lực 3 ngày làm việc và tính vào 1 trong tối đa 3
              lượt đề nghị của bạn.
            </li>
          )}
        </ul>
      )}

      {contractHash ? (
        <div className="space-y-1.5 rounded-md border border-border-soft bg-surface-subtle p-3">
          <p className="text-caption font-medium text-text-secondary">
            Mã vân tay điều khoản hợp đồng (SHA-256)
          </p>
          <ContentHashDisplay
            className="max-w-full break-all"
            hash={contractHash}
          />
        </div>
      ) : (
        <Banner variant="warning">
          Chưa có mã vân tay điều khoản hợp lệ để ghi nhận cam kết. Vui lòng tải
          lại hợp đồng.
        </Banner>
      )}

      {statementsPending ? (
        <p className="text-meta text-text-secondary" role="status">
          Đang tải văn bản cam kết…
        </p>
      ) : statement ? (
        <div className="space-y-1.5">
          <Checkbox
            checked={accepted}
            disabled={disabled}
            onCheckedChange={(checked) => onAcceptedChange(Boolean(checked))}
            label={statement.text}
          />
          <p className="text-caption text-text-muted">
            {`Phiên bản cam kết: ${statement.statementVersion}`}
          </p>
        </div>
      ) : (
        <Banner variant="warning">
          Không tải được văn bản cam kết cho thao tác này. Vui lòng thử tải lại.
        </Banner>
      )}
    </>
  )
}
