import { useRef, useState } from "react"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { DataTable, type DataTableColumn } from "@/shared/ui/data-table"
import { EmptyState } from "@/shared/ui/empty-state"
import { Modal } from "@/shared/ui/modal"
import { RecordCard } from "@/shared/ui/record-card"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { Textarea } from "@/shared/ui/textarea"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import type { Level2Organisation, LookupSource } from "../api/allowlist"
import {
  useCreateLevel2Organisation,
  useLevel2Organisations,
  useUpdateLevel2Organisation,
} from "../hooks/use-level2-allowlist"
import { level2ErrorMessage } from "../lib/errors"
import { LOOKUP_SOURCES, lookupSourceMeta } from "../lib/level2-status"

interface OrgDraft {
  name: string
  requestEmail: string
  certificateNumber: string
  lookupSource: LookupSource
  note: string
}

const emptyDraft = (): OrgDraft => ({
  name: "",
  requestEmail: "",
  certificateNumber: "",
  lookupSource: "BOA_VIAS",
  note: "",
})

function draftFromOrg(org: Level2Organisation): OrgDraft {
  return {
    name: org.name,
    requestEmail: org.requestEmail ?? "",
    certificateNumber: org.certificateNumber ?? "",
    lookupSource: org.lookupSource ?? "BOA_VIAS",
    note: org.note ?? "",
  }
}

