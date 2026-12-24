import { useEffect, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { parseApiError } from "@/shared/api/errors"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { TextInput } from "@/shared/ui/text-input"
import { Textarea } from "@/shared/ui/textarea"
import { useToast } from "@/shared/ui/toast"
import {
  categoryModerationError,
  type CategoryDetail,
} from "../api/categories"
import {
  moderationKeys,
  useCategoryMutations,
} from "../hooks/use-moderation"
import type { CategoryAction } from "../lib/available-actions"

const DIALOG_COPY: Record<
  CategoryAction,
  {
    title: string
    submitLabel: string
    description: string
    danger?: boolean
  }
> = {
  approve: {
    title: "Duyệt là danh mục cà phê",
    submitLabel: "Duyệt là danh mục cà phê",
    description:
      "Danh mục sẽ được duyệt ở trạng thái Đang dùng và gán ngành hàng cà phê để người bán sử dụng.",
  },
  assignCommodity: {
    title: "Gán ngành hàng cà phê",
    submitLabel: "Duyệt là danh mục cà phê",
    description:
      "Danh mục đang dùng chưa có ngành hàng sẽ được gán vào ngành cà phê.",
  },
  reject: {
    title: "Từ chối đề xuất danh mục",
    submitLabel: "Xác nhận từ chối",
    description: "Nhập lý do để người bán biết vì sao đề xuất không được duyệt.",
    danger: true,
  },
  rename: {
    title: "Đổi tên danh mục",
    submitLabel: "Lưu tên mới",
    description:
      "Tên mới áp dụng cho danh mục này; các sản phẩm và tin bán hiện tại giữ nguyên mã danh mục.",
  },
  archive: {
    title: "Lưu trữ danh mục",
    submitLabel: "Lưu trữ",
    description:
      "Danh mục sẽ bị ẩn khỏi danh sách chọn khi tạo sản phẩm hoặc tin bán mới. Sản phẩm, tin bán và hợp đồng cũ vẫn đọc bình thường.",
    danger: true,
  },
  unarchive: {
    title: "Khôi phục danh mục",
    submitLabel: "Khôi phục",
    description:
      "Danh mục sẽ quay lại trạng thái Đang dùng với đúng mã và tên trước khi lưu trữ.",
  },
}

export function CategoryActionDialog({
  category,
  action,
  onClose,
}: {
  category: CategoryDetail | null
  action: CategoryAction | null
  onClose: () => void
}) {
  const toast = useToast()
  const queryClient = useQueryClient()
  const mutations = useCategoryMutations()

  const [nameInput, setNameInput] = useState("")
  const [reasonInput, setReasonInput] = useState("")
  const [fieldError, setFieldError] = useState("")
  const [submitError, setSubmitError] = useState("")

  useEffect(() => {
    setNameInput(category?.name ?? "")
    setReasonInput("")
    setFieldError("")
    setSubmitError("")
  }, [category?.categoryId, action, category?.name])

  const busy =
    mutations.approve.isPending ||
    mutations.reject.isPending ||
    mutations.assignCommodity.isPending ||
    mutations.rename.isPending ||
    mutations.archive.isPending ||
    mutations.unarchive.isPending

  const copy = action ? DIALOG_COPY[action] : null

  async function handleSubmit() {
    if (!category || !action || busy) return
    setFieldError("")
    setSubmitError("")

    if (action === "rename") {
      const trimmed = nameInput.trim()
      if (trimmed.length < 1 || trimmed.length > 100) {
        setFieldError("Tên danh mục phải từ 1 đến 100 ký tự.")
        return
      }
    }
    if (action === "reject") {
      const trimmed = reasonInput.trim()
      if (trimmed.length < 1) {
        setFieldError("Vui lòng nhập lý do từ chối.")
        return
      }
    }

    try {
      if (action === "approve") {
        await mutations.approve.mutateAsync(category.categoryId)
        toast.add({ title: "Đã duyệt danh mục cà phê", type: "success" })
      } else if (action === "assignCommodity") {
        await mutations.assignCommodity.mutateAsync(category.categoryId)
        toast.add({ title: "Đã gán ngành cà phê cho danh mục", type: "success" })
      } else if (action === "reject") {
        await mutations.reject.mutateAsync({
          categoryId: category.categoryId,
          reason: reasonInput.trim(),
        })
        toast.add({ title: "Đã từ chối đề xuất danh mục", type: "success" })
      } else if (action === "rename") {
        await mutations.rename.mutateAsync({
          categoryId: category.categoryId,
          name: nameInput.trim(),
        })
        toast.add({ title: "Đã cập nhật tên danh mục", type: "success" })
      } else if (action === "archive") {
        await mutations.archive.mutateAsync(category.categoryId)
        toast.add({ title: "Đã lưu trữ danh mục", type: "success" })
      } else if (action === "unarchive") {
        await mutations.unarchive.mutateAsync(category.categoryId)
        toast.add({ title: "Đã khôi phục danh mục", type: "success" })
      }
      onClose()
    } catch (error) {
      const parsed = parseApiError(error)
      if (parsed.status === 409 && parsed.code !== "DUPLICATE_CATEGORY") {
        void queryClient.invalidateQueries({
          queryKey: moderationKeys.categoriesAll,
        })
      }
      setSubmitError(categoryModerationError(error))
    }
  }

  return (
    <Modal
      open={Boolean(category && action)}
      onOpenChange={(next) => {
        if (!next && !busy) onClose()
      }}
      title={copy?.title ?? ""}
      footer={
        <div className="flex w-full flex-col-reverse gap-2 sm:w-auto sm:flex-row">
          <Button
            type="button"
            variant="outline"
            disabled={busy}
            onClick={onClose}
            className="w-full sm:w-auto"
          >
            <span>Huỷ</span>
          </Button>
          <Button
            type="button"
            variant={copy?.danger ? "destructive" : "default"}
            disabled={busy}
            onClick={() => void handleSubmit()}
            className="w-full sm:w-auto"
          >
            <span>{busy ? "Đang xử lý…" : (copy?.submitLabel ?? "")}</span>
          </Button>
        </div>
      }
    >
      {category && action && copy ? (
        <div className="space-y-4">
          <p className="text-body-sm text-text-secondary">
            {`${copy.description} (${category.name})`}
          </p>

          {action === "rename" ? (
            <TextInput
              id="category-rename-input"
              label="Tên danh mục mới"
              required
              maxLength={100}
              value={nameInput}
              disabled={busy}
              error={fieldError || undefined}
              onChange={(e) => {
                setNameInput(e.target.value)
                setFieldError("")
                setSubmitError("")
              }}
            />
          ) : null}

          {action === "reject" ? (
            <Textarea
              id="category-reject-reason"
              label="Lý do từ chối"
              required
              rows={3}
              value={reasonInput}
              disabled={busy}
              error={fieldError || undefined}
              placeholder="Ví dụ: Trùng với danh mục hiện có hoặc ngoài phạm vi mặt hàng cà phê."
              onChange={(e) => {
                setReasonInput(e.target.value)
                setFieldError("")
                setSubmitError("")
              }}
            />
          ) : null}

          {submitError ? (
            <Banner role="alert" variant="danger">
              {submitError}
            </Banner>
          ) : null}
        </div>
      ) : null}
    </Modal>
  )
}
