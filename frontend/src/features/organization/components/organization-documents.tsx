import { StatusBadge } from "@/shared/ui/status-badge"

/**
 * Document storage has no backend yet (TODO(api): organization-documents).
 * Per ux.md §4, upcoming features show a "Sắp có" note instead of a picker
 * whose files would be silently discarded.
 */
export function OrganizationDocuments() {
  return (
    <section
      className="space-y-3 rounded-lg border border-border bg-surface p-5"
      aria-labelledby="organization-documents-title"
    >
      <div className="grid grid-cols-[minmax(0,1fr)_auto] items-center gap-3">
        <h2
          id="organization-documents-title"
          className="text-h3 font-bold text-text-primary"
        >
          Tài liệu doanh nghiệp
        </h2>
        <StatusBadge variant="neutral">Sắp có</StatusBadge>
      </div>
      <p className="text-meta text-text-secondary">
        Bạn sẽ tải giấy phép kinh doanh và giấy tờ pháp lý tại đây khi hệ thống
        mở chức năng lưu hồ sơ.
      </p>
    </section>
  )
}
