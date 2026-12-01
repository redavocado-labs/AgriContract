import { useRef, useState } from "react"
import { z } from "zod"

import { contractError } from "@/features/contracts"
import { retryRemedyLegs } from "@/features/milestones"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { TextInput } from "@/shared/ui/text-input"

export function RetryRemedyForm({ initialId }: { initialId: string }) {
  const [id, setId] = useState(initialId)
  const [status, setStatus] = useState<"idle" | "sending" | "accepted">("idle")
  const [error, setError] = useState("")
  const submitting = useRef(false)
  const operation = useRef<{ id: string; key: string } | undefined>(undefined)
  const contractId = id.trim().toLowerCase()
  const valid = z.uuid().safeParse(contractId).success

  async function submit() {
    if (!valid || submitting.current || status === "accepted") return
    submitting.current = true
    if (operation.current?.id !== contractId) {
      operation.current = { id: contractId, key: newIdempotencyKey() }
    }
    setStatus("sending")
    setError("")
    try {
      await retryRemedyLegs(contractId, operation.current.key)
      operation.current = undefined
      setStatus("accepted")
    } catch (failure) {
      const { status: httpStatus } = parseApiError(failure)
      if (httpStatus >= 400 && httpStatus < 500) operation.current = undefined
      setError(contractError(failure))
      setStatus("idle")
    } finally {
      submitting.current = false
    }
  }

  return (
    <form
      className="space-y-4 rounded-lg border border-border bg-surface p-5"
      onSubmit={(event) => {
        event.preventDefault()
        void submit()
      }}
    >
      <p className="text-meta text-text-secondary">
        Nhập mã hợp đồng từ email cảnh báo lỗi lệnh tiền. Hệ thống chỉ gửi lại
        các lệnh tiền đã thất bại của hợp đồng đang có hiệu lực.
      </p>
      <TextInput
        id="remedy-contract-id"
        className="font-mono text-caption sm:text-meta"
        label="Mã hợp đồng"
        placeholder="00000000-0000-0000-0000-000000000000"
        value={id}
        required
        disabled={status === "sending"}
        onChange={(event) => {
          setId(event.target.value)
          setStatus("idle")
          setError("")
        }}
        error={id && !valid ? "Nhập mã hợp đồng đầy đủ." : undefined}
      />
      {error ? (
        <Banner role="alert" variant="danger">
          {error}
        </Banner>
      ) : null}
      {status === "accepted" ? (
        <Banner role="status" variant="success">
          Đã gửi yêu cầu. Hệ thống sẽ xử lý các lệnh tiền bị lỗi.
        </Banner>
      ) : null}
      <Button
        type="submit"
        size="lg"
        className="w-full sm:w-auto"
        disabled={!valid || status !== "idle"}
      >
        <span>{status === "sending" ? "Đang gửi…" : "Gửi lại lệnh tiền lỗi"}</span>
      </Button>
    </form>
  )
}
