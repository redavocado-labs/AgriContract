import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { Textarea } from "@/shared/ui/textarea"
import { TextInput } from "@/shared/ui/text-input"
import type { Level2Organisation, LookupSource } from "../api/allowlist"
import { LOOKUP_SOURCES } from "../lib/level2-status"

export interface OrgDraft {
  name: string
  requestEmail: string
  certificateNumber: string
  lookupSource: LookupSource
  note: string
}

export function LookupLinksHint() {
  return (
    <div className="rounded-sm border border-border bg-page-bg px-3 py-2 text-xs text-text-secondary">
      <span>Tra cứu chứng nhận công nhận tại: </span>
      {LOOKUP_SOURCES.map((source, index) => (
        <span key={source.value}>
          {index > 0 && " · "}
          <a
            href={source.url}
            target="_blank"
            rel="noopener noreferrer"
            className="text-primary underline"
          >
            {source.label}
          </a>
        </span>
      ))}
    </div>
  )
}

export function AllowlistOrgFormModal({
  mode,
  editingOrg,
  draft,
  onDraftChange,
  error,
  saving,
  onClose,
  onSubmit,
}: {
  mode: "add" | "edit" | null
  editingOrg: Level2Organisation | null
  draft: OrgDraft
  onDraftChange: (next: OrgDraft) => void
  error: string
  saving: boolean
  onClose: () => void
  onSubmit: (event: React.FormEvent) => void
}) {
  return (
    <Modal
      open={mode !== null}
      onOpenChange={(open) => !saving && !open && onClose()}
      title={
        mode === "add"
          ? "Thêm tổ chức giám định cấp 2"
          : `Cập nhật ${editingOrg?.name ?? ""}`
      }
      footer={
        <>
          <Button
            type="button"
            variant="outline"
            disabled={saving}
            onClick={onClose}
          >
            Huỷ
          </Button>
          <Button type="submit" form="l2-org-form" disabled={saving}>
            {saving ? "Đang lưu…" : mode === "add" ? "Thêm mới" : "Lưu thay đổi"}
          </Button>
        </>
      }
    >
      <form
        id="l2-org-form"
        className="space-y-3"
        onSubmit={onSubmit}
      >
        <TextInput
          id="l2-org-name"
          label="Tên tổ chức"
          required
          disabled={mode === "edit" || saving}
          value={draft.name}
          hint={
            mode === "edit"
              ? "Tên tổ chức không thể sửa vì hợp đồng đã ký lưu tên này."
              : undefined
          }
          onChange={(event) =>
            onDraftChange({ ...draft, name: event.target.value })
          }
        />
        <TextInput
          id="l2-org-email"
          type="email"
          label="Email nhận yêu cầu giám định"
          required
          disabled={saving}
          value={draft.requestEmail}
          onChange={(event) =>
            onDraftChange({ ...draft, requestEmail: event.target.value })
          }
        />
        <TextInput
          id="l2-org-cert"
          label="Số chứng nhận công nhận"
          required
          disabled={saving}
          value={draft.certificateNumber}
          onChange={(event) =>
            onDraftChange({ ...draft, certificateNumber: event.target.value })
          }
        />
        <SelectDropdown
          id="l2-org-source"
          label="Nguồn đã tra cứu"
          required
          disabled={saving}
          value={draft.lookupSource}
          options={LOOKUP_SOURCES.map((source) => ({
            value: source.value,
            label: source.label,
          }))}
          onChange={(val) =>
            val &&
            onDraftChange({
              ...draft,
              lookupSource: val as LookupSource,
            })
          }
        />
        <LookupLinksHint />
        <Textarea
          id="l2-org-note"
          label="Ghi chú (không bắt buộc)"
          disabled={saving}
          rows={2}
          maxLength={1000}
          value={draft.note}
          onChange={(event) =>
            onDraftChange({ ...draft, note: event.target.value })
          }
        />
        {error && (
          <Banner role="alert" variant="danger">
            {error}
          </Banner>
        )}
      </form>
    </Modal>
  )
}
