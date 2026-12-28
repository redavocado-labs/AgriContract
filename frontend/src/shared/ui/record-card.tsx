import type { ReactNode } from "react"

import { cn } from "@/shared/lib/utils"

interface RecordCardRow {
  key?: string
  label: string
  value: ReactNode
}

interface RecordCardProps {
  /** Mã HĐ/mã bút toán mono, góc trên trái. */
  code?: ReactNode
  /** StatusBadge, góc trên phải. */
  badge?: ReactNode
  /** Số tiền lớn nổi bật (dùng cho ledger card) — nằm dưới header, trên rows. */
  highlight?: ReactNode
  /** Cặp nhãn–giá trị (dùng cho data-table card). */
  rows?: RecordCardRow[]
  /** Dòng phụ 1 dòng (dùng cho master-detail row, thay cho rows). */
  subtitle?: ReactNode
  /** Icon checkbox tự vẽ ở feature layer (dùng cho bulk-select). */
  checkbox?: ReactNode
  selected?: boolean
  /** Hiện chevron_right — báo đây là hàng chạm để mở chi tiết (master-detail). */
  chevron?: boolean
  onClick?: () => void
  className?: string
}

/**
 * Gộp 3 pattern mobile (DataTable→cards, LedgerTable→cards, master-detail row)
 * vào 1 component data-driven — khác biệt chỉ ở props truyền vào, không cần 3 file.
 */
function RecordCard({
  code,
  badge,
  highlight,
  rows,
  subtitle,
  checkbox,
  selected,
  chevron,
  onClick,
  className,
}: RecordCardProps) {
  const cardClass = cn(
    "flex w-full items-start gap-3 rounded-lg border-[0.5px] bg-surface px-3.5 py-3.5 text-left transition-colors",
    onClick && "cursor-pointer hover:border-border-strong focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary/30",
    selected ? "border-[1.5px] border-primary" : "border-border",
    className
  )

  const content = (
    <>
      {checkbox}
      <div className="min-w-0 flex-1">
        {code || badge ? (
          <div
            className={cn(
              "flex items-center justify-between gap-2",
              (rows?.length || highlight || subtitle) && "mb-3"
            )}
          >
            {code ? (
              <span className="min-w-0 text-body-sm font-semibold break-words text-text-primary">{code}</span>
            ) : null}
            {badge}
          </div>
        ) : null}
        {highlight ? <div className="mb-3">{highlight}</div> : null}
        {subtitle ? <div className="mb-1 text-caption text-text-secondary">{subtitle}</div> : null}
        {rows?.map((row, index) => (
          <div
            key={row.key ?? row.label}
            className={cn(
              "flex items-baseline justify-between gap-4 py-1.5 text-sm",
              index > 0 && "border-t-[0.5px] border-surface-muted"
            )}
          >
            <span className="shrink-0 text-text-secondary">{row.label}</span>
            <span className="min-w-0 text-right text-text-primary">{row.value}</span>
          </div>
        ))}
      </div>
      {chevron ? (
        <span aria-hidden="true" className="ms mt-0.5 shrink-0 text-2xl text-text-muted">chevron_right</span>
      ) : null}
    </>
  )

  if (onClick) {
    return (
      <button type="button" onClick={onClick} className={cardClass}>
        {content}
      </button>
    )
  }

  return <div className={cardClass}>{content}</div>
}

export { RecordCard }
export type { RecordCardRow }
