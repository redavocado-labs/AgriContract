import { useRef, useState } from "react"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { Skeleton } from "@/shared/ui/skeleton"
import { useToast } from "@/shared/ui/toast"
import type { Level2Organisation } from "../api/allowlist"
import {
  useCreateLevel2Organisation,
  useLevel2Organisations,
  useUpdateLevel2Organisation,
} from "../hooks/use-level2-allowlist"
import { level2ErrorMessage } from "../lib/errors"
import {
  AllowlistOrgFormModal,
  LookupLinksHint,
  type OrgDraft,
} from "./allowlist-org-form-modal"
import { AllowlistTable } from "./allowlist-table"
import { AllowlistToggleModal } from "./allowlist-toggle-modal"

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

  function openToggle(org: Level2Organisation) {
    setToggleError("")
    toggleKeyRef.current = undefined
    setToggleTarget(org)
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
        <AllowlistTable
          rows={rows}
          onEdit={openEdit}
          onToggle={openToggle}
        />
      )}

      <AllowlistOrgFormModal
        mode={formMode}
        editingOrg={editingOrg}
        draft={draft}
        onDraftChange={setDraft}
        error={formError}
        saving={saving}
        onClose={() => setFormMode(null)}
        onSubmit={(event) => void handleFormSubmit(event)}
      />

      <AllowlistToggleModal
        target={toggleTarget}
        error={toggleError}
        saving={saving}
        onClose={() => setToggleTarget(null)}
        onConfirm={() => void handleConfirmToggle()}
      />
    </div>
  )
}
