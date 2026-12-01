import { cn } from "@/shared/lib/utils"
import { Button } from "@/shared/ui/button"
import { KeyValueList } from "@/shared/ui/key-value-list"
import { MoneyDisplay } from "@/shared/ui/money-display"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { TextInput } from "@/shared/ui/text-input"

interface QuoteBreakdown {
  totalValueVnd: string | number
  depositVnd: string | number
  lockPerMilestoneVnd: string | number
  maxPenaltyVnd?: string | number
}

interface QuotePanelProps {
  unitPriceVnd: string | number
  minOrderKg: number
  availableKg: number
  quantityKg: string
  onQuantityChange: (next: string) => void
  milestoneCount: number
  onMilestoneCountChange: (count: number) => void
  quote?: QuoteBreakdown | null
  problems?: string[]
  isQuoting?: boolean
  isSubmitting?: boolean
  canSubmit?: boolean
  disabledReason?: string
  onSubmit: () => void
  className?: string
}

const MILESTONE_OPTIONS = [
  { key: "1", label: "1" },
  { key: "2", label: "2" },
  { key: "3", label: "3" },
  { key: "4", label: "4" },
]

function formatNumber(n: number): string {
  return new Intl.NumberFormat("vi-VN").format(n)
}

function QuotePanel({
  unitPriceVnd,
  minOrderKg,
  availableKg,
  quantityKg,
  onQuantityChange,
  milestoneCount,
  onMilestoneCountChange,
  quote,
  problems = [],
  isQuoting = false,
  isSubmitting = false,
  canSubmit = true,
  disabledReason,
  onSubmit,
  className,
}: QuotePanelProps) {
  const parsedQty = Number(quantityKg)
  const isValidNumber = Number.isFinite(parsedQty) && parsedQty > 0
  let rangeError: string | undefined
  if (quantityKg.trim() !== "") {
    if (!isValidNumber || parsedQty < minOrderKg) {
      rangeError = `Ít nhất ${formatNumber(minOrderKg)} kg`
    } else if (parsedQty > availableKg) {
      rangeError = `Tối đa ${formatNumber(availableKg)} kg hiện có`
    }
  }

  const blockReason = rangeError ?? disabledReason ?? problems[0]
  const submitDisabled =
    !canSubmit ||
    !isValidNumber ||
    Boolean(rangeError) ||
    problems.length > 0 ||
    isQuoting ||
    isSubmitting

  const ctaLabel = isSubmitting
    ? "Đang gửi đề nghị…"
    : isValidNumber
      ? `Gửi đề nghị · giữ ${formatNumber(parsedQty)} kg`
      : "Gửi đề nghị hợp đồng"

  return (
    <section
      data-slot="quote-panel"
      aria-label="Báo giá thử"
      className={cn(
        "space-y-5 rounded-lg border border-border bg-surface p-5",
        className
      )}
    >
      <div className="space-y-1 border-b border-border-soft pb-4">
        <div className="text-caption text-text-muted">Đơn giá chào bán</div>
        <div className="flex items-baseline gap-1.5">
          <span className="text-money-lg font-bold text-text-primary whitespace-nowrap tabular-nums">
            <MoneyDisplay amount={unitPriceVnd} sign="neutral" emphasis="large" />
          </span>
          <span className="text-meta text-text-secondary whitespace-nowrap">
            / kg
          </span>
        </div>
      </div>

      <TextInput
        label="Khối lượng đặt mua (kg)"
        inputMode="numeric"
        value={quantityKg}
        onChange={(event) => onQuantityChange(event.target.value)}
        error={rangeError}
        hint={`Từ ${formatNumber(minOrderKg)} kg đến ${formatNumber(availableKg)} kg`}
      />

      <div className="space-y-2">
        <div className="text-body-sm font-semibold text-text-primary">
          Số đợt giao hàng
        </div>
        <SegmentedControl
          aria-label="Số đợt giao hàng"
          options={MILESTONE_OPTIONS}
          value={String(milestoneCount)}
          onChange={(key) => onMilestoneCountChange(Number(key))}
          className="grid w-full grid-cols-4"
        />
      </div>

      {quote ? (
        <KeyValueList
          items={[
            {
              label: "Tổng giá trị hợp đồng",
              value: <MoneyDisplay amount={quote.totalValueVnd} sign="neutral" />,
              tone: "primary",
            },
            {
              label: "Tiền cọc cần khoá",
              value: <MoneyDisplay amount={quote.depositVnd} sign="neutral" />,
              tone: "locked",
            },
            {
              label: "Khoá mỗi đợt giao",
              value: (
                <MoneyDisplay amount={quote.lockPerMilestoneVnd} sign="neutral" />
              ),
            },
            ...(quote.maxPenaltyVnd !== undefined
              ? [
                  {
                    label: "Mức phạt tối đa",
                    value: (
                      <MoneyDisplay amount={quote.maxPenaltyVnd} sign="neutral" />
                    ),
                    tone: "warn" as const,
                  },
                ]
              : []),
          ]}
        />
      ) : null}

      <div className="space-y-2">
        {problems.length > 0 ? (
          <ul className="space-y-1 text-caption font-semibold text-danger">
            {problems.map((problem) => (
              <li key={problem}>{problem}</li>
            ))}
          </ul>
        ) : blockReason ? (
          <p className="text-caption font-semibold text-danger">{blockReason}</p>
        ) : null}

        <Button
          type="button"
          size="lg"
          fullWidth
          disabled={submitDisabled}
          onClick={onSubmit}
        >
          <span>{ctaLabel}</span>
        </Button>
      </div>
    </section>
  )
}

export { QuotePanel }
export type { QuoteBreakdown, QuotePanelProps }