function LookupLinksHint() {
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

export function AdminAllowlistWorkbench() {
  const toast = useToast()
  const list = useLevel2Organisations(true)
  const createMut = useCreateLevel2Organisation()
  const updateMut = useUpdateLevel2Organisation()

  const [formMode, setFormMode] = useState<"add" | "edit" | null>(null)
  const [editingOrg, setEditingOrg] = useState<Level2Organisation | null>(null)
  const [draft, setDraft] = useState<OrgDraft>(emptyDraft)
  const [formError, setFormError] = useState("")
  const writeKeyRef = useRef<string | undefined>(undefined)

  const [toggleTarget, setToggleTarget] = useState<Level2Organisation | null>(
    null
  )
  const [toggleError, setToggleError] = useState("")
  const toggleKeyRef = useRef<string | undefined>(undefined)

  function openAdd() {
    setEditingOrg(null)
    setDraft(emptyDraft())
    setFormError("")
    writeKeyRef.current = undefined
    setFormMode("add")
  }

  function openEdit(org: Level2Organisation) {
    setEditingOrg(org)
    setDraft(draftFromOrg(org))
    setFormError("")
    writeKeyRef.current = undefined
    setFormMode("edit")
  }

  async function handleFormSubmit(event: React.FormEvent) {
    event.preventDefault()
    setFormError("")

    if (formMode === "add" && !draft.name.trim()) {
      setFormError("Vui lòng nhập tên tổ chức giám định.")
      return
    }
    if (!draft.requestEmail.trim() || !draft.certificateNumber.trim()) {
      setFormError("Vui lòng nhập đủ email nhận yêu cầu và số chứng nhận.")
      return
    }

    if (!writeKeyRef.current) writeKeyRef.current = newIdempotencyKey()
    try {
      if (formMode === "add") {
        await createMut.mutateAsync({
          input: {
            name: draft.name,
            requestEmail: draft.requestEmail,
            certificateNumber: draft.certificateNumber,
            lookupSource: draft.lookupSource,
            note: draft.note,
          },
          idempotencyKey: writeKeyRef.current,
        })
        toast.add({
          title: `Đã thêm tổ chức ${draft.name.trim()}`,
          type: "success",
        })
      } else if (editingOrg) {
        await updateMut.mutateAsync({
          organisationId: editingOrg.organisationId,
          input: {
            requestEmail: draft.requestEmail,
            certificateNumber: draft.certificateNumber,
            lookupSource: draft.lookupSource,
            note: draft.note,
          },
          idempotencyKey: writeKeyRef.current,
        })
        toast.add({
          title: `Đã cập nhật tổ chức ${editingOrg.name}`,
          type: "success",
        })
      }
      writeKeyRef.current = undefined
      setFormMode(null)
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) writeKeyRef.current = undefined
      setFormError(level2ErrorMessage(failure))
    }
  }

  async function handleConfirmToggle() {
    if (!toggleTarget) return
    setToggleError("")
    const nextActive = !toggleTarget.active
    if (!toggleKeyRef.current) toggleKeyRef.current = newIdempotencyKey()
    try {
      await updateMut.mutateAsync({
        organisationId: toggleTarget.organisationId,
        input: { active: nextActive },
        idempotencyKey: toggleKeyRef.current,
      })
      toggleKeyRef.current = undefined
      toast.add({
        title: nextActive
          ? `Đã bật dùng lại ${toggleTarget.name}`
          : `Đã ngừng dùng ${toggleTarget.name}`,
        type: "success",
      })
      setToggleTarget(null)
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) toggleKeyRef.current = undefined
      setToggleError(level2ErrorMessage(failure))
    }
  }

  const rows = list.data ?? []
  const columns: DataTableColumn<Level2Organisation>[] = [
    {
      key: "name",
      header: "Tên tổ chức",
      width: "1.4fr",
      render: (row) => <span className="font-medium">{row.name}</span>,
    },
    {
      key: "email",
      header: "Email nhận yêu cầu",
      width: "1.4fr",
      render: (row) => (
        <span className="font-mono text-xs">{row.requestEmail ?? "—"}</span>
      ),
    },
    {
      key: "cert",
      header: "Số chứng nhận",
      width: "1fr",
      render: (row) => (
        <span className="font-mono text-xs">{row.certificateNumber ?? "—"}</span>
      ),
    },
    {
      key: "source",
      header: "Nguồn tra cứu",
      width: "1fr",
      render: (row) => {
        if (!row.lookupSource) return "—"
        const meta = lookupSourceMeta(row.lookupSource)
        return (
          <a
            href={meta.url}
            target="_blank"
            rel="noopener noreferrer"
            className="text-primary underline"
          >
            {meta.label}
          </a>
        )
      },
    },
    {
      key: "status",
      header: "Trạng thái",
      width: "0.9fr",
      render: (row) => (
        <StatusBadge variant={row.active ? "success" : "neutral"}>
          {row.active ? "Đang dùng" : "Ngừng dùng"}
        </StatusBadge>
      ),
    },
    {
      key: "addedAt",
      header: "Ngày thêm",
      width: "1.2fr",
      render: (row) => (
        <span className="text-xs text-text-secondary">
          {vietnamTime(row.addedAt)}
        </span>
      ),
    },
    {
      key: "actions",
      header: "Thao tác",
      width: "1.2fr",
      align: "right",
      render: (row) => (
        <div className="flex flex-wrap justify-end gap-2">
          <Button
            type="button"
            size="sm"
            variant="outline"
            onClick={() => openEdit(row)}
          >
            Sửa
          </Button>
          <Button
            type="button"
            size="sm"
            variant={row.active ? "ghost" : "outline"}
            onClick={() => {
              setToggleError("")
              toggleKeyRef.current = undefined
              setToggleTarget(row)
            }}
          >
            {row.active ? "Ngừng dùng" : "Dùng lại"}
          </Button>
        </div>
      ),
    },
  ]

  const saving = createMut.isPending || updateMut.isPending

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-text-secondary">
          Chỉ tổ chức đang dùng trong danh sách này mới được chọn làm{" "}
          <span className="font-mono text-xs">level2InspectorOrg</span> khi thương
          lượng hợp đồng mới.
        </p>
        <Button type="button" onClick={openAdd}>
          Thêm tổ chức cấp 2
        </Button>
      </div>

      <LookupLinksHint />

      {list.isPending ? (
        <Skeleton className="h-64" />
      ) : list.isError ? (
        <Banner
          variant="danger"
          actionLabel="Thử lại"
          onAction={() => void list.refetch()}
        >
          {level2ErrorMessage(list.error)}
        </Banner>
      ) : rows.length === 0 ? (
        <EmptyState
          title="Chưa có tổ chức giám định cấp 2"
          description="Thêm tổ chức đã tra cứu công nhận (BoA-VIAS, IAF CertSearch hoặc ILAC) để các bên có thể chọn trong hợp đồng."
          actionLabel="Thêm tổ chức"
          onAction={openAdd}
        />
      ) : (
        <>
          <DataTable
            className="hidden md:block"
            columns={columns}
            rows={rows}
            rowKey={(row) => row.organisationId}
          />
          <div className="space-y-3 md:hidden">
            {rows.map((row) => {
              const sourceMeta = row.lookupSource
                ? lookupSourceMeta(row.lookupSource)
                : null
              return (
                <div
                  key={row.organisationId}
                  className="space-y-3 rounded-md border border-border bg-surface p-4"
                >
                  <RecordCard
                    className="border-0 p-0"
                    code={row.name}
                    subtitle={row.requestEmail ?? "Chưa có email"}
                    badge={
                      <StatusBadge variant={row.active ? "success" : "neutral"}>
                        {row.active ? "Đang dùng" : "Ngừng dùng"}
                      </StatusBadge>
                    }
                    rows={[
                      {
                        label: "Số chứng nhận",
                        value: row.certificateNumber ?? "—",
                      },
                      {
                        label: "Nguồn tra cứu",
                        value: sourceMeta ? (
                          <a
                            href={sourceMeta.url}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="text-primary underline"
                          >
                            {sourceMeta.label}
                          </a>
                        ) : (
                          "—"
                        ),
                      },
                      { label: "Ngày thêm", value: vietnamTime(row.addedAt) },
                    ]}
                  />
                  <div className="flex flex-wrap gap-2 border-t border-border pt-3">
                    <Button
                      type="button"
                      size="sm"
                      variant="outline"
                      onClick={() => openEdit(row)}
                    >
                      Sửa
                    </Button>
                    <Button
                      type="button"
                      size="sm"
                      variant="ghost"
                      onClick={() => {
                        setToggleError("")
                        toggleKeyRef.current = undefined
                        setToggleTarget(row)
                      }}
                    >
                      {row.active ? "Ngừng dùng" : "Dùng lại"}
                    </Button>
                  </div>
                </div>
              )
            })}
          </div>
        </>
      )}

      <Modal
        open={formMode !== null}
        onOpenChange={(open) => !saving && !open && setFormMode(null)}
        title={
          formMode === "add"
            ? "Thêm tổ chức giám định cấp 2"
            : `Cập nhật ${editingOrg?.name ?? ""}`
        }
        footer={
          <>
            <Button
              type="button"
              variant="outline"
              disabled={saving}
              onClick={() => setFormMode(null)}
            >
              Huỷ
            </Button>
            <Button type="submit" form="l2-org-form" disabled={saving}>
              {saving ? "Đang lưu…" : formMode === "add" ? "Thêm mới" : "Lưu thay đổi"}
            </Button>
          </>
        }
      >
        <form
          id="l2-org-form"
          className="space-y-3"
          onSubmit={(event) => void handleFormSubmit(event)}
        >
          <TextInput
            id="l2-org-name"
            label="Tên tổ chức"
            required
            disabled={formMode === "edit" || saving}
            value={draft.name}
            hint={
              formMode === "edit"
                ? "Tên tổ chức không thể sửa vì hợp đồng đã ký lưu tên này."
                : undefined
            }
            onChange={(event) =>
              setDraft({ ...draft, name: event.target.value })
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
              setDraft({ ...draft, requestEmail: event.target.value })
            }
          />
          <TextInput
            id="l2-org-cert"
            label="Số chứng nhận công nhận"
            required
            disabled={saving}
            value={draft.certificateNumber}
            onChange={(event) =>
              setDraft({ ...draft, certificateNumber: event.target.value })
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
              setDraft({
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
              setDraft({ ...draft, note: event.target.value })
            }
          />
          {formError && (
            <Banner role="alert" variant="danger">
              {formError}
            </Banner>
          )}
        </form>
      </Modal>

      <Modal
        open={toggleTarget !== null}
        onOpenChange={(open) => !saving && !open && setToggleTarget(null)}
        size="sm"
        title={
          toggleTarget?.active
            ? "Ngừng dùng tổ chức này?"
            : "Cho phép dùng lại tổ chức này?"
        }
        footer={
          <>
            <Button
              type="button"
              variant="outline"
              disabled={saving}
              onClick={() => setToggleTarget(null)}
            >
              Huỷ
            </Button>
            <Button
              type="button"
              variant={toggleTarget?.active ? "destructive-solid" : "default"}
              disabled={saving}
              onClick={() => void handleConfirmToggle()}
            >
              {saving
                ? "Đang cập nhật…"
                : toggleTarget?.active
                  ? "Xác nhận ngừng dùng"
                  : "Xác nhận dùng lại"}
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <p>
            {toggleTarget?.active
              ? `Sau khi ngừng dùng ${toggleTarget.name}, hợp đồng mới sẽ không chọn được tổ chức này nữa; các hợp đồng đã ký vẫn giữ nguyên.`
              : `Cho phép chọn lại ${toggleTarget?.name ?? ""} trong các hợp đồng mới.`}
          </p>
          {toggleError && (
            <Banner role="alert" variant="danger">
              {toggleError}
            </Banner>
          )}
        </div>
      </Modal>
    </div>
  )
}
