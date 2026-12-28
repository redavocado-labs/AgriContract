import type { CSSProperties, ReactNode } from "react"

import { cn } from "@/shared/lib/utils"

interface DataTableColumn<T> {
  key: string
  header: string
  /** Đơn vị fr cho grid-template-columns, vd "1.2fr". Mặc định "1fr". */
  width?: string
  align?: "left" | "right"
  /** Khi bảng xếp dọc: bỏ nhãn cột, nội dung chiếm cả dòng (cột tên, cột nút). */
  stackPlain?: boolean
  render: (row: T) => ReactNode
}

interface DataTableProps<T> {
  columns: DataTableColumn<T>[]
  rows: T[]
  rowKey: (row: T) => string
  rowClassName?: (row: T) => string | undefined
  /** Vằn xen kẽ hàng lẻ. Ledger table thường tắt (mockup vẫn để mặc định bật). */
  zebra?: boolean
  /** Dưới mốc này mỗi hàng xếp dọc thành "nhãn: giá trị", không phải kéo ngang mới thấy nút. */
  stackBelow?: StackBreakpoint
  className?: string
}

type StackBreakpoint = "md" | "xl"

const stackStyles: Record<
  StackBreakpoint,
  { header: string; row: string; cell: string; labeled: string; right: string }
> = {
  md: {
    header: "hidden md:grid",
    row: "flex flex-col gap-2.5 md:grid md:gap-y-0",
    cell: "md:block",
    labeled:
      "flex items-start justify-between gap-3 before:shrink-0 before:text-caption before:text-text-secondary before:content-[attr(data-label)] text-right md:text-left md:before:hidden",
    right: "md:text-right",
  },
  xl: {
    header: "hidden xl:grid",
    row: "flex flex-col gap-2.5 xl:grid xl:gap-y-0",
    cell: "xl:block",
    labeled:
      "flex items-start justify-between gap-3 before:shrink-0 before:text-caption before:text-text-secondary before:content-[attr(data-label)] text-right xl:text-left xl:before:hidden",
    right: "xl:text-right",
  },
}

/**
 * Dùng chung cho Data table lẫn Ledger table — khác biệt duy nhất giữa 2 loại
 * là bộ columns caller truyền vào (ledger không có cột thao tác), không cần 2 component.
 */
function DataTable<T>({
  columns,
  rows,
  rowKey,
  rowClassName,
  zebra = true,
  stackBelow,
  className,
}: DataTableProps<T>) {
  const gridTemplateColumns = columns.map((column) => column.width ?? "1fr").join(" ")
  const columnStyle: CSSProperties = { gridTemplateColumns }
  const stack = stackBelow ? stackStyles[stackBelow] : null

  return (
    <div
      data-slot="data-table"
      className={cn("overflow-hidden rounded-md border-[0.5px] border-border bg-surface", className)}
    >
      <div
        className={cn(
          "items-center gap-x-4 bg-surface-muted px-5 py-2.5 text-caption text-text-secondary",
          stack ? stack.header : "grid"
        )}
        style={columnStyle}
      >
        {columns.map((column) => (
          <div key={column.key} className={column.align === "right" ? "text-right" : undefined}>
            {column.header}
          </div>
        ))}
      </div>
      {rows.map((row, index) => (
        <div
          key={rowKey(row)}
          className={cn(
            "gap-x-4 border-t-[0.5px] border-border px-5 py-3 text-sm",
            stack ? cn(stack.row, stackBelow === "md" ? "md:items-center" : "xl:items-center") : "grid items-center",
            zebra && index % 2 === 1 && "bg-page-bg",
            rowClassName?.(row)
          )}
          style={columnStyle}
        >
          {columns.map((column) => (
            <div
              key={column.key}
              data-label={stack && !column.stackPlain ? column.header : undefined}
              className={
                stack
                  ? cn(
                      !column.stackPlain && stack.labeled,
                      stack.cell,
                      column.align === "right" && stack.right
                    )
                  : column.align === "right"
                    ? "text-right"
                    : undefined
              }
            >
              {column.render(row)}
            </div>
          ))}
        </div>
      ))}
    </div>
  )
}

export { DataTable }
export type { DataTableColumn }
