import type { CategoryStatus } from "../api/categories"

export const CATEGORY_STATUS_TABS: readonly {
  value: CategoryStatus
  label: string
}[] = [
  { value: "PENDING", label: "Chờ duyệt" },
  { value: "APPROVED", label: "Đang dùng" },
  { value: "REJECTED", label: "Từ chối" },
  { value: "ARCHIVED", label: "Đã lưu trữ" },
]

export const CATEGORY_STATUS_LABELS: Record<CategoryStatus, string> = {
  PENDING: "Chờ duyệt",
  APPROVED: "Đang dùng",
  REJECTED: "Từ chối",
  ARCHIVED: "Đã lưu trữ",
}

export const CATEGORY_STATUS_VARIANTS: Record<
  CategoryStatus,
  "warning" | "success" | "danger" | "neutral"
> = {
  PENDING: "warning",
  APPROVED: "success",
  REJECTED: "danger",
  ARCHIVED: "neutral",
}

export const STAFF_LISTING_STATUS_OPTIONS = [
  { value: "ALL", label: "Tất cả trạng thái" },
  { value: "AVAILABLE", label: "Đang mở bán" },
  { value: "PARTIALLY_COMMITTED", label: "Đã giữ một phần" },
  { value: "PAUSED", label: "Tạm dừng" },
  { value: "CLOSED", label: "Đã đóng" },
  { value: "DRAFT", label: "Bản nháp" },
]

export const STAFF_LISTING_SUSPENDED_OPTIONS = [
  { value: "ALL", label: "Tất cả hiển thị" },
  { value: "true", label: "Đang tạm ẩn" },
  { value: "false", label: "Đang hiển thị" },
]

const STATUS_LABELS: Record<string, string> = {
  DRAFT: "Bản nháp",
  AVAILABLE: "Đang mở bán",
  PARTIALLY_COMMITTED: "Đã giữ một phần",
  PAUSED: "Tạm dừng",
  CLOSED: "Đã đóng",
}

const STATUS_VARIANTS: Record<
  string,
  "success" | "info" | "warning" | "neutral"
> = {
  DRAFT: "neutral",
  AVAILABLE: "success",
  PARTIALLY_COMMITTED: "info",
  PAUSED: "warning",
  CLOSED: "neutral",
}

export function staffListingStatusLabel(status: string): string {
  return Object.hasOwn(STATUS_LABELS, status)
    ? (STATUS_LABELS[status] ?? "Trạng thái khác")
    : "Trạng thái khác"
}

export function staffListingStatusVariant(
  status: string
): "success" | "info" | "warning" | "neutral" {
  return Object.hasOwn(STATUS_VARIANTS, status)
    ? (STATUS_VARIANTS[status] ?? "neutral")
    : "neutral"
}
