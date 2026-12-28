import { useState } from "react"
import { useNavigate } from "react-router-dom"

import {
  publishRfq,
  RfqForm,
  useCreateRfq,
  type RfqInput,
} from "@/features/rfq"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { parseApiError } from "@/shared/api/errors"
import { PageHeader } from "@/shared/ui/page-header"
import { useToast } from "@/shared/ui/toast"

export function RfqNewPage() {
  const navigate = useNavigate()
  const toast = useToast()
  const createMutation = useCreateRfq()
  const [publishing, setPublishing] = useState(false)

  async function handleSubmit(input: RfqInput, publishImmediately: boolean) {
    try {
      const created = await createMutation.mutateAsync(input)
      if (publishImmediately) {
        setPublishing(true)
        // The draft exists by now: on failure open it, so a retry does not create a second one.
        const published = await publishRfq(created.rfqId).then(
          () => true,
          () => false
        )
        toast.add(
          published
            ? {
                title: "Đã đăng yêu cầu báo giá và bắt đầu tìm nguồn phù hợp",
                type: "success",
              }
            : {
                title: "Đã lưu bản nháp nhưng chưa đăng được. Hãy đăng lại từ trang này.",
                type: "error",
              }
        )
      } else {
        toast.add({
          title: "Đã lưu bản nháp yêu cầu báo giá",
          type: "success",
        })
      }
      navigate(`/workspace/rfq/${encodeURIComponent(created.rfqId)}`)
    } catch {
      /* Error is displayed via createMutation.error */
    }
  }

  const errorMessage = createMutation.isError
    ? parseApiError(createMutation.error).message
    : null

  return (
    <AppPageShell crumbs={[]}>
      <title>Tạo yêu cầu báo giá — AgriContract</title>

      <PageHeader
        crumbs={[
          { label: "Yêu cầu báo giá", to: "/workspace/rfq" },
          { label: "Tạo mới" },
        ]}
        title="Tạo yêu cầu báo giá"
        subtitle="Điền loại cà phê, 3 chỉ số chất lượng tối đa, khối lượng và giá trần. Nơi giao và điều khoản hợp đồng sẽ điền lúc gửi đề nghị."
      />

      <RfqForm
        submitLabel="Tạo và đăng tìm nguồn ngay"
        secondaryLabel="Lưu bản nháp"
        busy={createMutation.isPending || publishing}
        errorMessage={errorMessage}
        onSubmit={(input, saveAsDraft) => void handleSubmit(input, !saveAsDraft)}
        onCancel={() => navigate("/workspace/rfq")}
      />
    </AppPageShell>
  )
}
